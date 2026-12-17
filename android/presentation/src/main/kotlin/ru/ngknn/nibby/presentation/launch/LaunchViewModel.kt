package ru.ngknn.nibby.presentation.launch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.group.GetGroupsUseCase
import ru.ngknn.nibby.domain.usecase.group.ObserveActiveHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.SwitchHouseholdUseCase
import javax.inject.Inject

internal sealed interface LaunchState {
    data object Checking : LaunchState

    data object SignIn : LaunchState

    data class Retry(
        val error: DomainError,
    ) : LaunchState

    data class Groups(
        val account: UserId,
        val groups: List<Group>,
        val selected: Group? = null,
        val stale: Boolean = false,
        val selecting: Boolean = false,
        val selectionError: DomainError? = null,
    ) : LaunchState
}

/** Определяет доступную ветку по сессии, списку членств и сохраненному выбору */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class LaunchViewModel
    @Inject
    constructor(
        observeSession: ObserveSessionUseCase,
        private val getGroups: GetGroupsUseCase,
        private val observeActiveGroup: ObserveActiveHouseholdUseCase,
        private val switchGroup: SwitchHouseholdUseCase,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow<LaunchState>(LaunchState.Checking)
        val state = mutableState.asStateFlow()
        private val attempts = MutableStateFlow(0)
        private var selection: Job? = null
        private var selectionError: DomainError? = null
        private var blockedGroup: GroupId? = null

        init {
            viewModelScope.launch {
                observeSession()
                    .map { (it as? SessionState.SignedIn)?.user?.id to (it is SessionState.SignedOut) }
                    .distinctUntilChanged()
                    .collectLatest { (account, signedOut) ->
                        selection?.cancel()
                        selectionError = null
                        blockedGroup = null
                        mutableState.value = if (signedOut) LaunchState.SignIn else LaunchState.Checking
                        if (account != null) observeGroups(account)
                    }
            }
        }

        /** Перечитывает подтвержденный список после ошибки */
        fun retry() {
            blockedGroup = null
            reload()
        }

        /** Перечитывает членства после создания группы или вступления */
        fun membershipChanged() {
            attempts.update { it + 1 }
        }

        /** Скрывает группу после отказа в чтении запасов и перечитывает членства */
        fun recheckAccess(groupId: GroupId) {
            if ((state.value as? LaunchState.Groups)?.selected?.id != groupId) return
            selection?.cancel()
            blockedGroup = groupId
            reload()
        }

        private fun reload() {
            selectionError = null
            mutableState.value = LaunchState.Checking
            attempts.update { it + 1 }
        }

        /** Сохраняет выбор только для группы из текущего снимка */
        fun select(groupId: GroupId) {
            val current = state.value as? LaunchState.Groups ?: return
            if (selection?.isActive == true || current.selected?.id == groupId || current.groups.none { it.id == groupId }) return
            saveSelection(current, groupId)
        }

        private suspend fun observeGroups(account: UserId) {
            val groups = attempts.flatMapLatest { getGroups.all() }
            combine(groups, observeActiveGroup()) { result, active -> result to active }.collect { (result, active) ->
                val previous = state.value as? LaunchState.Groups
                when (result) {
                    ReadState.Loading -> {
                        if (previous == null || active == ActiveGroup.None) mutableState.value = LaunchState.Checking
                    }

                    is ReadState.Unavailable -> {
                        mutableState.value = LaunchState.Retry(result.error)
                    }

                    is ReadState.Data -> {
                        val groups = result.snapshot.value.items
                        val items = groups.filterNot { it.id == blockedGroup }
                        val selectedId = (active as? ActiveGroup.Selected)?.groupId
                        val selected = items.find { it.id == selectedId }
                        val stale = result.freshness == Freshness.STALE
                        // Выбор может прийти раньше обновленного списка членств
                        if (stale && selectedId != null && selected == null && previous?.selected?.id in items.map { it.id }) {
                            return@collect
                        }

                        if (previous == null && result.staleReason == StaleReason.CHECKING) return@collect
                        if (items.isEmpty() && groups.isNotEmpty()) {
                            mutableState.value = LaunchState.Retry(DomainError.Forbidden())
                            return@collect
                        }
                        if (items.isEmpty() && stale && previous?.groups?.isEmpty() != true) {
                            mutableState.value = LaunchState.Retry(result.refreshError ?: DomainError.TransportFailure)
                            return@collect
                        }
                        val next = LaunchState.Groups(account, items, selected, stale, selection?.isActive == true, selectionError)
                        mutableState.value = next
                        val only = items.singleOrNull()
                        if (selected == null && only != null && selectionError == null && selection?.isActive != true &&
                            result.staleReason != StaleReason.CHECKING
                        ) {
                            saveSelection(next, only.id)
                        }
                    }
                }
            }
        }

        private fun saveSelection(
            current: LaunchState.Groups,
            groupId: GroupId,
        ) {
            selectionError = null
            mutableState.value = current.copy(selecting = true, selectionError = null)
            selection =
                viewModelScope.launch {
                    val result = switchGroup(groupId)
                    val latest = state.value as? LaunchState.Groups ?: return@launch
                    if (latest.account != current.account) return@launch
                    selectionError =
                        when (result) {
                            is Outcome.Success -> null
                            is Outcome.Failure -> result.error
                            is Outcome.Indeterminate -> result.cause
                        }
                    mutableState.value = latest.copy(selecting = false, selectionError = selectionError)
                }
        }
    }
