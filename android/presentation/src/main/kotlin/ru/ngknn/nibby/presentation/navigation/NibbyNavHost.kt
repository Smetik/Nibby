package ru.ngknn.nibby.presentation.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navigation
import androidx.navigation.toRoute
import kotlinx.coroutines.launch
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.presentation.LocalThemePreference
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.auth.LoginRoute
import ru.ngknn.nibby.presentation.auth.PasswordRequestScreen
import ru.ngknn.nibby.presentation.auth.ProfileScreen
import ru.ngknn.nibby.presentation.auth.RegisterScreen
import ru.ngknn.nibby.presentation.auth.ResetPasswordScreen
import ru.ngknn.nibby.presentation.finance.BuyoutScreen
import ru.ngknn.nibby.presentation.finance.BuyoutsScreen
import ru.ngknn.nibby.presentation.finance.DebtDetailsScreen
import ru.ngknn.nibby.presentation.finance.DebtRequestScreen
import ru.ngknn.nibby.presentation.finance.DebtRequestsScreen
import ru.ngknn.nibby.presentation.finance.DebtsScreen
import ru.ngknn.nibby.presentation.flow.LocalOperationNotice
import ru.ngknn.nibby.presentation.group.ExitGroupScreen
import ru.ngknn.nibby.presentation.group.GroupEntryScreen
import ru.ngknn.nibby.presentation.group.GroupInvitationScreen
import ru.ngknn.nibby.presentation.group.GroupManageContent
import ru.ngknn.nibby.presentation.group.GroupManageViewModel
import ru.ngknn.nibby.presentation.group.GroupMemberScreen
import ru.ngknn.nibby.presentation.history.HistoryEventScreen
import ru.ngknn.nibby.presentation.history.HistoryScreen
import ru.ngknn.nibby.presentation.inventory.InventoryHeader
import ru.ngknn.nibby.presentation.inventory.InventoryRoute
import ru.ngknn.nibby.presentation.launch.BootstrapScreen
import ru.ngknn.nibby.presentation.launch.GroupAccessScreen
import ru.ngknn.nibby.presentation.launch.GroupChoices
import ru.ngknn.nibby.presentation.launch.LaunchState
import ru.ngknn.nibby.presentation.launch.LaunchViewModel
import ru.ngknn.nibby.presentation.stock.BarcodeScreen
import ru.ngknn.nibby.presentation.stock.NewPurchaseScreen
import ru.ngknn.nibby.presentation.stock.PurchaseDetailsScreen
import ru.ngknn.nibby.presentation.ui.components.NibbyBottomBar
import ru.ngknn.nibby.presentation.ui.components.NibbyBottomBarItem
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

@Composable
internal fun NibbyNavHost(viewModel: LaunchViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    NibbyNavHost(
        state,
        viewModel::retry,
        viewModel::select,
        onAccessLost = viewModel::recheckAccess,
        onMembershipChanged = viewModel::membershipChanged,
    )
}

/** Допускает восстановленный стек после проверки его аккаунта и группы */
@Composable
internal fun NibbyNavHost(
    state: LaunchState,
    onRetry: () -> Unit,
    onSelectGroup: (GroupId) -> Unit,
    nav: NavHostController = rememberNavController(),
    onAccessLost: (GroupId) -> Unit = {},
    onMembershipChanged: () -> Unit = onRetry,
) {
    val current by nav.currentBackStackEntryAsState()
    val branch = state.branchKey()
    var savedBranch by rememberSaveable { mutableStateOf<String?>(null) }
    var checkedEntry by remember(nav) { mutableStateOf<String?>(null) }
    val accepted = branch != null && savedBranch == branch && checkedEntry != null && checkedEntry == current?.id
    val latestState by rememberUpdatedState(state)
    val latestAccepted by rememberUpdatedState(accepted)
    val retry by rememberUpdatedState(onRetry)
    val membershipChanged by rememberUpdatedState(onMembershipChanged)
    val selectGroup by rememberUpdatedState(onSelectGroup)
    val accessLost by rememberUpdatedState(onAccessLost)
    val waitingForAccess = branch == null && savedBranch != null && current?.isCommandScreen() == true

    LaunchedEffect(branch, current, state is LaunchState.Retry, waitingForAccess) {
        val entry = nav.currentBackStackEntry ?: return@LaunchedEffect
        // Родительский граф доступен после восстановления NavHost
        if (branch != null && savedBranch == branch && nav.matchesBranch(entry, state)) {
            checkedEntry = entry.id
            return@LaunchedEffect
        }
        checkedEntry = null
        val groups = state as? LaunchState.Groups
        when {
            state == LaunchState.SignIn -> {
                nav.replaceBranch(AuthGraph)
            }

            groups != null -> {
                val group = groups.selected
                if (group == null) nav.replaceBranch(GroupAccess) else nav.replaceBranch(GroupGraph(group.id.value.toString()))
            }

            state is LaunchState.Retry && !waitingForAccess && !entry.destination.hasRoute<Bootstrap>() -> {
                nav.replaceBranch(Bootstrap)
            }

            else -> {
                return@LaunchedEffect
            }
        }
        savedBranch = branch
    }

    val tab = if (accepted) current?.tabIndex() else null
    val groupActions =
        if (tab == 3) {
            val parent = remember(current) { nav.getBackStackEntry<GroupGraph>() }
            hiltViewModel<GroupManageViewModel>(parent)
        } else {
            null
        }
    val groupAction = groupActions?.actionState?.collectAsStateWithLifecycle()?.value
    val notice = remember(savedBranch?.substringBefore('/')) { SnackbarHostState() }
    val noticeScope = rememberCoroutineScope()
    CompositionLocalProvider(
        LocalOperationNotice provides { message ->
            noticeScope.launch {
                notice.currentSnackbarData?.dismiss()
                notice.showSnackbar(message)
            }
        },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(notice) },
            bottomBar = {
                tab?.let {
                    NibbyBottomBar(
                        tabItems(),
                        it,
                        onSelect = { index -> if (groupActions?.canEdit != false) nav.selectTab(index, it) },
                        modifier = Modifier.navigationBarsPadding(),
                        enabled = groupAction?.locked != true,
                    )
                }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = Bootstrap,
                route = RootGraph::class,
                modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
            ) {
                composable<Bootstrap> { BootstrapScreen(latestState, retry) }
                navigation<AuthGraph>(startDestination = Login) {
                    composable<Login> {
                        AccessGate(latestAccepted, latestState, retry) {
                            LoginRoute(onRegister = { nav.open(Register) }, onReset = { nav.open(RequestPasswordReset) })
                        }
                    }
                    composable<Register> { AccessGate(latestAccepted, latestState, retry) { RegisterScreen({ nav.popBackStack() }) } }
                    composable<RequestPasswordReset> {
                        AccessGate(
                            latestAccepted,
                            latestState,
                            retry,
                        ) { PasswordRequestScreen({ nav.popBackStack() }, { nav.open(ResetPassword) }) }
                    }
                    composable<ResetPassword> {
                        AccessGate(latestAccepted, latestState, retry) {
                            ResetPasswordScreen({ nav.popBackStack() }, { nav.popBackStack<Login>(inclusive = false) })
                        }
                    }
                }
                composable<GroupAccess> {
                    val groups = latestState as? LaunchState.Groups
                    AccessGate(latestAccepted && groups != null, latestState, retry) {
                        GroupAccessScreen(
                            requireNotNull(groups),
                            selectGroup,
                            { nav.open(CreateGroup) },
                            { nav.open(JoinGroup) },
                            { nav.open(Profile) },
                        )
                    }
                }
                composable<CreateGroup> { entry ->
                    AccessGate(latestAccepted, latestState, retry) {
                        GroupEntryScreen(true, { nav.popBackStack() }, {
                            if (nav.currentBackStackEntry == entry) nav.popBackStack()
                            membershipChanged()
                        })
                    }
                }
                composable<JoinGroup> { entry ->
                    AccessGate(latestAccepted, latestState, retry) {
                        GroupEntryScreen(false, { nav.popBackStack() }, {
                            if (nav.currentBackStackEntry == entry) nav.popBackStack()
                            membershipChanged()
                        })
                    }
                }
                composable<Profile> {
                    AccessGate(latestAccepted, latestState, retry) {
                        val preference = LocalThemePreference.current
                        ProfileScreen(preference.mode, preference.update, { nav.popBackStack() })
                    }
                }
                navigation<GroupGraph>(startDestination = Inventory) {
                    composable<Inventory> { entry ->
                        val groups = latestState as? LaunchState.Groups
                        AccessGate(latestAccepted && groups?.selected != null, latestState, retry) {
                            val parent = remember(entry) { nav.getBackStackEntry<GroupGraph>() }
                            val groupId = requireNotNull(groups?.selected).id.value.toString()
                            InventoryRoute(
                                group = requireNotNull(groups),
                                viewModel = hiltViewModel(parent),
                                onSelectGroup = selectGroup,
                                onAccessLost = accessLost,
                                onCreateGroup = { nav.open(CreateGroup) },
                                onJoinGroup = { nav.open(JoinGroup) },
                                onScan = { nav.open(ScanBarcode(groupId)) },
                                onAddManually = { nav.open(AddPurchase(groupId)) },
                                onDetails = { id, consume -> nav.open(LotDetails(groupId, id.value.toString(), consume)) },
                            )
                        }
                    }
                    composable<History> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val parent = remember(entry) { nav.getBackStackEntry<GroupGraph>() }
                            val group = parent.toRoute<GroupGraph>().groupId
                            HistoryScreen(hiltViewModel(parent)) { nav.open(HistoryDetailsRoute(group, it.value.toString())) }
                        }
                    }
                    composable<Debts> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val parent = remember(entry) { nav.getBackStackEntry<GroupGraph>() }
                            val group = parent.toRoute<GroupGraph>().groupId
                            DebtsScreen(
                                hiltViewModel(parent),
                                { nav.open(DebtDetailsRoute(group, it.value.toString())) },
                                { nav.open(DebtRequestsRoute(group)) },
                            )
                        }
                    }
                    composable<GroupTab> { entry ->
                        val groups = latestState as? LaunchState.Groups
                        AccessGate(latestAccepted && groups?.selected != null, latestState, retry) {
                            val parent = remember(entry) { nav.getBackStackEntry<GroupGraph>() }
                            GroupTabContent(requireNotNull(groups), selectGroup, nav, hiltViewModel(parent))
                        }
                    }
                    composable<LotDetails> {
                        AccessGate(latestAccepted, latestState, retry) { PurchaseDetailsScreen({ nav.popBackStack() }) }
                    }
                    composable<ScanBarcode> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val group = entry.toRoute<ScanBarcode>().groupId
                            BarcodeScreen({ nav.popBackStack() }, { code, name ->
                                nav.navigate(AddPurchase(group, code, name)) {
                                    popUpTo<ScanBarcode> { inclusive = true }
                                }
                            })
                        }
                    }
                    composable<AddPurchase> {
                        AccessGate(latestAccepted, latestState, retry) { NewPurchaseScreen({ nav.popBackStack() }) }
                    }
                    composable<GroupMemberRoute> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val route = entry.toRoute<GroupMemberRoute>()
                            val target = route.userId.uuidOrNull()?.let(::UserId)
                            if (target != null) {
                                GroupMemberScreen(
                                    target,
                                    { nav.popBackStack() },
                                    { nav.open(DebtDetailsRoute(route.groupId, route.userId)) },
                                    hiltViewModel(entry),
                                    hiltViewModel(entry),
                                )
                            }
                        }
                    }
                    composable<GroupInvitation> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            GroupInvitationScreen(hiltViewModel(entry)) { nav.popBackStack() }
                        }
                    }
                    composable<ExitGroup> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val group = entry.toRoute<ExitGroup>().groupId
                            ExitGroupScreen(
                                hiltViewModel(entry),
                                { nav.popBackStack() },
                                {
                                    nav.popBackStack<Inventory>(false)
                                    nav.open(Debts)
                                },
                                { nav.popBackStack() },
                                { nav.open(LotDetails(group, it.value.toString())) },
                            )
                        }
                    }
                    composable<HistoryDetailsRoute> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val route = entry.toRoute<HistoryDetailsRoute>()
                            HistoryEventScreen(
                                HistoryEventId(requireNotNull(route.eventId.uuidOrNull())),
                                { nav.popBackStack() },
                                { nav.open(LotDetails(route.groupId, it.value.toString())) },
                                { nav.open(DebtRequestRoute(route.groupId, it.value.toString())) },
                                { nav.open(BuyoutRoute(route.groupId, it.value.toString())) },
                            )
                        }
                    }
                    composable<DebtDetailsRoute> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val route = entry.toRoute<DebtDetailsRoute>()
                            DebtDetailsScreen(UserId(requireNotNull(route.userId.uuidOrNull())), { nav.popBackStack() })
                        }
                    }
                    composable<DebtRequestsRoute> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val group = entry.toRoute<DebtRequestsRoute>().groupId
                            DebtRequestsScreen({ nav.popBackStack() }, { nav.open(DebtRequestRoute(group, it.value.toString())) })
                        }
                    }
                    composable<DebtRequestRoute> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val id = entry.toRoute<DebtRequestRoute>().requestId
                            DebtRequestScreen(DebtOperationId(requireNotNull(id.uuidOrNull())), { nav.popBackStack() })
                        }
                    }
                    composable<BuyoutsRoute> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val group = entry.toRoute<BuyoutsRoute>().groupId
                            BuyoutsScreen({ nav.popBackStack() }, { nav.open(BuyoutRoute(group, it.value.toString())) })
                        }
                    }
                    composable<BuyoutRoute> { entry ->
                        AccessGate(latestAccepted, latestState, retry) {
                            val id = entry.toRoute<BuyoutRoute>().requestId
                            BuyoutScreen(BuyoutId(requireNotNull(id.uuidOrNull())), { nav.popBackStack() })
                        }
                    }
                }
            }
            BackHandler(enabled = waitingForAccess) {}
        }
    }
}

@Composable
private fun AccessGate(
    open: Boolean,
    state: LaunchState,
    onRetry: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (open) content() else BootstrapScreen(state, onRetry)
}

private fun NavBackStackEntry.isCommandScreen(): Boolean =
    with(destination) {
        hasRoute<Register>() || hasRoute<RequestPasswordReset>() || hasRoute<ResetPassword>() || hasRoute<Profile>() ||
            hasRoute<CreateGroup>() || hasRoute<JoinGroup>() || hasRoute<GroupTab>() || hasRoute<ExitGroup>() ||
            hasRoute<GroupInvitation>() || hasRoute<GroupMemberRoute>() || hasRoute<AddPurchase>() || hasRoute<LotDetails>() ||
            hasRoute<HistoryDetailsRoute>() ||
            hasRoute<DebtDetailsRoute>() || hasRoute<DebtRequestRoute>() || hasRoute<BuyoutRoute>()
    }

private fun LaunchState.branchKey(): String? =
    when (this) {
        LaunchState.SignIn -> "auth"
        is LaunchState.Groups -> "${account.value}/${selected?.id?.value?.toString().orEmpty()}"
        else -> null
    }

private fun NavHostController.matchesBranch(
    entry: NavBackStackEntry?,
    state: LaunchState,
): Boolean {
    val destination = entry?.destination ?: return false
    if (state == LaunchState.SignIn) return destination.hierarchy.any { it.hasRoute<AuthGraph>() }
    val group = (state as? LaunchState.Groups)?.selected
    val accountScreen = destination.hasRoute<CreateGroup>() || destination.hasRoute<JoinGroup>() || destination.hasRoute<Profile>()
    if (group == null) return destination.hasRoute<GroupAccess>() || accountScreen
    val graph = runCatching { getBackStackEntry<GroupGraph>().toRoute<GroupGraph>() }.getOrNull()
    if (graph?.groupId?.groupIdOrNull() != group.id) return false
    return when {
        accountScreen -> {
            true
        }

        destination.hasRoute<LotDetails>() -> {
            entry.toRoute<LotDetails>().let {
                it.groupId.groupIdOrNull() == group.id && it.lotId.uuidOrNull() != null
            }
        }

        destination.hasRoute<ScanBarcode>() -> {
            entry.toRoute<ScanBarcode>().groupId.groupIdOrNull() == group.id
        }

        destination.hasRoute<AddPurchase>() -> {
            entry.toRoute<AddPurchase>().groupId.groupIdOrNull() == group.id
        }

        destination.hasRoute<GroupMemberRoute>() -> {
            entry.toRoute<GroupMemberRoute>().let {
                it.groupId.groupIdOrNull() == group.id && it.userId.uuidOrNull() != null
            }
        }

        destination.hasRoute<GroupInvitation>() -> {
            entry.toRoute<GroupInvitation>().groupId.groupIdOrNull() == group.id
        }

        destination.hasRoute<ExitGroup>() -> {
            entry.toRoute<ExitGroup>().groupId.groupIdOrNull() == group.id
        }

        destination.hasRoute<HistoryDetailsRoute>() -> {
            entry.toRoute<HistoryDetailsRoute>().let {
                it.groupId.groupIdOrNull() == group.id && it.eventId.uuidOrNull() != null
            }
        }

        destination.hasRoute<DebtDetailsRoute>() -> {
            entry.toRoute<DebtDetailsRoute>().let {
                it.groupId.groupIdOrNull() == group.id && it.userId.uuidOrNull() != null
            }
        }

        destination.hasRoute<DebtRequestsRoute>() -> {
            entry.toRoute<DebtRequestsRoute>().groupId.groupIdOrNull() == group.id
        }

        destination.hasRoute<DebtRequestRoute>() -> {
            entry.toRoute<DebtRequestRoute>().let {
                it.groupId.groupIdOrNull() == group.id && it.requestId.uuidOrNull() != null
            }
        }

        destination.hasRoute<BuyoutsRoute>() -> {
            entry.toRoute<BuyoutsRoute>().groupId.groupIdOrNull() == group.id
        }

        destination.hasRoute<BuyoutRoute>() -> {
            entry.toRoute<BuyoutRoute>().let {
                it.groupId.groupIdOrNull() == group.id && it.requestId.uuidOrNull() != null
            }
        }

        else -> {
            destination.hierarchy.any { it.hasRoute<GroupGraph>() }
        }
    }
}

private fun NavHostController.replaceBranch(route: Any) {
    navigate(route) {
        popUpTo<RootGraph>()
        launchSingleTop = true
    }
}

private fun NavHostController.open(route: Any) = navigate(route) { launchSingleTop = true }

private fun NavBackStackEntry.tabIndex(): Int? =
    when {
        destination.hasRoute<Inventory>() -> 0
        destination.hasRoute<History>() -> 1
        destination.hasRoute<Debts>() -> 2
        destination.hasRoute<GroupTab>() -> 3
        else -> null
    }

private fun NavHostController.selectTab(
    index: Int,
    current: Int,
) {
    if (index == current) return
    popBackStack<Inventory>(inclusive = false)
    when (index) {
        1 -> open(History)
        2 -> open(Debts)
        3 -> open(GroupTab)
    }
}

@Composable
private fun tabItems(): List<NibbyBottomBarItem> =
    listOf(
        NibbyBottomBarItem(stringResource(R.string.inventory), painterResource(R.drawable.nibby_ic_fridge)),
        NibbyBottomBarItem(stringResource(R.string.history), painterResource(R.drawable.nibby_ic_history)),
        NibbyBottomBarItem(stringResource(R.string.debts), painterResource(R.drawable.nibby_ic_wallet)),
        NibbyBottomBarItem(stringResource(R.string.group), painterResource(R.drawable.nibby_ic_users)),
    )

@Composable
private fun GroupTabContent(
    state: LaunchState.Groups,
    selectGroup: (GroupId) -> Unit,
    nav: NavHostController,
    model: GroupManageViewModel,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val action by model.actionState.collectAsStateWithLifecycle()
    BackHandler(enabled = expanded || action.locked) { if (model.canEdit) expanded = false }
    val group = requireNotNull(state.selected)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(NibbySpacing.screen),
        verticalArrangement = Arrangement.spacedBy(NibbySpacing.large),
    ) {
        InventoryHeader(group.name, null) { if (model.canEdit) expanded = !expanded }
        if (expanded && !action.locked) {
            GroupChoices(state, { id ->
                if (id == group.id) expanded = false else selectGroup(id)
            }, {
                expanded = false
                nav.open(CreateGroup)
            }, {
                expanded = false
                nav.open(JoinGroup)
            })
        }
        val groupId = group.id.value.toString()
        GroupManageContent(
            model,
            { nav.open(ExitGroup(groupId)) },
            { nav.open(Profile) },
            { nav.open(BuyoutsRoute(groupId)) },
            { nav.open(GroupMemberRoute(groupId, it.value.toString())) },
            { nav.open(GroupInvitation(groupId)) },
        )
    }
}
