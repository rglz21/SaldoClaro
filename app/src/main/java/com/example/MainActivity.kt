package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.CategoryEntity
import com.example.data.model.PendingDetectedTransactionEntity
import com.example.data.model.RecurringKind
import com.example.data.model.SavingsGoalEntity
import com.example.data.model.ScheduledPaymentEntity
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.notifications.AutoDetectPreferencesManager
import com.example.notifications.PaymentNotificationManager
import com.example.ui.screens.AccountsScreen
import com.example.ui.screens.AnalyticsScreen
import com.example.ui.screens.AnalyticsTabMode
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GoalsScreen
import com.example.ui.screens.ScheduledScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.screens.TransactionsViewMode
import com.example.ui.sheets.AccountDetailSheet
import com.example.ui.sheets.AddAccountSheet
import com.example.ui.sheets.AddBudgetSheet
import com.example.ui.sheets.AddCategorySheet
import com.example.ui.sheets.AddGoalSheet
import com.example.ui.sheets.AddScheduledSheet
import com.example.ui.sheets.AddTransactionSheet
import com.example.ui.sheets.AnalyticsCategoryDetailSheet
import com.example.ui.sheets.AnalyticsKpiDetailSheet
import com.example.ui.sheets.AnalyticsKpiKind
import com.example.ui.sheets.BackupDataSheet
import com.example.ui.sheets.CreditCardPeriodHistorySheet
import com.example.ui.sheets.GoalDetailSheet
import com.example.ui.sheets.MovementSheetMode
import com.example.ui.sheets.NotificationSettingsSheet
import com.example.ui.sheets.PendingTransactionsSheet
import com.example.ui.sheets.ScheduledDetailSheet
import com.example.ui.sheets.TransactionDetailSheet
import com.example.ui.components.BorderedIconButton
import com.example.ui.components.BottomDockItem
import com.example.ui.components.FinanRNavigationDrawerSheet
import com.example.ui.components.FloatingBottomDock
import com.example.ui.components.PendingBellActionButton
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.theme.SaldoClaroTheme
import com.example.ui.viewmodel.FinanceViewModel
import com.example.util.MonthlyPdfReportGenerator
import com.example.widget.FinanRWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_ACCOUNTS = "accounts"
const val ROUTE_TRANSACTIONS = "transactions"
const val ROUTE_SCHEDULED = "scheduled"
const val ROUTE_ANALYTICS = "analytics"
const val ROUTE_GOALS = "goals"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val TopDestinations = listOf(
    NavDestination(ROUTE_DASHBOARD, R.string.nav_dashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    NavDestination(ROUTE_ACCOUNTS, R.string.nav_accounts, Icons.Rounded.AccountBalance, Icons.Outlined.AccountBalance),
    NavDestination(
        ROUTE_TRANSACTIONS,
        R.string.nav_transactions,
        Icons.AutoMirrored.Rounded.ReceiptLong,
        Icons.AutoMirrored.Outlined.ReceiptLong,
    ),
    NavDestination(ROUTE_GOALS, R.string.nav_goals, Icons.Rounded.Flag, Icons.Outlined.Flag),
)

private data class MovementSheetRequest(
    val mode: MovementSheetMode = MovementSheetMode.EXPENSE,
    val sourceAccountId: Long? = null,
    val destinationAccountId: Long? = null,
    val initialDateMillis: Long? = null,
    val editing: TransactionEntity? = null,
    val confirmingPending: PendingDetectedTransactionEntity? = null,
    val autoOpenScanOnStart: Boolean = false,
)

private data class AccountSheetRequest(
    val editing: AccountEntity? = null,
    val initialType: AccountType = AccountType.DEBIT,
)

private data class ScheduledSheetRequest(
    val editing: ScheduledPaymentEntity? = null,
    val initialKind: RecurringKind = RecurringKind.ONE_TIME_PAYMENT,
    val initialDateMillis: Long? = null,
)

private data class CategorySheetRequest(
    val editing: CategoryEntity? = null,
)

private data class BudgetSheetRequest(
    val preselectedCategory: CategoryEntity? = null,
)

private data class GoalSheetRequest(
    val editing: SavingsGoalEntity? = null,
)

class MainActivity : ComponentActivity() {
    private var openCalendarSignal = mutableStateOf(false)
    private var openPendingSignal = mutableStateOf(false)
    private var widgetAddIncomeSignal = mutableStateOf(false)
    private var widgetAddExpenseSignal = mutableStateOf(false)
    private var widgetAddTransferSignal = mutableStateOf(false)
    private var widgetScanReceiptSignal = mutableStateOf(false)

    private fun consumeIntentExtras(incoming: Intent?) {
        if (incoming == null) return
        if (incoming.getBooleanExtra(PaymentNotificationManager.EXTRA_OPEN_CALENDAR, false)) {
            openCalendarSignal.value = true
        }
        if (incoming.getBooleanExtra(AutoDetectPreferencesManager.EXTRA_OPEN_PENDING, false)) {
            openPendingSignal.value = true
        }
        if (incoming.getBooleanExtra(FinanRWidgetProvider.EXTRA_WIDGET_OPEN_ADD_INCOME, false)) {
            widgetAddIncomeSignal.value = true
        }
        if (incoming.getBooleanExtra(FinanRWidgetProvider.EXTRA_WIDGET_OPEN_ADD_EXPENSE, false)) {
            widgetAddExpenseSignal.value = true
        }
        if (incoming.getBooleanExtra(FinanRWidgetProvider.EXTRA_WIDGET_OPEN_ADD_TRANSFER, false)) {
            widgetAddTransferSignal.value = true
        }
        if (incoming.getBooleanExtra(FinanRWidgetProvider.EXTRA_WIDGET_OPEN_SCAN_RECEIPT, false)) {
            widgetScanReceiptSignal.value = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        consumeIntentExtras(intent)
        setContent {
            SaldoClaroTheme(darkTheme = true) {
                SaldoClaroApp(
                    openCalendarSignal = openCalendarSignal.value,
                    onConsumeOpenCalendarSignal = { openCalendarSignal.value = false },
                    openPendingSignal = openPendingSignal.value,
                    onConsumeOpenPendingSignal = { openPendingSignal.value = false },
                    widgetAddIncomeSignal = widgetAddIncomeSignal.value,
                    onConsumeWidgetAddIncomeSignal = { widgetAddIncomeSignal.value = false },
                    widgetAddExpenseSignal = widgetAddExpenseSignal.value,
                    onConsumeWidgetAddExpenseSignal = { widgetAddExpenseSignal.value = false },
                    widgetAddTransferSignal = widgetAddTransferSignal.value,
                    onConsumeWidgetAddTransferSignal = { widgetAddTransferSignal.value = false },
                    widgetScanReceiptSignal = widgetScanReceiptSignal.value,
                    onConsumeWidgetScanReceiptSignal = { widgetScanReceiptSignal.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntentExtras(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaldoClaroApp(
    openCalendarSignal: Boolean = false,
    onConsumeOpenCalendarSignal: () -> Unit = {},
    openPendingSignal: Boolean = false,
    onConsumeOpenPendingSignal: () -> Unit = {},
    widgetAddIncomeSignal: Boolean = false,
    onConsumeWidgetAddIncomeSignal: () -> Unit = {},
    widgetAddExpenseSignal: Boolean = false,
    onConsumeWidgetAddExpenseSignal: () -> Unit = {},
    widgetAddTransferSignal: Boolean = false,
    onConsumeWidgetAddTransferSignal: () -> Unit = {},
    widgetScanReceiptSignal: Boolean = false,
    onConsumeWidgetScanReceiptSignal: () -> Unit = {},
    viewModel: FinanceViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val appScope = androidx.compose.runtime.rememberCoroutineScope()

    // Create / Edit Modal Requests
    var movementSheet by remember { mutableStateOf<MovementSheetRequest?>(null) }
    var accountSheet by remember { mutableStateOf<AccountSheetRequest?>(null) }
    var scheduledSheet by remember { mutableStateOf<ScheduledSheetRequest?>(null) }
    var categorySheet by remember { mutableStateOf<CategorySheetRequest?>(null) }
    var budgetSheet by remember { mutableStateOf<BudgetSheetRequest?>(null) }
    var goalSheet by remember { mutableStateOf<GoalSheetRequest?>(null) }
    var showNotificationSettings by remember { mutableStateOf(false) }
    var showBackupSheet by remember { mutableStateOf(false) }
    var showPendingConfirmationsSheet by remember { mutableStateOf(false) }

    var pendingAnalyticsPdfTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val analyticsPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val target = pendingAnalyticsPdfTarget
        pendingAnalyticsPdfTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        appScope.launch {
            viewModel.exportMonthlyPdfToUri(uri, target.first, target.second)
                .onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "No se pudo guardar el PDF mensual")
                }
        }
    }

    // Sub-view modes
    var transactionsViewMode by remember { mutableStateOf(TransactionsViewMode.CALENDAR) }
    var analyticsTabMode by remember { mutableStateOf(AnalyticsTabMode.ANALYTICS) }

    LaunchedEffect(openCalendarSignal) {
        if (openCalendarSignal) {
            transactionsViewMode = TransactionsViewMode.CALENDAR
            navController.navigate(ROUTE_TRANSACTIONS) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onConsumeOpenCalendarSignal()
        }
    }

    LaunchedEffect(openPendingSignal) {
        if (openPendingSignal) {
            showPendingConfirmationsSheet = true
            onConsumeOpenPendingSignal()
        }
    }

    LaunchedEffect(widgetAddIncomeSignal) {
        if (widgetAddIncomeSignal) {
            movementSheet = MovementSheetRequest(mode = MovementSheetMode.INCOME)
            onConsumeWidgetAddIncomeSignal()
        }
    }

    LaunchedEffect(widgetAddExpenseSignal) {
        if (widgetAddExpenseSignal) {
            movementSheet = MovementSheetRequest(mode = MovementSheetMode.EXPENSE)
            onConsumeWidgetAddExpenseSignal()
        }
    }

    LaunchedEffect(widgetAddTransferSignal) {
        if (widgetAddTransferSignal) {
            movementSheet = MovementSheetRequest(mode = MovementSheetMode.TRANSFER)
            onConsumeWidgetAddTransferSignal()
        }
    }

    LaunchedEffect(widgetScanReceiptSignal) {
        if (widgetScanReceiptSignal) {
            movementSheet = MovementSheetRequest(
                mode = MovementSheetMode.EXPENSE,
                autoOpenScanOnStart = true,
            )
            onConsumeWidgetScanReceiptSignal()
        }
    }

    // Drill-down Detail Sheets
    var detailAccountId by remember { mutableStateOf<Long?>(null) }
    var detailCreditHistoryCardId by remember { mutableStateOf<Long?>(null) }
    var detailGoalId by remember { mutableStateOf<Long?>(null) }
    var detailTransaction by remember { mutableStateOf<TransactionEntity?>(null) }
    var detailScheduledId by remember { mutableStateOf<Long?>(null) }
    var detailKpiKind by remember { mutableStateOf<AnalyticsKpiKind?>(null) }
    var detailCategoryName by remember { mutableStateOf<String?>(null) }
    var pendingDeleteTxFromDetail by remember { mutableStateOf<TransactionEntity?>(null) }
    var pendingDeleteScheduledFromDetail by remember { mutableStateOf<ScheduledPaymentEntity?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            PaymentNotificationManager.ensureChannel(context)
            val prefs = PaymentNotificationManager.getPreferences(context)
            if (prefs.enabled && PaymentNotificationManager.hasNotificationPermission(context)) {
                PaymentNotificationManager.scheduleDailyReminder(context)
                PaymentNotificationManager.checkAndNotifyDueToday(context)
            }
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val message = state.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearSnackbar()
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val financeColors = LocalFinanceColors.current

    if (pendingDeleteTxFromDetail != null) {
        val tx = pendingDeleteTxFromDetail!!
        AlertDialog(
            onDismissRequest = { pendingDeleteTxFromDetail = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Eliminar movimiento") },
            text = {
                val msg = when {
                    tx.installmentPlanId != null && tx.transactionType == TransactionType.EXPENSE ->
                        "Se eliminará la compra MSI \"${tx.title}\", su plan a meses en la tarjeta y se revertirá el saldo en las cuentas afectadas."
                    tx.installmentPlanId != null && tx.transactionType == TransactionType.TRANSFER ->
                        "Se eliminará el pago \"${tx.title}\", se revertirá la mensualidad en el plan MSI y el saldo en las cuentas afectadas."
                    else ->
                        "Se eliminará \"${tx.title}\" y se revertirá el saldo en las cuentas afectadas."
                }
                Text(msg)
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        viewModel.deleteTransaction(tx.id)
                        pendingDeleteTxFromDetail = null
                        detailTransaction = null
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                ) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingDeleteTxFromDetail = null },
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                ) { Text("Cancelar") }
            },
        )
    }

    if (pendingDeleteScheduledFromDetail != null) {
        val item = pendingDeleteScheduledFromDetail!!
        AlertDialog(
            onDismissRequest = { pendingDeleteScheduledFromDetail = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Eliminar ${item.name}") },
            text = { Text("Se eliminará este registro programado. Los movimientos ya registrados se conservarán.") },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        viewModel.deleteScheduledPayment(item)
                        pendingDeleteScheduledFromDetail = null
                        detailScheduledId = null
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                ) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { pendingDeleteScheduledFromDetail = null },
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                ) { Text("Cancelar") }
            },
        )
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    fun triggerPrimaryAddAction() {
        when (currentRoute) {
            ROUTE_ACCOUNTS -> accountSheet = AccountSheetRequest()
            ROUTE_SCHEDULED -> scheduledSheet = ScheduledSheetRequest()
            ROUTE_ANALYTICS -> categorySheet = CategorySheetRequest()
            ROUTE_GOALS -> goalSheet = GoalSheetRequest()
            else -> movementSheet = MovementSheetRequest(MovementSheetMode.EXPENSE)
        }
    }

    val primaryAddContentDescription = when (currentRoute) {
        ROUTE_ACCOUNTS -> stringResource(R.string.cd_add_account)
        ROUTE_SCHEDULED -> stringResource(R.string.cd_add_scheduled)
        ROUTE_ANALYTICS -> "Agregar categoría"
        ROUTE_GOALS -> stringResource(R.string.cd_add_goal)
        else -> stringResource(R.string.cd_add_movement)
    }

    val primaryAddTestTag = when (currentRoute) {
        ROUTE_ACCOUNTS -> "fab_add_account"
        ROUTE_SCHEDULED -> "fab_add_scheduled"
        ROUTE_ANALYTICS -> "fab_add_category"
        ROUTE_GOALS -> "fab_add_goal"
        else -> "fab_add_movement"
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            FinanRNavigationDrawerSheet(
                currentRoute = currentRoute,
                isCategoriesTabSelected = analyticsTabMode == AnalyticsTabMode.CATEGORIES,
                pendingDetectedCount = state.pendingDetectedCount,
                onCloseDrawer = { appScope.launch { drawerState.close() } },
                onOpenAnalytics = {
                    analyticsTabMode = AnalyticsTabMode.ANALYTICS
                    appScope.launch { drawerState.close() }
                    navigateToTab(ROUTE_ANALYTICS)
                },
                onOpenScheduledPayments = {
                    appScope.launch { drawerState.close() }
                    navigateToTab(ROUTE_SCHEDULED)
                },
                onOpenCategories = {
                    analyticsTabMode = AnalyticsTabMode.CATEGORIES
                    appScope.launch { drawerState.close() }
                    navigateToTab(ROUTE_ANALYTICS)
                },
                onOpenPendingConfirmations = {
                    appScope.launch { drawerState.close() }
                    showPendingConfirmationsSheet = true
                },
                onOpenBackup = {
                    appScope.launch { drawerState.close() }
                    showBackupSheet = true
                },
                onOpenNotifications = {
                    appScope.launch { drawerState.close() }
                    showNotificationSettings = true
                },
            )
        },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 680.dp

            val fabShape = RoundedCornerShape(18.dp)
            val fabContent: @Composable () -> Unit = {
                when (currentRoute) {
                    ROUTE_ACCOUNTS -> ExtendedFloatingActionButton(
                        onClick = ::triggerPrimaryAddAction,
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text("Cuenta", fontWeight = FontWeight.Bold) },
                        shape = fabShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .border(1.5.dp, financeColors.activeBorder, fabShape)
                            .testTag(primaryAddTestTag),
                    )
                    ROUTE_SCHEDULED -> ExtendedFloatingActionButton(
                        onClick = ::triggerPrimaryAddAction,
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text("Programar", fontWeight = FontWeight.Bold) },
                        shape = fabShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .border(1.5.dp, financeColors.activeBorder, fabShape)
                            .testTag(primaryAddTestTag),
                    )
                    ROUTE_ANALYTICS -> ExtendedFloatingActionButton(
                        onClick = ::triggerPrimaryAddAction,
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text("Categoría", fontWeight = FontWeight.Bold) },
                        shape = fabShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .border(1.5.dp, financeColors.activeBorder, fabShape)
                            .testTag(primaryAddTestTag),
                    )
                    ROUTE_GOALS -> ExtendedFloatingActionButton(
                        onClick = ::triggerPrimaryAddAction,
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text("Meta", fontWeight = FontWeight.Bold) },
                        shape = fabShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .border(1.5.dp, financeColors.activeBorder, fabShape)
                            .testTag(primaryAddTestTag),
                    )
                    else -> FloatingActionButton(
                        onClick = ::triggerPrimaryAddAction,
                        shape = fabShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .border(1.5.dp, financeColors.activeBorder, fabShape)
                            .testTag(primaryAddTestTag),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = primaryAddContentDescription,
                        )
                    }
                }
            }

            val currentTitle = when (currentRoute) {
                ROUTE_DASHBOARD -> stringResource(R.string.app_name)
                ROUTE_ACCOUNTS -> "Cuentas, Tarjetas y Préstamos"
                ROUTE_TRANSACTIONS -> "Movimientos y Calendario"
                ROUTE_SCHEDULED -> "Pagos e Ingresos Frecuentes"
                ROUTE_GOALS -> "Metas de Ahorro"
                ROUTE_ANALYTICS -> if (analyticsTabMode == AnalyticsTabMode.CATEGORIES) "Categorías y Presupuestos"
                else "Análisis Financiero"
                else -> stringResource(R.string.app_name)
            }

            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideScreen) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        TopDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = financeColors.raisedSurface,
                                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.testTag("nav_rail_${dest.route}"),
                            )
                        }
                    }
                    VerticalDivider(color = financeColors.subtleBorder)
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    topBar = {
                        Column {
                            TopAppBar(
                                navigationIcon = {
                                    Box(modifier = Modifier.padding(start = 8.dp, end = 4.dp)) {
                                        BorderedIconButton(
                                            icon = Icons.Rounded.Menu,
                                            contentDescription = "Abrir menú",
                                            onClick = { appScope.launch { drawerState.open() } },
                                            buttonSize = 38.dp,
                                            iconSize = 20.dp,
                                            modifier = Modifier.testTag("topbar_menu_button"),
                                        )
                                    }
                                },
                                title = {
                                    Text(
                                        text = currentTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                actions = {
                                    Box(modifier = Modifier.padding(end = 6.dp)) {
                                        PendingBellActionButton(
                                            pendingCount = state.pendingDetectedCount,
                                            onClick = { showPendingConfirmationsSheet = true },
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.background,
                                ),
                            )
                            HorizontalDivider(color = financeColors.subtleBorder)
                        }
                    },
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        if (isWideScreen) {
                            fabContent()
                        }
                    },
                    bottomBar = {
                        if (!isWideScreen) {
                            val dockItems = TopDestinations.map { dest ->
                                BottomDockItem(
                                    route = dest.route,
                                    label = stringResource(dest.labelRes),
                                    selectedIcon = dest.selectedIcon,
                                    unselectedIcon = dest.unselectedIcon,
                                )
                            }
                            FloatingBottomDock(
                                items = dockItems,
                                currentRoute = currentRoute,
                                onSelectRoute = ::navigateToTab,
                                onPrimaryAddClick = ::triggerPrimaryAddAction,
                                addContentDescription = primaryAddContentDescription,
                                addTestTag = primaryAddTestTag,
                            )
                        }
                    },
                ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_DASHBOARD,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp),
                    ) {
                        composable(ROUTE_DASHBOARD) {
                            DashboardScreen(
                                state = state,
                                onTogglePrivacy = viewModel::togglePrivacy,
                                onOpenMovementSheet = { mode, src, dst ->
                                    movementSheet = MovementSheetRequest(mode, src, dst)
                                },
                                onOpenAddAccount = { accountSheet = AccountSheetRequest() },
                                onNavigateToAccounts = { navigateToTab(ROUTE_ACCOUNTS) },
                                onNavigateToTransactions = {
                                    transactionsViewMode = TransactionsViewMode.LIST
                                    navigateToTab(ROUTE_TRANSACTIONS)
                                },
                                onNavigateToCalendar = {
                                    transactionsViewMode = TransactionsViewMode.CALENDAR
                                    navigateToTab(ROUTE_TRANSACTIONS)
                                },
                                onNavigateToScheduled = { navigateToTab(ROUTE_SCHEDULED) },
                                onNavigateToGoals = { navigateToTab(ROUTE_GOALS) },
                                onGoalClick = { goalId -> detailGoalId = goalId },
                                onPayScheduledNow = viewModel::executeScheduledPaymentNow,
                                onAccountClick = { acc -> detailAccountId = acc.id },
                                onScheduledClick = { item -> detailScheduledId = item.id },
                                onTransactionClick = { tx -> detailTransaction = tx },
                            )
                        }
                        composable(ROUTE_ACCOUNTS) {
                            AccountsScreen(
                                state = state,
                                onAccountClick = { acc -> detailAccountId = acc.id },
                                onAddAccount = { type -> accountSheet = AccountSheetRequest(initialType = type) },
                                onEditAccount = { acc -> accountSheet = AccountSheetRequest(editing = acc) },
                                onDeleteAccount = viewModel::deleteAccount,
                                onOpenMovementSheet = { mode, src, dst ->
                                    movementSheet = MovementSheetRequest(mode, src, dst)
                                },
                                onPayInstallmentMonth = viewModel::payInstallmentMonth,
                                onDeleteInstallmentPlan = viewModel::deleteInstallmentPlan,
                            )
                        }
                        composable(ROUTE_TRANSACTIONS) {
                            TransactionsScreen(
                                state = state,
                                viewMode = transactionsViewMode,
                                onViewModeChange = { transactionsViewMode = it },
                                onTransactionClick = { tx -> detailTransaction = tx },
                                onEditTransaction = { tx -> movementSheet = MovementSheetRequest(editing = tx) },
                                onOpenAddMovement = { mode, dateMillis ->
                                    movementSheet = MovementSheetRequest(mode = mode, initialDateMillis = dateMillis)
                                },
                                onDeleteTransaction = viewModel::deleteTransaction,
                                onScheduleForDate = { dateMillis ->
                                    scheduledSheet = ScheduledSheetRequest(
                                        initialKind = RecurringKind.ONE_TIME_PAYMENT,
                                        initialDateMillis = dateMillis,
                                    )
                                },
                                onScheduledClick = { item -> detailScheduledId = item.id },
                                onExecuteScheduledNow = viewModel::executeScheduledPaymentNow,
                                onAccountClick = { acc -> detailAccountId = acc.id },
                                onGoalClick = { goalId -> detailGoalId = goalId },
                            )
                        }
                        composable(ROUTE_SCHEDULED) {
                            ScheduledScreen(
                                state = state,
                                onAddScheduled = { kind -> scheduledSheet = ScheduledSheetRequest(initialKind = kind) },
                                onScheduledClick = { item -> detailScheduledId = item.id },
                                onEditScheduled = { item -> scheduledSheet = ScheduledSheetRequest(editing = item) },
                                onToggleScheduled = viewModel::toggleScheduledPayment,
                                onDeleteScheduled = viewModel::deleteScheduledPayment,
                                onPayNow = viewModel::executeScheduledPaymentNow,
                                onOpenNotifications = { showNotificationSettings = true },
                            )
                        }
                        composable(ROUTE_ANALYTICS) {
                            AnalyticsScreen(
                                state = state,
                                tabMode = analyticsTabMode,
                                onTabModeChange = { analyticsTabMode = it },
                                onSelectPeriod = viewModel::selectAnalyticsPeriod,
                                onShiftPeriod = viewModel::shiftAnalyticsPeriod,
                                onResetToCurrentPeriod = viewModel::resetAnalyticsToCurrent,
                                onSetCustomRange = viewModel::setAnalyticsCustomRange,
                                onSelectGranularity = viewModel::selectAnalyticsGranularity,
                                onKpiClick = { kind -> detailKpiKind = kind },
                                onCategoryDetailClick = { name -> detailCategoryName = name },
                                onOpenAddCategory = { categorySheet = CategorySheetRequest() },
                                onEditCategory = { cat -> categorySheet = CategorySheetRequest(editing = cat) },
                                onDeleteCategory = viewModel::deleteCategory,
                                onOpenAddBudget = { cat -> budgetSheet = BudgetSheetRequest(preselectedCategory = cat) },
                                onRemoveBudget = { cat -> viewModel.updateCategoryBudget(cat, 0.0) },
                                onOpenBackup = { showBackupSheet = true },
                                onExportMonthPdf = { year, month ->
                                    pendingAnalyticsPdfTarget = year to month
                                    analyticsPdfLauncher.launch(
                                        MonthlyPdfReportGenerator.suggestedPdfFileName(year, month)
                                    )
                                },
                            )
                        }
                        composable(ROUTE_GOALS) {
                            GoalsScreen(
                                state = state,
                                onCreateGoal = { goalSheet = GoalSheetRequest() },
                                onGoalClick = { goalId -> detailGoalId = goalId },
                                onOpenCalendar = {
                                    transactionsViewMode = TransactionsViewMode.CALENDAR
                                    navigateToTab(ROUTE_TRANSACTIONS)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    }

    // Detail Modal Sheets
    detailAccountId?.let { accId ->
        val account = state.accounts.firstOrNull { it.id == accId }
        if (account != null) {
            val ccSummary = state.creditCardSummaries.firstOrNull { it.card.id == account.id }
            val liquidDefault = state.accounts.firstOrNull { it.accountType.isLiquidAsset }?.id
            AccountDetailSheet(
                account = account,
                creditCardSummary = ccSummary,
                allAccounts = state.accounts,
                transactions = state.transactions,
                categories = state.categories,
                hideBalances = state.hideBalances,
                onDismiss = { detailAccountId = null },
                onEdit = {
                    detailAccountId = null
                    accountSheet = AccountSheetRequest(editing = account)
                },
                onTransferOrPay = {
                    detailAccountId = null
                    when (account.accountType) {
                        AccountType.CREDIT, AccountType.BANK_LOAN -> {
                            val payer = account.linkedAccountId?.takeIf { id -> state.accounts.any { it.id == id } } ?: liquidDefault
                            movementSheet = MovementSheetRequest(MovementSheetMode.TRANSFER, payer, account.id)
                        }
                        AccountType.LENT_LOAN -> {
                            val dst = account.linkedAccountId?.takeIf { id -> state.accounts.any { it.id == id } } ?: liquidDefault
                            movementSheet = MovementSheetRequest(MovementSheetMode.TRANSFER, account.id, dst)
                        }
                        else -> {
                            movementSheet = MovementSheetRequest(MovementSheetMode.TRANSFER, account.id, null)
                        }
                    }
                },
                onAddMovement = {
                    detailAccountId = null
                    movementSheet = MovementSheetRequest(MovementSheetMode.EXPENSE, account.id, null)
                },
                onTransactionClick = { tx ->
                    detailTransaction = tx
                },
                onViewPeriodHistory = {
                    detailCreditHistoryCardId = account.id
                },
            )
        } else {
            detailAccountId = null
        }
    }

    detailCreditHistoryCardId?.let { cardId ->
        val ccSummary = state.creditCardSummaries.firstOrNull { it.card.id == cardId }
        if (ccSummary != null) {
            CreditCardPeriodHistorySheet(
                summary = ccSummary,
                allAccounts = state.accounts,
                categories = state.categories,
                hideBalances = state.hideBalances,
                onDismiss = { detailCreditHistoryCardId = null },
                onTransactionClick = { tx -> detailTransaction = tx },
            )
        } else {
            detailCreditHistoryCardId = null
        }
    }

    detailScheduledId?.let { schedId ->
        val item = state.scheduledPayments.firstOrNull { it.id == schedId }
        if (item != null) {
            ScheduledDetailSheet(
                item = item,
                accounts = state.accounts,
                transactions = state.transactions,
                hideBalances = state.hideBalances,
                onDismiss = { detailScheduledId = null },
                onExecuteNow = {
                    viewModel.executeScheduledPaymentNow(item)
                    detailScheduledId = null
                },
                onEdit = {
                    detailScheduledId = null
                    scheduledSheet = ScheduledSheetRequest(editing = item)
                },
                onDelete = {
                    pendingDeleteScheduledFromDetail = item
                },
            )
        } else {
            detailScheduledId = null
        }
    }

    detailKpiKind?.let { kind ->
        AnalyticsKpiDetailSheet(
            kind = kind,
            state = state,
            onDismiss = { detailKpiKind = null },
        )
    }

    detailCategoryName?.let { catName ->
        AnalyticsCategoryDetailSheet(
            categoryName = catName,
            state = state,
            onDismiss = { detailCategoryName = null },
            onEditCategoryBudget = { cat ->
                detailCategoryName = null
                budgetSheet = BudgetSheetRequest(preselectedCategory = cat)
            },
            onTransactionClick = { tx ->
                detailTransaction = tx
            },
        )
    }

    detailTransaction?.let { tx ->
        TransactionDetailSheet(
            transaction = tx,
            accounts = state.accounts,
            categories = state.categories,
            installmentPlans = state.installmentPlans,
            hideBalances = state.hideBalances,
            onDismiss = { detailTransaction = null },
            onEdit = { target ->
                detailTransaction = null
                movementSheet = MovementSheetRequest(editing = target)
            },
            onDelete = { target -> pendingDeleteTxFromDetail = target },
        )
    }

    // Create / Edit / Confirm Modal Bottom Sheets
    movementSheet?.let { req ->
        val editingPlan = req.editing?.installmentPlanId?.let { pid ->
            state.installmentPlans.firstOrNull { it.id == pid }
        }
        val pending = req.confirmingPending
        val pendingNote = pending?.let { p ->
            val srcLabels = p.parsedSources.joinToString(" · ") { it.labelEs }
            val bankPart = p.bankHint.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            "Detectado vía $srcLabels$bankPart"
        }
        AddTransactionSheet(
            accounts = state.accounts,
            categories = state.categories,
            creditCardSummaries = state.creditCardSummaries,
            editingTransaction = req.editing,
            editingInstallmentPlan = editingPlan,
            initialMode = req.mode,
            preselectedAccountId = req.sourceAccountId ?: pending?.matchedAccountId,
            preselectedDestinationId = req.destinationAccountId,
            initialDateMillis = req.initialDateMillis ?: pending?.detectedAtMillis,
            initialTitle = pending?.merchantName,
            initialAmount = pending?.amount,
            initialCategoryName = pending?.suggestedCategory?.takeIf { it.isNotBlank() },
            initialNote = pendingNote,
            sheetTitleOverride = if (pending != null) "Confirmar movimiento" else null,
            confirmButtonLabel = if (pending != null) "Confirmar" else null,
            merchantRules = state.merchantRules,
            autoOpenScanOnStart = req.autoOpenScanOnStart,
            hideBalances = state.hideBalances,
            onDismiss = { movementSheet = null },
            onCreateAccountFirst = { suggestedType ->
                accountSheet = AccountSheetRequest(initialType = suggestedType)
            },
            onRecordIncomeOrExpense = { title, amount, type, categoryName, accountId, dateMillis, note ->
                if (pending != null) {
                    viewModel.confirmPendingAsIncomeOrExpense(
                        pendingId = pending.id,
                        title = title,
                        amount = amount,
                        type = type,
                        categoryName = categoryName,
                        accountId = accountId,
                        dateMillis = dateMillis,
                        note = note,
                    )
                } else {
                    viewModel.recordIncomeOrExpense(title, amount, type, categoryName, accountId, dateMillis, note)
                }
                movementSheet = null
            },
            onRecordTransfer = { title, amount, fromId, toId, dateMillis, note ->
                if (pending != null) {
                    viewModel.confirmPendingAsTransfer(
                        pendingId = pending.id,
                        title = title,
                        amount = amount,
                        fromAccountId = fromId,
                        toAccountId = toId,
                        dateMillis = dateMillis,
                        note = note,
                    )
                } else {
                    viewModel.recordTransfer(title, amount, fromId, toId, dateMillis, note)
                }
                movementSheet = null
            },
            onRecordInstallment = { cardId, desc, totalAmt, months, catName, dateMillis, note ->
                if (pending != null) {
                    viewModel.confirmPendingAsInstallment(
                        pendingId = pending.id,
                        creditCardId = cardId,
                        description = desc,
                        totalAmount = totalAmt,
                        totalMonths = months,
                        categoryName = catName,
                        startDateMillis = dateMillis,
                        note = note,
                    )
                } else {
                    viewModel.recordInstallmentPurchase(cardId, desc, totalAmt, months, catName, dateMillis, note)
                }
                movementSheet = null
            },
            onUpdateIncomeOrExpense = { txId, title, amount, type, categoryName, accountId, dateMillis, note ->
                viewModel.updateIncomeOrExpense(txId, title, amount, type, categoryName, accountId, dateMillis, note)
                movementSheet = null
            },
            onUpdateTransfer = { txId, title, amount, fromId, toId, dateMillis, note ->
                viewModel.updateTransfer(txId, title, amount, fromId, toId, dateMillis, note)
                movementSheet = null
            },
            onUpdateInstallment = { txId, cardId, desc, totalAmt, months, catName, dateMillis, note ->
                viewModel.updateInstallmentPurchase(txId, cardId, desc, totalAmt, months, catName, dateMillis, note)
                movementSheet = null
            },
        )
    }

    scheduledSheet?.let { req ->
        AddScheduledSheet(
            accounts = state.accounts,
            categories = state.categories,
            editingPayment = req.editing,
            initialKind = req.initialKind,
            initialDateMillis = req.initialDateMillis,
            hideBalances = state.hideBalances,
            onDismiss = { scheduledSheet = null },
            onCreateAccountFirst = { suggestedType ->
                accountSheet = AccountSheetRequest(initialType = suggestedType)
            },
            onSave = { payment ->
                viewModel.saveScheduledPayment(payment)
                scheduledSheet = null
            },
        )
    }

    accountSheet?.let { req ->
        AddAccountSheet(
            existingAccounts = state.accounts,
            editingAccount = req.editing,
            initialType = req.initialType,
            onDismiss = { accountSheet = null },
            onSave = { account, applyDisbursement ->
                viewModel.saveAccount(account, applyDisbursement)
                accountSheet = null
            },
        )
    }

    categorySheet?.let { req ->
        AddCategorySheet(
            editingCategory = req.editing,
            onDismiss = { categorySheet = null },
            onSave = { category ->
                viewModel.saveCategory(category)
                categorySheet = null
            },
        )
    }

    budgetSheet?.let { req ->
        AddBudgetSheet(
            categories = state.categories,
            preselectedCategory = req.preselectedCategory,
            onDismiss = { budgetSheet = null },
            onSave = { category, limit ->
                viewModel.updateCategoryBudget(category, limit)
                budgetSheet = null
            },
        )
    }

    if (showNotificationSettings) {
        NotificationSettingsSheet(
            accounts = state.accounts,
            scheduledPayments = state.scheduledPayments,
            hideBalances = state.hideBalances,
            pendingDetectedCount = state.pendingDetectedCount,
            onOpenPendingConfirmations = { showPendingConfirmationsSheet = true },
            onDismiss = { showNotificationSettings = false },
            onStatusMessage = { msg ->
                appScope.launch { snackbarHostState.showSnackbar(msg) }
            },
        )
    }

    if (showPendingConfirmationsSheet) {
        PendingTransactionsSheet(
            pendingItems = state.pendingDetectedTransactions,
            accounts = state.accounts,
            merchantRules = state.merchantRules,
            hideBalances = state.hideBalances,
            onDismiss = { showPendingConfirmationsSheet = false },
            onReviewItem = { pending ->
                val mode = when (pending.parsedTransactionType) {
                    TransactionType.INCOME -> MovementSheetMode.INCOME
                    TransactionType.TRANSFER -> MovementSheetMode.TRANSFER
                    TransactionType.EXPENSE -> MovementSheetMode.EXPENSE
                }
                movementSheet = MovementSheetRequest(
                    mode = mode,
                    sourceAccountId = pending.matchedAccountId,
                    initialDateMillis = pending.detectedAtMillis,
                    confirmingPending = pending,
                )
            },
            onDismissItem = { pending ->
                viewModel.dismissPendingDetectedTransaction(pending.id)
            },
            onDismissAll = {
                viewModel.dismissAllPendingDetectedTransactions()
            },
            onDeleteMerchantRule = viewModel::deleteMerchantRule,
            onClearMerchantRules = viewModel::clearAllMerchantRules,
        )
    }

    detailGoalId?.let { goalId ->
        val summary = state.goalSummaries.firstOrNull { it.goal.id == goalId }
        if (summary != null) {
            GoalDetailSheet(
                summary = summary,
                allAccounts = state.accounts,
                hideBalances = state.hideBalances,
                onDismiss = { detailGoalId = null },
                onEditGoal = {
                    detailGoalId = null
                    goalSheet = GoalSheetRequest(editing = summary.goal)
                },
                onDeleteGoal = {
                    viewModel.deleteSavingsGoal(summary.goal)
                    detailGoalId = null
                },
                onSetClosed = { closed ->
                    viewModel.setSavingsGoalClosed(summary.goal, closed)
                },
                onAccountClick = { acc ->
                    detailGoalId = null
                    detailAccountId = acc.id
                },
                onOpenCalendar = {
                    detailGoalId = null
                    transactionsViewMode = TransactionsViewMode.CALENDAR
                    navigateToTab(ROUTE_TRANSACTIONS)
                },
                onAddContribution = { dateMs, amount, note ->
                    viewModel.addGoalContribution(summary.goal.id, dateMs, amount, note)
                },
                onUpdateContribution = { contribId, dateMs, amount, note ->
                    viewModel.updateGoalContribution(contribId, dateMs, amount, note)
                },
                onDeleteContribution = { contribId ->
                    viewModel.deleteGoalContribution(contribId)
                },
                onMarkContributionPaid = { contribId, actualAmt, paidDateMs, fundingMode, srcAccId, note ->
                    viewModel.markGoalContributionPaid(
                        contributionId = contribId,
                        actualAmount = actualAmt,
                        paidDateMillis = paidDateMs,
                        fundingMode = fundingMode,
                        sourceAccountId = srcAccId,
                        note = note,
                    )
                },
                onUnmarkContributionPaid = { contribId ->
                    viewModel.unmarkGoalContributionPaid(contribId)
                },
            )
        } else {
            detailGoalId = null
        }
    }

    goalSheet?.let { req ->
        val existingContribs = req.editing?.id?.let { gid ->
            state.goalContributions.filter { it.goalId == gid }
        }.orEmpty()
        AddGoalSheet(
            accounts = state.accounts,
            editingGoal = req.editing,
            existingContributions = existingContribs,
            hideBalances = state.hideBalances,
            onDismiss = { goalSheet = null },
            onCreateAccountFirst = { suggestedType ->
                accountSheet = AccountSheetRequest(initialType = suggestedType)
            },
            onSave = { goal, drafts ->
                viewModel.saveSavingsGoalWithSchedule(goal, drafts)
                goalSheet = null
            },
        )
    }

    if (showBackupSheet) {
        BackupDataSheet(
            state = state,
            onExportBackupToUri = viewModel::exportBackupToUri,
            onExportCsvToUri = viewModel::exportCsvToUri,
            onExportMonthlyPdfToUri = viewModel::exportMonthlyPdfToUri,
            onGenerateMonthlyPdfFile = viewModel::generateMonthlyPdfCacheFile,
            onInspectBackupFromUri = viewModel::inspectBackupFromUri,
            onConfirmRestoreBackup = viewModel::restoreBackup,
            onDismiss = { showBackupSheet = false },
        )
    }
}
