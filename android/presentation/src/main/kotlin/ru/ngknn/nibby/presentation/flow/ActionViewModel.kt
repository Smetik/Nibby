package ru.ngknn.nibby.presentation.flow

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.CommandId
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import java.util.UUID

internal sealed interface ActionState {
    val locked: Boolean
        get() = this is Sending || this is Uncertain || this is RecoveryRequired

    data object Idle : ActionState

    data class Sending(
        val operation: UiText,
    ) : ActionState

    data object Done : ActionState

    data object Reviewed : ActionState

    data class Failed(
        val error: DomainError,
    ) : ActionState

    data class Uncertain(
        val operation: UiText,
        val error: DomainError,
    ) : ActionState

    data class RecoveryRequired(
        val operation: UiText? = null,
        val refreshing: Boolean = false,
        val refreshFailed: Boolean = false,
    ) : ActionState
}

private const val NEEDS_SERVER_CHECK = "actionNeedsServerCheck"

/** Удерживает параметры ручного повтора до подтверждения результата */
@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class ActionViewModel(
    observeSession: ObserveSessionUseCase,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val user: StateFlow<User?> =
        observeSession()
            .map { (it as? SessionState.SignedIn)?.user }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // После восстановления известен только факт необходимой серверной проверки
    private val action =
        MutableStateFlow<ActionState>(
            if (saved.get<Boolean>(NEEDS_SERVER_CHECK) == true) ActionState.RecoveryRequired() else ActionState.Idle,
        )
    val actionState = action.asStateFlow()
    val canEdit: Boolean get() = !action.value.locked
    private val reloads = MutableStateFlow(0)
    private var pending: Pending? = null

    init {
        viewModelScope.launch {
            var previousAccount: UserId? = null
            user.collect { current ->
                val account = current?.id
                if (previousAccount != null && previousAccount != account && !action.value.locked) clearResult()
                previousAccount = account
                val request = pending ?: return@collect
                if (request.account != null && request.account != current?.id) {
                    if (action.value is ActionState.Sending) pending = null else requireRecovery(request.operation)
                }
            }
        }
    }

    protected fun <T> watch(read: () -> Flow<ReadState<T>>): StateFlow<ReadState<T>> =
        reloads
            .flatMapLatest { read().onStart { emit(ReadState.Loading) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReadState.Loading)

    /** Подписывается на чтение, если маршрут содержит подходящий идентификатор */
    protected fun <Scope : Any, T> watch(
        scope: Scope?,
        read: (Scope) -> Flow<ReadState<T>>,
    ): StateFlow<ReadState<T>> = watch { scope?.let(read) ?: flowOf(ReadState.Unavailable(DomainError.Protocol())) }

    /** Запускает обновление активных источников чтения */
    fun refresh() {
        reloads.update { it + 1 }
    }

    /** Сбрасывает завершенный результат перед вводом */
    fun clearResult() {
        if (canEdit) action.value = ActionState.Idle
    }

    /** Выдает подтверждение ровно одному наблюдателю */
    fun consumeCompletion(): Boolean = action.compareAndSet(ActionState.Done, ActionState.Idle)

    protected fun fail(error: DomainError) {
        if (canEdit) action.value = ActionState.Failed(error)
    }

    protected fun command(
        operation: UiText,
        send: suspend (CommandContext) -> Outcome<*>,
    ) {
        if (!canEdit) return
        val id =
            user.value?.id ?: run {
                fail(DomainError.SessionRequired())
                return
            }
        val context = CommandContext(CommandId(UUID.randomUUID()), id)
        execute(Pending(operation, id) { send(context) })
    }

    protected fun authenticate(
        operation: UiText,
        send: suspend () -> Outcome<*>,
    ) {
        if (canEdit) execute(Pending(operation, null, send))
    }

    /** Повторяет только сохраненную команду текущего аккаунта */
    fun retryCommand() {
        val request = pending ?: return
        if (action.value !is ActionState.Uncertain) return
        if (request.account != user.value?.id) {
            requireRecovery(request.operation)
            return
        }
        execute(request, retry = true)
    }

    protected open suspend fun verifyState(): Boolean = false

    /** Проверяет актуальное состояние перед новым действием */
    fun reviewState(verify: suspend () -> Boolean = ::verifyState) {
        val recovery =
            when (val state = action.value) {
                is ActionState.Uncertain -> requireRecovery(state.operation)
                is ActionState.RecoveryRequired -> state
                else -> return
            }
        if (recovery.refreshing) return
        val account = user.value?.id
        action.value = recovery.copy(refreshing = true)
        refresh()
        viewModelScope.launch {
            val current = withTimeoutOrNull(20_000) { verify() } == true && account == user.value?.id
            if (current) {
                finish(ActionState.Reviewed)
            } else {
                action.value = recovery.copy(refreshFailed = true)
            }
        }
    }

    private fun execute(
        request: Pending,
        retry: Boolean = false,
    ) {
        saved[NEEDS_SERVER_CHECK] = true
        pending = request
        action.value = ActionState.Sending(request.operation)
        viewModelScope.launch {
            val result = request.send()
            if (pending !== request || (request.account != null && request.account != user.value?.id)) {
                requireRecovery(request.operation)
                return@launch
            }
            when (result) {
                is Outcome.Success -> {
                    finish(ActionState.Done)
                }

                is Outcome.Failure -> {
                    when {
                        retry && result.error.isTemporary() -> {
                            action.value = ActionState.Uncertain(request.operation, result.error)
                        }

                        result.error is DomainError.CommandKeyConflict || (retry && result.error.requiresSessionCheck()) -> {
                            requireRecovery(request.operation)
                        }

                        else -> {
                            finish(ActionState.Failed(result.error))
                        }
                    }
                }

                is Outcome.Indeterminate -> {
                    if (request.account == null) {
                        requireRecovery(request.operation)
                    } else {
                        action.value = ActionState.Uncertain(request.operation, result.cause)
                    }
                }
            }
        }
    }

    private fun requireRecovery(operation: UiText): ActionState.RecoveryRequired {
        pending = null
        return ActionState.RecoveryRequired(operation).also { action.value = it }
    }

    private fun finish(result: ActionState) {
        pending = null
        saved.remove<Boolean>(NEEDS_SERVER_CHECK)
        action.value = result
        if (result != ActionState.Reviewed) refresh()
    }

    private class Pending(
        val operation: UiText,
        val account: UserId?,
        val send: suspend () -> Outcome<*>,
    )
}

private fun DomainError.isTemporary(): Boolean =
    this == DomainError.Offline || this == DomainError.Timeout || this == DomainError.TransportFailure

private fun DomainError.requiresSessionCheck(): Boolean =
    this == DomainError.AccountChanged || this is DomainError.SessionExpired || this is DomainError.SessionRequired
