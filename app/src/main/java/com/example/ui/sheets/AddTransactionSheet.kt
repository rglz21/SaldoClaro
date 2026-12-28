package com.example.ui.sheets

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountEntity
import com.example.data.model.AccountType
import com.example.data.model.CategoryEntity
import com.example.data.model.InstallmentPlanEntity
import com.example.data.model.MerchantRuleEntity
import com.example.data.model.TransactionEntity
import com.example.data.model.TransactionType
import com.example.ui.components.AccountPickerField
import com.example.ui.components.CalculatorAmountField
import com.example.ui.components.FinanceCalculatorKeypad
import com.example.ui.components.FinanceComboBox
import com.example.ui.components.GestureSafeModalBottomSheet
import com.example.ui.components.categoryIconByName
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalFinanceColors
import com.example.ui.viewmodel.CreditCardSummary
import com.example.util.AmountCalculatorEngine
import com.example.util.BankNotificationParser
import com.example.util.DateMath
import com.example.util.FinanceFormatters
import com.example.util.ReceiptScanner
import java.io.File
import java.util.Locale
import kotlinx.coroutines.launch

enum class MovementSheetMode(val labelEs: String) {
    EXPENSE("Gasto"),
    INCOME("Ingreso"),
    TRANSFER("Transferir"),
    MSI("MSI"),
}

private data class MsiOption(val months: Int, val label: String)

private val MsiPresets = listOf(
    MsiOption(3, "3 meses sin intereses"),
    MsiOption(6, "6 meses sin intereses"),
    MsiOption(9, "9 meses sin intereses"),
    MsiOption(12, "12 meses sin intereses"),
    MsiOption(18, "18 meses sin intereses"),
    MsiOption(24, "24 meses sin intereses"),
    MsiOption(0, "Otro plazo personalizado"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionSheet(
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    creditCardSummaries: List<CreditCardSummary> = emptyList(),
    editingTransaction: TransactionEntity? = null,
    editingInstallmentPlan: InstallmentPlanEntity? = null,
    initialMode: MovementSheetMode = MovementSheetMode.EXPENSE,
    preselectedAccountId: Long? = null,
    preselectedDestinationId: Long? = null,
    initialDateMillis: Long? = null,
    initialTitle: String? = null,
    initialAmount: Double? = null,
    initialCategoryName: String? = null,
    initialNote: String? = null,
    sheetTitleOverride: String? = null,
    confirmButtonLabel: String? = null,
    merchantRules: List<MerchantRuleEntity> = emptyList(),
    autoOpenScanOnStart: Boolean = false,
    hideBalances: Boolean = false,
    onDismiss: () -> Unit,
    onCreateAccountFirst: (AccountType) -> Unit,
    onRecordIncomeOrExpense: (
        title: String,
        amount: Double,
        type: TransactionType,
        categoryName: String,
        accountId: Long,
        dateMillis: Long,
        note: String,
    ) -> Unit,
    onRecordTransfer: (
        title: String,
        amount: Double,
        fromAccountId: Long,
        toAccountId: Long,
        dateMillis: Long,
        note: String,
    ) -> Unit,
    onRecordInstallment: (
        creditCardId: Long,
        description: String,
        totalAmount: Double,
        totalMonths: Int,
        categoryName: String,
        startDateMillis: Long,
        note: String,
    ) -> Unit,
    onUpdateIncomeOrExpense: (
        transactionId: Long,
        title: String,
        amount: Double,
        type: TransactionType,
        categoryName: String,
        accountId: Long,
        dateMillis: Long,
        note: String,
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onUpdateTransfer: (
        transactionId: Long,
        title: String,
        amount: Double,
        fromAccountId: Long,
        toAccountId: Long,
        dateMillis: Long,
        note: String,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onUpdateInstallment: (
        transactionId: Long,
        creditCardId: Long,
        description: String,
        totalAmount: Double,
        totalMonths: Int,
        categoryName: String,
        startDateMillis: Long,
        note: String,
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val financeColors = LocalFinanceColors.current
    val isEditing = editingTransaction != null
    val isEditingMsiPurchase = editingTransaction != null &&
        editingTransaction.transactionType == TransactionType.EXPENSE &&
        editingInstallmentPlan != null
    val creditCards = remember(accounts) { accounts.filter { it.accountType == AccountType.CREDIT } }

    val resolvedInitialMode = remember(editingTransaction?.id, editingInstallmentPlan?.id, initialMode) {
        when {
            isEditingMsiPurchase -> MovementSheetMode.MSI
            editingTransaction != null -> when (editingTransaction.transactionType) {
                TransactionType.EXPENSE -> MovementSheetMode.EXPENSE
                TransactionType.INCOME -> MovementSheetMode.INCOME
                TransactionType.TRANSFER -> MovementSheetMode.TRANSFER
            }
            else -> initialMode
        }
    }

    var mode by remember(editingTransaction?.id) { mutableStateOf(resolvedInitialMode) }
    var title by remember(editingTransaction?.id, editingInstallmentPlan?.id, initialTitle) {
        mutableStateOf(
            when {
                isEditingMsiPurchase -> editingInstallmentPlan?.description ?: editingTransaction?.title.orEmpty()
                editingTransaction != null -> editingTransaction.title
                !initialTitle.isNullOrBlank() -> initialTitle
                else -> ""
            }
        )
    }
    var amountExpression by remember(editingTransaction?.id, initialAmount) {
        mutableStateOf(
            when {
                editingTransaction != null ->
                    AmountCalculatorEngine.normalizeInitialAmount(String.format(Locale.US, "%.2f", editingTransaction.amount))
                initialAmount != null && initialAmount > 0.0 ->
                    AmountCalculatorEngine.normalizeInitialAmount(String.format(Locale.US, "%.2f", initialAmount))
                else -> ""
            }
        )
    }
    val amountEvaluation = remember(amountExpression) {
        AmountCalculatorEngine.evaluate(amountExpression)
    }
    var showCalculator by remember(editingTransaction?.id, initialAmount) {
        mutableStateOf(!isEditing && (initialAmount == null || initialAmount <= 0.0))
    }
    var note by remember(editingTransaction?.id, initialNote) {
        mutableStateOf(editingTransaction?.note ?: initialNote.orEmpty())
    }
    var selectedDateMillis by remember(editingTransaction?.id, initialDateMillis) {
        mutableLongStateOf(editingTransaction?.dateMillis ?: initialDateMillis ?: System.currentTimeMillis())
    }
    var showDatePicker by remember { mutableStateOf(false) }

    var selectedAccountId by remember(editingTransaction?.id, accounts, preselectedAccountId) {
        val defaultId = when {
            editingTransaction != null && accounts.any { it.id == editingTransaction.accountId } ->
                editingTransaction.accountId
            resolvedInitialMode == MovementSheetMode.MSI -> {
                creditCards.firstOrNull { it.id == preselectedAccountId }?.id
                    ?: creditCards.firstOrNull()?.id
            }
            preselectedAccountId != null && accounts.any { it.id == preselectedAccountId } -> preselectedAccountId
            resolvedInitialMode == MovementSheetMode.TRANSFER -> {
                accounts.firstOrNull { it.accountType.isLiquidAsset && it.id != preselectedDestinationId }?.id
                    ?: accounts.firstOrNull { it.id != preselectedDestinationId }?.id
            }
            else -> accounts.firstOrNull()?.id
        }
        mutableStateOf(defaultId)
    }

    var destinationAccountId by remember(editingTransaction?.id, accounts, preselectedDestinationId) {
        val defaultDest = when {
            editingTransaction?.destinationAccountId != null &&
                accounts.any { it.id == editingTransaction.destinationAccountId } ->
                editingTransaction.destinationAccountId
            preselectedDestinationId != null && accounts.any { it.id == preselectedDestinationId } ->
                preselectedDestinationId
            else -> accounts.firstOrNull { it.id != selectedAccountId }?.id
        }
        mutableStateOf(defaultDest)
    }

    val filteredCategories = remember(categories, mode, editingTransaction?.id) {
        val wantIncome = mode == MovementSheetMode.INCOME
        val base = categories.filter { it.isIncome == wantIncome }.ifEmpty { categories }
        val editCat = editingTransaction?.categoryLabel?.trim().orEmpty()
        val sameSideAsOriginal = editingTransaction != null &&
            ((editingTransaction.transactionType == TransactionType.INCOME) == wantIncome)
        if (sameSideAsOriginal && editCat.isNotEmpty() && base.none { it.name.equals(editCat, ignoreCase = true) }) {
            listOf(CategoryEntity(id = -1L, name = editCat, isIncome = wantIncome)) + base
        } else {
            base
        }
    }

    var selectedCategory by remember(editingTransaction?.id, initialCategoryName, filteredCategories) {
        val preferredName = editingTransaction?.categoryLabel ?: initialCategoryName
        val matched = preferredName?.let { catLabel ->
            filteredCategories.firstOrNull { it.name.equals(catLabel, ignoreCase = true) }
        }
        mutableStateOf(matched ?: filteredCategories.firstOrNull())
    }

    var selectedMsiPreset by remember(editingTransaction?.id, editingInstallmentPlan?.id) {
        val initialMonths = editingInstallmentPlan?.totalMonths ?: 6
        val matchingPreset = MsiPresets.firstOrNull { it.months == initialMonths } ?: MsiPresets.last()
        mutableStateOf(matchingPreset)
    }
    var customMsiMonthsText by remember(editingTransaction?.id, editingInstallmentPlan?.id) {
        mutableStateOf((editingInstallmentPlan?.totalMonths ?: 6).toString())
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showScanSourceDialog by remember(autoOpenScanOnStart) { mutableStateOf(autoOpenScanOnStart) }
    var isScanningReceipt by remember { mutableStateOf(false) }
    var scanFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var scanFeedbackIsError by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    fun processScannedImage(uri: Uri, tempFileToDelete: File? = null) {
        isScanningReceipt = true
        scanFeedbackMessage = null
        scanFeedbackIsError = false
        errorMessage = null
        coroutineScope.launch {
            val scanResult = ReceiptScanner.scanImageUri(context, uri)
            ReceiptScanner.deleteTempFileQuietly(tempFileToDelete)
            isScanningReceipt = false

            scanResult.onSuccess { detected ->
                val detectedAmount = detected.amount
                val detectedReason = detected.reason?.takeIf { it.isNotBlank() }

                if (detectedAmount != null && detectedAmount > 0.0) {
                    amountExpression = AmountCalculatorEngine.normalizeInitialAmount(
                        String.format(Locale.US, "%.2f", detectedAmount)
                    )
                    showCalculator = false
                }
                if (detectedReason != null) {
                    val learnedRule = BankNotificationParser.findMatchingMerchantRule(
                        merchantName = detectedReason,
                        rules = merchantRules,
                    )
                    title = learnedRule?.preferredTitle?.takeIf { it.isNotBlank() } ?: detectedReason
                    if (learnedRule != null && accounts.any { it.id == learnedRule.accountId }) {
                        selectedAccountId = learnedRule.accountId
                    }
                    if (mode != MovementSheetMode.TRANSFER && filteredCategories.isNotEmpty()) {
                        val txType = if (mode == MovementSheetMode.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
                        val suggestedCatName = learnedRule?.categoryName?.takeIf { it.isNotBlank() }
                            ?: BankNotificationParser.suggestCategoryName(
                                merchantName = detectedReason,
                                transactionType = txType,
                                categories = filteredCategories,
                            )
                        filteredCategories.firstOrNull { it.name.equals(suggestedCatName, ignoreCase = true) }
                            ?.let { selectedCategory = it }
                    }
                }

                when {
                    detectedAmount != null && detectedReason != null -> {
                        scanFeedbackIsError = false
                        scanFeedbackMessage = "Detectado: ${FinanceFormatters.currency(detectedAmount, hideBalances)} · $detectedReason"
                    }
                    detectedAmount != null -> {
                        scanFeedbackIsError = false
                        scanFeedbackMessage = "Monto detectado: ${FinanceFormatters.currency(detectedAmount, hideBalances)} (no se encontró motivo)"
                    }
                    detectedReason != null -> {
                        scanFeedbackIsError = false
                        scanFeedbackMessage = "Motivo detectado: $detectedReason (no se encontró monto)"
                    }
                    else -> {
                        scanFeedbackIsError = true
                        scanFeedbackMessage = "No se encontró monto ni motivo en la imagen. Intenta con una foto o captura más clara."
                    }
                }
            }.onFailure {
                scanFeedbackIsError = true
                scanFeedbackMessage = "No se pudo leer la imagen seleccionada. Intenta de nuevo."
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { selectedUri ->
        if (selectedUri != null) {
            processScannedImage(selectedUri)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        val capturedUri = pendingCameraUri
        val capturedFile = pendingCameraFile
        pendingCameraUri = null
        pendingCameraFile = null
        if (saved && capturedUri != null) {
            processScannedImage(capturedUri, tempFileToDelete = capturedFile)
        } else {
            ReceiptScanner.deleteTempFileQuietly(capturedFile)
        }
    }

    if (showScanSourceDialog) {
        AlertDialog(
            onDismissRequest = { showScanSourceDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "Escanear comprobante",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Elige una foto de tu factura o una captura de pantalla para detectar el monto y el motivo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        onClick = {
                            showScanSourceDialog = false
                            try {
                                val (uri, file) = ReceiptScanner.createTempScanImageUri(context)
                                pendingCameraUri = uri
                                pendingCameraFile = file
                                takePictureLauncher.launch(uri)
                            } catch (_: Exception) {
                                scanFeedbackIsError = true
                                scanFeedbackMessage = "No se pudo abrir la cámara en este dispositivo."
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = financeColors.elevatedSurface,
                        border = BorderStroke(1.dp, financeColors.interactiveBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_source_camera_option"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoCamera,
                                contentDescription = "Tomar foto",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Tomar foto",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Fotografiar ticket, recibo o factura",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = {
                            showScanSourceDialog = false
                            try {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            } catch (_: Exception) {
                                scanFeedbackIsError = true
                                scanFeedbackMessage = "No se pudo abrir el selector de imágenes."
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = financeColors.elevatedSurface,
                        border = BorderStroke(1.dp, financeColors.interactiveBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("scan_source_gallery_option"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Elegir captura o foto",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Elegir captura o foto",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Seleccionar captura de pantalla o galería",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                OutlinedButton(
                    onClick = { showScanSourceDialog = false },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.elevatedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Text("Cancelar")
                }
            },
        )
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            // Add 12h offset to avoid UTC midnight rolling back a day in local TZ
                            selectedDateMillis = it + 43_200_000L
                        }
                        showDatePicker = false
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, financeColors.activeBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.raisedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("Elegir") }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDatePicker = false },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.elevatedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("Cancelar") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    val canShowCalculator = accounts.isNotEmpty() && !(mode == MovementSheetMode.MSI && creditCards.isEmpty())
    val amountAccentColor = when (mode) {
        MovementSheetMode.INCOME -> financeColors.income
        MovementSheetMode.TRANSFER -> financeColors.transfer
        MovementSheetMode.EXPENSE, MovementSheetMode.MSI -> financeColors.expense
    }

    GestureSafeModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        customKeyboardOpen = showCalculator && canShowCalculator,
        onCloseCustomKeyboard = {
            if (AmountCalculatorEngine.hasPendingOperation(amountExpression)) {
                amountExpression = AmountCalculatorEngine.commitEquals(amountExpression)
            }
            showCalculator = false
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            Text(
                text = sheetTitleOverride ?: if (isEditing) "Editar movimiento" else "Registrar movimiento",
                style = MaterialTheme.typography.headlineSmall,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                MovementSheetMode.entries.forEachIndexed { index, item ->
                    SegmentedButton(
                        selected = mode == item,
                        onClick = {
                            mode = item
                            if (item == MovementSheetMode.MSI && creditCards.none { it.id == selectedAccountId }) {
                                selectedAccountId = creditCards.firstOrNull()?.id
                            } else if (item == MovementSheetMode.TRANSFER) {
                                if (selectedAccountId == null) {
                                    selectedAccountId = accounts.firstOrNull()?.id
                                }
                                if (destinationAccountId == null || destinationAccountId == selectedAccountId) {
                                    destinationAccountId = accounts.firstOrNull { it.id != selectedAccountId }?.id
                                }
                            } else if (selectedAccountId == null) {
                                selectedAccountId = accounts.firstOrNull()?.id
                            }
                            errorMessage = null
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, MovementSheetMode.entries.size),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = financeColors.raisedSurface,
                            activeContentColor = MaterialTheme.colorScheme.onSurface,
                            activeBorderColor = MaterialTheme.colorScheme.primary,
                            inactiveContainerColor = MaterialTheme.colorScheme.surface,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            inactiveBorderColor = financeColors.interactiveBorder,
                        ),
                        modifier = Modifier.testTag("movement_mode_${item.name.lowercase()}"),
                    ) {
                        Text(item.labelEs, maxLines = 1)
                    }
                }
            }

            if (accounts.isEmpty()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, financeColors.subtleBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Primero crea al menos una cuenta o tarjeta para asociar tus movimientos.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = {
                                onDismiss()
                                onCreateAccountFirst(AccountType.DEBIT)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.activeBorder),
                        ) {
                            Text("Agregar cuenta o tarjeta")
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                return@Column
            }

            if (mode == MovementSheetMode.MSI && creditCards.isEmpty()) {
                Surface(
                    color = financeColors.elevatedSurface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Necesitas registrar una Tarjeta de Crédito para agregar compras a Meses Sin Intereses.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Button(
                            onClick = {
                                onDismiss()
                                onCreateAccountFirst(AccountType.CREDIT)
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, financeColors.activeBorder),
                        ) {
                            Text("Agregar Tarjeta de Crédito")
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                return@Column
            }

            // Escanear button placed directly between transaction type selector and Monto field
            OutlinedButton(
                onClick = {
                    showCalculator = false
                    showScanSourceDialog = true
                },
                enabled = !isScanningReceipt,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isScanningReceipt) MaterialTheme.colorScheme.primary else financeColors.interactiveBorder,
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = financeColors.elevatedSurface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("tx_scan_receipt_button"),
            ) {
                if (isScanningReceipt) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Escaneando imagen...",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.DocumentScanner,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Escanear",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "· Foto o captura",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AnimatedVisibility(
                visible = scanFeedbackMessage != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                scanFeedbackMessage?.let { msg ->
                    Surface(
                        color = financeColors.elevatedSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (scanFeedbackIsError) MaterialTheme.colorScheme.error else financeColors.activeBorder,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tx_scan_feedback_banner"),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (scanFeedbackIsError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            CalculatorAmountField(
                label = if (mode == MovementSheetMode.MSI) "Monto total de la compra ($)" else "Monto ($)",
                expression = amountExpression,
                isCalculatorOpen = showCalculator && canShowCalculator,
                amountAccentColor = amountAccentColor,
                onOpenCalculator = {
                    showCalculator = true
                    errorMessage = null
                },
                testTag = "tx_amount_input",
            )

            // Quick-fill buttons when paying a Credit Card
            val destCreditSummary = remember(mode, destinationAccountId, creditCardSummaries) {
                if (mode == MovementSheetMode.TRANSFER) {
                    creditCardSummaries.firstOrNull { it.card.id == destinationAccountId }
                } else null
            }
            if (!isEditing && destCreditSummary != null &&
                (destCreditSummary.periodAmountDue > 0.004 || destCreditSummary.card.balance > 0.004)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (destCreditSummary.periodAmountDue > 0.004) {
                        OutlinedButton(
                            onClick = {
                                amountExpression = AmountCalculatorEngine.normalizeInitialAmount(
                                    String.format(Locale.US, "%.2f", destCreditSummary.periodAmountDue)
                                )
                                errorMessage = null
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, financeColors.interactiveBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = financeColors.elevatedSurface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tx_quick_fill_period_due"),
                        ) {
                            Text(
                                text = "Periodo: ${FinanceFormatters.currency(destCreditSummary.periodAmountDue, hideBalances)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                maxLines = 1,
                            )
                        }
                    }
                    if (destCreditSummary.card.balance - destCreditSummary.periodAmountDue > 0.004) {
                        OutlinedButton(
                            onClick = {
                                amountExpression = AmountCalculatorEngine.normalizeInitialAmount(
                                    String.format(Locale.US, "%.2f", destCreditSummary.card.balance)
                                )
                                errorMessage = null
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, financeColors.interactiveBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = financeColors.elevatedSurface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tx_quick_fill_total_debt"),
                        ) {
                            Text(
                                text = "Total: ${FinanceFormatters.currency(destCreditSummary.card.balance, hideBalances)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it; errorMessage = null },
                label = {
                    Text(
                        when (mode) {
                            MovementSheetMode.EXPENSE -> "Concepto (ej. Almuerzo, Gasolina)"
                            MovementSheetMode.INCOME -> "Concepto (ej. Salario, Reembolso)"
                            MovementSheetMode.TRANSFER -> "Concepto (ej. Pago TDC, Ahorro)"
                            MovementSheetMode.MSI -> "Producto / Compra (ej. Laptop, Vuelo)"
                        }
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) showCalculator = false }
                    .testTag("tx_title_input"),
            )

            // Source Account Picker Sheet
            val selectableAccounts = if (mode == MovementSheetMode.MSI) creditCards else accounts
            val selectedAccount = selectableAccounts.firstOrNull { it.id == selectedAccountId }
            AccountPickerField(
                label = when (mode) {
                    MovementSheetMode.EXPENSE -> "Cuenta o tarjeta de cargo"
                    MovementSheetMode.INCOME -> "Cuenta donde entra el dinero"
                    MovementSheetMode.TRANSFER -> "Cuenta origen"
                    MovementSheetMode.MSI -> "Tarjeta de crédito"
                },
                accounts = selectableAccounts,
                selectedAccount = selectedAccount,
                hideBalances = hideBalances,
                onAccountSelected = { acc ->
                    if (acc != null) {
                        selectedAccountId = acc.id
                        if (destinationAccountId == acc.id) {
                            destinationAccountId = accounts.firstOrNull { it.id != acc.id }?.id
                        }
                        errorMessage = null
                    }
                },
                onAddAccount = { suggestedType ->
                    onCreateAccountFirst(if (mode == MovementSheetMode.MSI) AccountType.CREDIT else suggestedType)
                },
                testTag = "tx_source_account_combobox",
            )

            // Destination Account Picker Sheet for Transfer
            if (mode == MovementSheetMode.TRANSFER && accounts.size >= 2) {
                val destOptions = accounts.filter { it.id != selectedAccountId }
                val selectedDest = destOptions.firstOrNull { it.id == destinationAccountId }
                AccountPickerField(
                    label = "Cuenta, tarjeta o préstamo destino",
                    accounts = destOptions,
                    selectedAccount = selectedDest,
                    hideBalances = hideBalances,
                    onAccountSelected = { acc ->
                        if (acc != null) {
                            destinationAccountId = acc.id
                            if (!isEditing && acc.accountType == AccountType.CREDIT) {
                                val linkedId = acc.linkedAccountId
                                if (linkedId != null && linkedId != acc.id && accounts.any { it.id == linkedId }) {
                                    selectedAccountId = linkedId
                                }
                            }
                            errorMessage = null
                        }
                    },
                    onAddAccount = { suggestedType -> onCreateAccountFirst(suggestedType) },
                    testTag = "tx_dest_account_combobox",
                )
            }

            // MSI Term ComboBox
            if (mode == MovementSheetMode.MSI) {
                FinanceComboBox(
                    label = "Plazo en meses sin intereses",
                    options = MsiPresets,
                    selectedOption = selectedMsiPreset,
                    optionLabel = { it.label },
                    onOptionSelected = { preset ->
                        selectedMsiPreset = preset
                        if (preset.months > 0) {
                            customMsiMonthsText = preset.months.toString()
                        }
                    },
                    testTag = "tx_msi_months_combobox",
                )
                if (selectedMsiPreset.months == 0) {
                    OutlinedTextField(
                        value = customMsiMonthsText,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) customMsiMonthsText = it },
                        label = { Text("Número de meses") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { if (it.isFocused) showCalculator = false },
                    )
                }
                val totalAmt = amountEvaluation.value?.toDouble() ?: 0.0
                val months = if (selectedMsiPreset.months > 0) selectedMsiPreset.months else (customMsiMonthsText.toIntOrNull() ?: 0)
                if (totalAmt > 0.0 && months >= 2) {
                    Surface(
                        color = financeColors.elevatedSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, financeColors.subtleBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Cuota mensual estimada",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = FinanceFormatters.currency(totalAmt / months),
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono),
                                fontWeight = FontWeight.Bold,
                                color = financeColors.expense,
                            )
                        }
                    }
                }
            }

            // Category ComboBox
            if (mode != MovementSheetMode.TRANSFER && filteredCategories.isNotEmpty()) {
                FinanceComboBox(
                    label = "Categoría",
                    options = filteredCategories,
                    selectedOption = selectedCategory,
                    optionLabel = { it.name },
                    optionSubtitle = { cat ->
                        if (cat.monthlyBudget > 0.0) "Presupuesto: ${FinanceFormatters.currency(cat.monthlyBudget)}/mes"
                        else null
                    },
                    optionLeadingIcon = { categoryIconByName(it.name, it.iconKey) },
                    onOptionSelected = { selectedCategory = it },
                    testTag = "tx_category_combobox",
                )
            }

            // Date selector with clear active state highlight
            val todayStart = remember { DateMath.startOfDay(System.currentTimeMillis()) }
            val yesterdayStart = remember(todayStart) { todayStart - 86_400_000L }
            val selectedDayStart = DateMath.startOfDay(selectedDateMillis)
            val isToday = selectedDayStart == todayStart
            val isYesterday = selectedDayStart == yesterdayStart
            val isCustomDate = !isToday && !isYesterday

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Fecha: ${FinanceFormatters.fullDate(selectedDateMillis)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DateOptionButton(
                        label = "Hoy",
                        selected = isToday,
                        onClick = { selectedDateMillis = System.currentTimeMillis() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tx_date_today"),
                    )
                    DateOptionButton(
                        label = "Ayer",
                        selected = isYesterday,
                        onClick = { selectedDateMillis = System.currentTimeMillis() - 86_400_000L },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tx_date_yesterday"),
                    )
                    DateOptionButton(
                        label = if (isCustomDate) FinanceFormatters.shortDate(selectedDateMillis) else "Otra fecha",
                        selected = isCustomDate,
                        showCalendarIcon = !isCustomDate,
                        onClick = {
                            showCalculator = false
                            showDatePicker = true
                        },
                        modifier = Modifier
                            .weight(1.35f)
                            .testTag("tx_date_custom"),
                    )
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Nota (opcional)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) showCalculator = false },
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.interactiveBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = financeColors.elevatedSurface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Cancelar")
                }
                Button(
                    onClick = {
                        if (amountEvaluation.errorMessage != null) {
                            errorMessage = amountEvaluation.errorMessage
                            return@Button
                        }
                        val amount = amountEvaluation.value?.toDouble() ?: 0.0
                        if (amount <= 0.0) {
                            errorMessage = "Ingresa un monto válido mayor a 0."
                            return@Button
                        }
                        val sourceId = selectedAccountId
                        if (sourceId == null) {
                            errorMessage = "Selecciona una cuenta o tarjeta."
                            return@Button
                        }

                        when (mode) {
                            MovementSheetMode.EXPENSE, MovementSheetMode.INCOME -> {
                                val catName = selectedCategory?.name ?: "Otros"
                                val resolvedTitle = title.trim().ifEmpty { catName }
                                val txType = if (mode == MovementSheetMode.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
                                if (editingTransaction != null) {
                                    onUpdateIncomeOrExpense(
                                        editingTransaction.id,
                                        resolvedTitle,
                                        amount,
                                        txType,
                                        catName,
                                        sourceId,
                                        selectedDateMillis,
                                        note,
                                    )
                                } else {
                                    onRecordIncomeOrExpense(
                                        resolvedTitle,
                                        amount,
                                        txType,
                                        catName,
                                        sourceId,
                                        selectedDateMillis,
                                        note,
                                    )
                                }
                            }

                            MovementSheetMode.TRANSFER -> {
                                val destId = destinationAccountId
                                if (destId == null || destId == sourceId) {
                                    errorMessage = "Selecciona una cuenta de destino diferente."
                                    return@Button
                                }
                                if (editingTransaction != null) {
                                    onUpdateTransfer(
                                        editingTransaction.id,
                                        title,
                                        amount,
                                        sourceId,
                                        destId,
                                        selectedDateMillis,
                                        note,
                                    )
                                } else {
                                    onRecordTransfer(title, amount, sourceId, destId, selectedDateMillis, note)
                                }
                            }

                            MovementSheetMode.MSI -> {
                                val months = if (selectedMsiPreset.months > 0) {
                                    selectedMsiPreset.months
                                } else {
                                    customMsiMonthsText.toIntOrNull() ?: 0
                                }
                                if (months < 2) {
                                    errorMessage = "Ingresa al menos 2 meses sin intereses."
                                    return@Button
                                }
                                val catName = selectedCategory?.name ?: "Compras"
                                val desc = title.trim().ifEmpty { catName }
                                if (editingTransaction != null) {
                                    onUpdateInstallment(
                                        editingTransaction.id,
                                        sourceId,
                                        desc,
                                        amount,
                                        months,
                                        catName,
                                        selectedDateMillis,
                                        note,
                                    )
                                } else {
                                    onRecordInstallment(
                                        sourceId,
                                        desc,
                                        amount,
                                        months,
                                        catName,
                                        selectedDateMillis,
                                        note,
                                    )
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, financeColors.activeBorder),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("save_tx_button"),
                ) {
                    Text(confirmButtonLabel ?: if (isEditing) "Guardar cambios" else "Guardar")
                }
            }

            Spacer(Modifier.height(14.dp))
            }

            AnimatedVisibility(
                visible = showCalculator && canShowCalculator,
                enter = expandVertically(expandFrom = androidx.compose.ui.Alignment.Bottom) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = androidx.compose.ui.Alignment.Bottom) + fadeOut(),
            ) {
                FinanceCalculatorKeypad(
                    expression = amountExpression,
                    amountAccentColor = amountAccentColor,
                    onExpressionChange = { next ->
                        amountExpression = next
                        errorMessage = null
                    },
                    onDone = { showCalculator = false },
                )
            }
        }
    }
}

@Composable
private fun DateOptionButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCalendarIcon: Boolean = false,
) {
    val financeColors = LocalFinanceColors.current
    if (selected) {
        Button(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier = modifier,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(label, maxLines = 1)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, financeColors.interactiveBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = financeColors.elevatedSurface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier = modifier,
        ) {
            if (showCalendarIcon) {
                Icon(
                    imageVector = Icons.Rounded.CalendarToday,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(label, maxLines = 1)
        }
    }
}
