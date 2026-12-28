package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.AccountEntity
import com.example.data.model.DetectedNotificationSource
import com.example.data.model.MerchantRuleEntity
import com.example.data.model.PendingDetectedTransactionEntity
import com.example.data.model.TransactionType
import com.example.notifications.AutoDetectPreferences
import com.example.notifications.AutoDetectPreferencesManager
import com.example.ui.components.BorderedIconButton
import com.example.ui.components.GestureSafeModalBottomSheet
import com.example.ui.components.PillBadge
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.util.BankNotificationParser
import com.example.util.FinanceFormatters

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PendingTransactionsSheet(
    pendingItems: List<PendingDetectedTransactionEntity>,
    accounts: List<AccountEntity>,
    merchantRules: List<MerchantRuleEntity> = emptyList(),
    hideBalances: Boolean,
    onDismiss: () -> Unit,
    onReviewItem: (PendingDetectedTransactionEntity) -> Unit,
    onDismissItem: (PendingDetectedTransactionEntity) -> Unit,
    onDismissAll: () -> Unit,
    onDeleteMerchantRule: (String) -> Unit = {},
    onClearMerchantRules: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current

    var isListenerEnabled by remember {
        mutableStateOf(AutoDetectPreferencesManager.isNotificationListenerEnabled(context))
    }
    var prefs by remember {
        mutableStateOf(AutoDetectPreferencesManager.getPreferences(context))
    }
    var showConfigPanel by remember { mutableStateOf(false) }
    var confirmDismissAll by remember { mutableStateOf(false) }

    // Re-check Android Notification Access permission as soon as the user returns from Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isListenerEnabled = AutoDetectPreferencesManager.isNotificationListenerEnabled(context)
                prefs = AutoDetectPreferencesManager.getPreferences(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun updatePrefs(updated: AutoDetectPreferences) {
        prefs = updated
        AutoDetectPreferencesManager.savePreferences(context, updated)
    }

    val accountById = remember(accounts) { accounts.associateBy { it.id } }

    if (confirmDismissAll) {
        AlertDialog(
            onDismissRequest = { confirmDismissAll = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Descartar todos los pendientes") },
            text = {
                Text(
                    "Se descartarán ${pendingItems.size} movimientos pendientes de confirmar. No se guardarán en tus cuentas."
                )
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        confirmDismissAll = false
                        onDismissAll()
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                ) { Text("Descartar todos", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { confirmDismissAll = false },
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                ) { Text("Cancelar") }
            },
        )
    }

    GestureSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(financeColors.raisedSurface)
                            .border(1.dp, financeColors.interactiveBorder, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (pendingItems.isNotEmpty()) Icons.Rounded.NotificationsActive
                            else Icons.Rounded.NotificationsNone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Por confirmar",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            if (pendingItems.isNotEmpty()) {
                                PillBadge(
                                    text = "${pendingItems.size}",
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                        Text(
                            text = if (isListenerEnabled && prefs.enabled) "Detección activa · sin duplicados"
                            else "Detección automática inactiva",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                BorderedIconButton(
                    icon = Icons.Rounded.Tune,
                    contentDescription = "Configurar fuentes de detección",
                    onClick = { showConfigPanel = !showConfigPanel },
                    buttonSize = 38.dp,
                    iconSize = 19.dp,
                    modifier = Modifier.testTag("pending_toggle_config_button"),
                )
            }

            Text(
                text = "Estos movimientos llegaron como avisos de cobro o compra por WhatsApp, SMS o correo. Revisa cada uno para guardarlo o descártalo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Notification Access permission card if not yet enabled
            if (!isListenerEnabled) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Activa la lectura de notificaciones",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Autoriza a FinanR en \"Acceso a notificaciones\" de Android para detectar cobros bancarios en WhatsApp, SMS y correo localmente. Si llegan varios avisos de una misma compra, se agrupan en uno solo y nunca se registran hasta que los confirmes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                AutoDetectPreferencesManager.openNotificationListenerSettings(context)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pending_enable_listener_button"),
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Abrir acceso a notificaciones", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Collapsible Auto-Detect Source Configuration
            AnimatedVisibility(
                visible = showConfigPanel,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Fuentes de detección automática",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        SourceToggleRow(
                            title = "Detección activa",
                            subtitle = "Escucha avisos bancarios y los envía a Por confirmar",
                            checked = prefs.enabled,
                            onCheckedChange = { updatePrefs(prefs.copy(enabled = it)) },
                            testTag = "autodetect_master_switch",
                        )
                        HorizontalDivider(color = financeColors.subtleBorder)
                        SourceToggleRow(
                            title = "Notificaciones de WhatsApp",
                            subtitle = "Cobros y alertas bancarias recibidas por WhatsApp",
                            checked = prefs.detectWhatsApp,
                            enabled = prefs.enabled,
                            onCheckedChange = { updatePrefs(prefs.copy(detectWhatsApp = it)) },
                            testTag = "autodetect_whatsapp_switch",
                        )
                        SourceToggleRow(
                            title = "Notificaciones SMS",
                            subtitle = "Avisos de consumo por mensajes de texto",
                            checked = prefs.detectSms,
                            enabled = prefs.enabled,
                            onCheckedChange = { updatePrefs(prefs.copy(detectSms = it)) },
                            testTag = "autodetect_sms_switch",
                        )
                        SourceToggleRow(
                            title = "Notificaciones de correo",
                            subtitle = "Alertas bancarias recibidas en Gmail, Outlook u otros",
                            checked = prefs.detectEmail,
                            enabled = prefs.enabled,
                            onCheckedChange = { updatePrefs(prefs.copy(detectEmail = it)) },
                            testTag = "autodetect_email_switch",
                        )
                        HorizontalDivider(color = financeColors.subtleBorder)
                        SourceToggleRow(
                            title = "Avisar cuando haya pendientes",
                            subtitle = "Muestra una notificación en tu teléfono al detectar compras",
                            checked = prefs.notifyOnPending,
                            enabled = prefs.enabled,
                            onCheckedChange = { updatePrefs(prefs.copy(notifyOnPending = it)) },
                            testTag = "autodetect_notify_switch",
                        )
                        OutlinedButton(
                            onClick = { AutoDetectPreferencesManager.openNotificationListenerSettings(context) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.interactiveBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isListenerEnabled) "Gestionar permiso en Android" else "Activar permiso en Android",
                            )
                        }

                        HorizontalDivider(color = financeColors.subtleBorder)

                        // Learned Merchant Rules Section
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Reglas aprendidas (${merchantRules.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            if (merchantRules.size > 1) {
                                OutlinedButton(
                                    onClick = onClearMerchantRules,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("pending_clear_rules_button"),
                                ) {
                                    Text(
                                        text = "Borrar todas",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        if (merchantRules.isEmpty()) {
                            Text(
                                text = "Cuando confirmes un comercio, FinanR recordará su nombre, cuenta y categoría automáticamente para futuras compras.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                merchantRules.take(12).forEach { rule ->
                                    val accName = accountById[rule.accountId]?.name ?: "Cuenta"
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, financeColors.subtleBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("merchant_rule_row_${rule.normalizedKey}"),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(1.dp),
                                            ) {
                                                Text(
                                                    text = rule.preferredTitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "$accName · ${rule.categoryName} · ${rule.useCount}x",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteMerchantRule(rule.normalizedKey) },
                                                modifier = Modifier.testTag("delete_rule_${rule.normalizedKey}"),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Eliminar regla ${rule.preferredTitle}",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Pending Transactions List or Empty State
            if (pendingItems.isEmpty()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp),
                        )
                        Text(
                            text = "Todo al día",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "No tienes transacciones pendientes por confirmar. Cuando llegue una notificación de cobro o compra desde WhatsApp, SMS o correo, aparecerá aquí para que la revises.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    pendingItems.forEach { item ->
                        val matchedAccount = item.matchedAccountId?.let { accountById[it] }
                        val hasLearnedRule = remember(item.merchantName, merchantRules) {
                            BankNotificationParser.findMatchingMerchantRule(item.merchantName, merchantRules) != null
                        }
                        PendingTransactionCard(
                            item = item,
                            matchedAccount = matchedAccount,
                            hasLearnedRule = hasLearnedRule,
                            hideBalances = hideBalances,
                            onDismissItem = { onDismissItem(item) },
                            onReviewItem = { onReviewItem(item) },
                        )
                    }
                }

                if (pendingItems.size > 1) {
                    OutlinedButton(
                        onClick = { confirmDismissAll = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, financeColors.interactiveBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pending_dismiss_all_button"),
                    ) {
                        Text(
                            text = "Descartar todos (${pendingItems.size})",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cerrar")
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PendingTransactionCard(
    item: PendingDetectedTransactionEntity,
    matchedAccount: AccountEntity?,
    hasLearnedRule: Boolean,
    hideBalances: Boolean,
    onDismissItem: () -> Unit,
    onReviewItem: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current
    val txType = item.parsedTransactionType
    val amountColor = when (txType) {
        TransactionType.INCOME -> financeColors.income
        TransactionType.TRANSFER -> financeColors.transfer
        TransactionType.EXPENSE -> financeColors.expense
    }
    val amountPrefix = when (txType) {
        TransactionType.INCOME -> "+"
        TransactionType.TRANSFER -> ""
        TransactionType.EXPENSE -> "-"
    }
    val bankSubtitle = BankNotificationParser.formatBankSubtitle(
        bankHint = item.bankHint,
        cardLastFour = item.cardLastFour,
        matchedAccount = matchedAccount,
    )
    val sources = item.parsedSources

    Surface(
        color = financeColors.elevatedSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, financeColors.interactiveBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pending_card_${item.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.merchantName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = bankSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = FinanceFormatters.dateTime(item.detectedAtMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = amountPrefix + FinanceFormatters.currency(item.amount, hideBalances),
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                    fontWeight = FontWeight.Bold,
                    color = amountColor,
                )
            }

            // Source chips (shows deduplication clearly when Wallet + SMS + Correo merge into 1)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                sources.forEach { src ->
                    PillBadge(
                        text = src.labelEs,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (sources.size > 1) {
                    PillBadge(
                        text = "${sources.size} avisos unidos",
                        containerColor = financeColors.raisedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (hasLearnedRule) {
                    PillBadge(
                        text = "Regla aprendida",
                        containerColor = financeColors.raisedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            HorizontalDivider(color = financeColors.subtleBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onDismissItem,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("pending_dismiss_${item.id}"),
                ) {
                    Text(
                        text = "Descartar",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = onReviewItem,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("pending_review_${item.id}"),
                ) {
                    Text(
                        text = "Revisar",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}
