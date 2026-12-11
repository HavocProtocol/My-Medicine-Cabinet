package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.boxscan.models.MedForm
import com.example.boxscan.models.MedicineDraft
import com.example.boxscan.ui.BoxScanScreen
import com.example.data.MedicationRefillClassification
import com.example.safety.ExpiryService
import com.example.safety.MedicineExpirationStatus
import com.example.schedule.ScheduleFrequency
import com.example.ui.components.DosageFrequencySelector
import com.example.ui.components.MonthYearPickerDialog
import com.example.ui.components.encodeDaysMask
import com.example.ui.components.formatDosageFrequencySummary
import com.example.ui.utils.getLocalizedName
import com.example.ui.viewmodels.AppViewModel
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddMedicineScreen(
    initialTradeName: String? = null,
    initialManufacturer: String? = null,
    prefillDraft: MedicineDraft? = null,
    onSave: () -> Unit,
    onBack: () -> Unit = {},
    viewModel: AppViewModel = viewModel()
) {
    val context = LocalContext.current
    // Allow launching BoxScanScreen directly from AddMedicineScreen as well as receiving prefillDraft from route
    var showInlineBoxScanner by remember { mutableStateOf(false) }
    var activeDraft by remember(prefillDraft) { mutableStateOf(prefillDraft) }
    val warningDays by viewModel.expiryWarningDays.collectAsState()

    val formTablets = stringResource(R.string.form_tablets)
    val formCapsules = stringResource(R.string.form_capsules)
    val formSyrup = stringResource(R.string.form_syrup)
    val formCream = stringResource(R.string.form_cream)
    val formSpray = stringResource(R.string.form_spray)
    val formDrops = stringResource(R.string.form_drops)
    val formInjections = stringResource(R.string.form_injections)
    val formOther = stringResource(R.string.form_other)

    val forms = listOf(
        formTablets,
        formCapsules,
        formSyrup,
        formCream,
        formSpray,
        formDrops,
        formInjections,
        formOther
    )
    val defaultForm = forms.firstOrNull() ?: ""
    val defaultUnit = stringResource(R.string.unit_package)
    val refrigeratorLocLabel = stringResource(R.string.loc_refrigerator)

    var tradeName by remember { mutableStateOf(initialTradeName ?: "") }
    var scientificName by remember { mutableStateOf("") }
    var strength by remember { mutableStateOf("") }
    var form by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("1") }
    var manufacturer by remember { mutableStateOf(initialManufacturer ?: "") }
    var batchNumber by remember { mutableStateOf("") }
    var storageLocation by remember { mutableStateOf("") }
    var needsRefrigeration by remember { mutableStateOf(false) }
    var indications by remember { mutableStateOf("") }
    var userNotes by remember { mutableStateOf("") }

    // Section 4.1: Medication Refill Classification (mutually exclusive checkboxes)
    var refillClassification by remember {
        mutableStateOf(MedicationRefillClassification.ONE_TIME)
    }

    // Section 6.1: Prescribed Dosage & Administration Route dropdowns
    val dosageAmountOptions = remember {
        listOf("0.5", "1", "1.5", "2", "2.5", "5", "10", "15", "20", "Other")
    }
    var selectedDosageOption by remember { mutableStateOf("1") }
    var customDosageAmount by remember { mutableStateOf("") }
    var dosageDropdownExpanded by remember { mutableStateOf(false) }

    val administrationRouteOptions = listOf(
        "Oral" to stringResource(R.string.sched_route_oral),
        "Topical" to stringResource(R.string.sched_route_topical),
        "Inhalation" to stringResource(R.string.sched_route_inhalation),
        "Injection" to stringResource(R.string.sched_route_injection),
        "Drops (Eye/Ear/Nasal)" to stringResource(R.string.route_drops_eye_ear_nasal),
        "Sublingual" to stringResource(R.string.route_sublingual),
        "Nasal" to stringResource(R.string.route_nasal),
        "Ophthalmic" to stringResource(R.string.route_ophthalmic),
        "Otic" to stringResource(R.string.route_otic),
        "Other" to stringResource(R.string.route_other)
    )
    var selectedRouteOption by remember { mutableStateOf("Oral") }
    var customRouteText by remember { mutableStateOf("") }
    var routeDropdownExpanded by remember { mutableStateOf(false) }

    // Track whether fields were prefilled from OCR and whether OCR expiry has been explicitly confirmed
    var isOcrPrefilled by remember { mutableStateOf(false) }
    var ocrExpiryConfirmed by remember { mutableStateOf(true) }
    var submissionErrorMessage by remember { mutableStateOf<String?>(null) }

    val allCategories by viewModel.allCategories.collectAsState()
    var selectedCategories by remember { mutableStateOf(setOf<Int>()) }
    var formExpanded by remember { mutableStateOf(false) }

    // Dosage frequency state (persisted on Medicine & prefilled into Medication Schedule)
    var selectedFrequency by remember { mutableStateOf(ScheduleFrequency.DAILY) }
    var intervalHoursText by remember { mutableStateOf("8") }
    var intervalDaysText by remember { mutableStateOf("2") }
    var intervalWeeksText by remember { mutableStateOf("1") }
    var selectedDaysOfWeek by remember { mutableStateOf(setOf(1, 3, 5)) }

    var showDatePicker by remember { mutableStateOf(false) }
    val minAllowedYearMonth = remember { YearMonth.now().plusMonths(1) }
    var selectedExpiryYearMonth by remember { mutableStateOf(YearMonth.now().plusYears(1)) }
    val selectedDateString = remember(selectedExpiryYearMonth) {
        ExpiryService.formatExpiryMonthYear(selectedExpiryYearMonth)
    }

    // Strict future expiry validation (medicines expire on the 1st of the expiry month)
    val isExpiryDateInvalid = remember(selectedExpiryYearMonth) {
        !ExpiryService.isValidNewMedicineExpiryYearMonth(LocalDate.now(), selectedExpiryYearMonth)
    }

    val computedExpirationStatus = remember(selectedExpiryYearMonth, warningDays) {
        ExpiryService.evaluateExpirationStatusYearMonth(LocalDate.now(), selectedExpiryYearMonth, warningDays)
    }

    LaunchedEffect(defaultForm) {
        if (form.isEmpty()) {
            form = defaultForm
        }
    }

    // Apply MedicineDraft whenever activeDraft updates
    LaunchedEffect(activeDraft) {
        val draft = activeDraft ?: return@LaunchedEffect
        isOcrPrefilled = true
        draft.tradeName?.let { if (it.isNotBlank()) tradeName = it }
        draft.scientificName?.let { if (it.isNotBlank()) scientificName = it }
        draft.strength?.let { if (it.isNotBlank()) strength = it }
        draft.form?.let { medForm ->
            form = when (medForm) {
                MedForm.TABLET -> formTablets
                MedForm.CAPSULE -> formCapsules
                MedForm.SYRUP -> formSyrup
                MedForm.CREAM, MedForm.OINTMENT -> formCream
                MedForm.SPRAY -> formSpray
                MedForm.DROPS -> formDrops
                MedForm.INJECTION -> formInjections
            }
        }
        draft.packQuantity?.let { packStr ->
            val digits = Regex("""\d+""").find(packStr)?.value
            if (!digits.isNullOrBlank()) {
                quantity = digits
            }
        }
        draft.manufacturer?.let { if (it.isNotBlank()) manufacturer = it }
        draft.batchNumber?.let { if (it.isNotBlank()) batchNumber = it }
        if (draft.needsRefrigeration == true) {
            needsRefrigeration = true
            if (storageLocation.isBlank()) {
                storageLocation = refrigeratorLocLabel
            }
        }
        if (!draft.expiryDate.isNullOrBlank()) {
            ExpiryService.parseExpiryMonthYear(draft.expiryDate)?.let { parsedYm ->
                selectedExpiryYearMonth = parsedYm
            }
            ocrExpiryConfirmed = draft.expiryExplicitlyConfirmed
        } else {
            ocrExpiryConfirmed = true
        }
        // Safety enforcement: never populate barcode, indications, warnings, or usageMode from BoxScan draft
    }

    if (showInlineBoxScanner) {
        BoxScanScreen(
            onDraftConfirmed = { confirmedDraft ->
                activeDraft = confirmedDraft
                showInlineBoxScanner = false
            },
            onCancel = {
                showInlineBoxScanner = false
            }
        )
        return
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = Color.Transparent
    )

    val effectiveDosageValue = if (selectedDosageOption == "Other") {
        customDosageAmount.trim()
    } else {
        selectedDosageOption
    }
    val isDosageValid = effectiveDosageValue.toDoubleOrNull()?.let { it > 0.0 } == true

    val effectiveRouteValue = if (selectedRouteOption == "Other") {
        customRouteText.trim()
    } else {
        selectedRouteOption
    }
    val isRouteValid = effectiveRouteValue.isNotBlank()

    val parsedQuantity = quantity.toDoubleOrNull()
    val isQuantityValid = parsedQuantity != null && parsedQuantity >= 0.0

    val isFrequencyValid = when (selectedFrequency) {
        ScheduleFrequency.EVERY_X_HOURS -> intervalHoursText.trim().toIntOrNull()?.let { it in 1..24 } == true
        ScheduleFrequency.INTERVAL_DAYS, ScheduleFrequency.CUSTOM_REPEAT -> (intervalDaysText.trim().toIntOrNull() ?: 0) >= 2
        ScheduleFrequency.WEEKLY -> intervalWeeksText.trim().toIntOrNull()?.let { it in 1..52 } == true
        ScheduleFrequency.SELECTED_DAYS -> selectedDaysOfWeek.isNotEmpty()
        ScheduleFrequency.DAILY, ScheduleFrequency.AS_NEEDED -> true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.add_medicine_title),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showInlineBoxScanner = true },
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .testTag("add_screen_scan_box_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DocumentScanner,
                            contentDescription = stringResource(R.string.scan_medicine_box_title),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Prominent Scan medicine box banner card
            Card(
                onClick = { showInlineBoxScanner = true },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_medicine_box_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.DocumentScanner,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.scan_medicine_box_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.box_scan_banner_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            // OCR Review Banner when prefilled from Box Scan
            if (isOcrPrefilled) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFEF3C7)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFFB45309)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.box_scan_prefilled_review_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF92400E),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Step 1: Trade Name & Expiry Date (checked first to gate remaining steps when invalid)
            OutlinedTextField(
                shape = RoundedCornerShape(12.dp),
                colors = textFieldColors,
                value = tradeName,
                onValueChange = { tradeName = it },
                label = { Text(stringResource(R.string.trade_name)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_trade_name_input")
            )

            val expiryFieldInteractionSource = remember { MutableInteractionSource() }
            LaunchedEffect(expiryFieldInteractionSource) {
                expiryFieldInteractionSource.interactions.collect { interaction ->
                    if (interaction is PressInteraction.Release) {
                        showDatePicker = true
                    }
                }
            }
            OutlinedTextField(
                shape = RoundedCornerShape(12.dp),
                colors = textFieldColors,
                value = selectedDateString,
                onValueChange = {},
                readOnly = true,
                interactionSource = expiryFieldInteractionSource,
                isError = isExpiryDateInvalid,
                label = { Text("${stringResource(R.string.expiry_date)} (${stringResource(R.string.expiry_month_year_format_hint)})") },
                supportingText = { Text(stringResource(R.string.expiry_rule_first_of_month_hint)) },
                trailingIcon = {
                    IconButton(onClick = { showDatePicker = true }) {
                        Icon(Icons.Default.DateRange, contentDescription = stringResource(R.string.pick_expiry_month_year_cd))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_expiry_date_input")
            )

            if (showDatePicker) {
                MonthYearPickerDialog(
                    initialYearMonth = selectedExpiryYearMonth,
                    minAllowedYearMonth = minAllowedYearMonth,
                    onDismiss = { showDatePicker = false },
                    onConfirm = { pickedYm ->
                        selectedExpiryYearMonth = pickedYm
                        showDatePicker = false
                        ocrExpiryConfirmed = true
                        submissionErrorMessage = null
                    }
                )
            }

            // Section 2: If the entered/selected expiry date is invalid (today or earlier),
            // display the prominent red warning and hide all remaining Add Medicine form steps!
            if (isExpiryDateInvalid) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFEE2E2)
                    ),
                    border = BorderStroke(1.5.dp, Color(0xFFDC2626)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_medicine_expired_warning")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = Color(0xFFB91C1C),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.invalid_expiry_entry_error),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF991B1B)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.expired_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB91C1C)
                            )
                        }
                    }
                }
            } else {
                // Valid future expiry date selected: if within warning period (e.g., 7 days), show Expiring Soon notice
                if (computedExpirationStatus == MedicineExpirationStatus.EXPIRING_SOON) {
                    val daysLeft = ExpiryService.daysUntil(LocalDate.now(), selectedExpiryYearMonth.atDay(1))
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                        border = BorderStroke(1.dp, Color(0xFFD97706)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_medicine_expiring_soon_notice")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = Color(0xFFB45309)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.expiring_soon_entry_warning, daysLeft, warningDays),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF92400E)
                            )
                        }
                    }
                }

                // Remaining Add Medicine form steps (visible only when expiry date is strictly in the future)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_medicine_remaining_steps"),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        value = scientificName,
                        onValueChange = { scientificName = it },
                        label = { Text(stringResource(R.string.scientific_name)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_scientific_name_input")
                    )
                    OutlinedTextField(
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        value = strength,
                        onValueChange = { strength = it },
                        label = { Text(stringResource(R.string.strength)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_strength_input")
                    )

                    ExposedDropdownMenuBox(
                        expanded = formExpanded,
                        onExpandedChange = { formExpanded = it }
                    ) {
                        OutlinedTextField(
                            shape = RoundedCornerShape(12.dp),
                            colors = textFieldColors,
                            value = form,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.dosage_form)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = formExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .testTag("add_form_dropdown")
                        )
                        ExposedDropdownMenu(
                            expanded = formExpanded,
                            onDismissRequest = { formExpanded = false }
                        ) {
                            forms.forEach { selectionOption ->
                                DropdownMenuItem(
                                    text = { Text(selectionOption) },
                                    onClick = {
                                        form = selectionOption
                                        formExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Section 6.1: Prescribed Dosage & Administration Route Dropdowns
                    Text(
                        text = stringResource(R.string.prescribed_dosage_section_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val isCompactRow = maxWidth < 340.dp
                        val dosageBox: @Composable (Modifier) -> Unit = { boxMod ->
                            ExposedDropdownMenuBox(
                                expanded = dosageDropdownExpanded,
                                onExpandedChange = { dosageDropdownExpanded = it },
                                modifier = boxMod
                            ) {
                                val selectedDosageDisplay = if (selectedDosageOption == "Other") {
                                    stringResource(R.string.route_other)
                                } else {
                                    selectedDosageOption
                                }
                                OutlinedTextField(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = textFieldColors,
                                    value = selectedDosageDisplay,
                                    onValueChange = {},
                                    readOnly = true,
                                    singleLine = true,
                                    label = {
                                        Text(
                                            text = stringResource(R.string.prescribed_dosage_label, defaultUnit),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dosageDropdownExpanded) },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth()
                                        .testTag("add_prescribed_dosage_dropdown")
                                )
                                ExposedDropdownMenu(
                                    expanded = dosageDropdownExpanded,
                                    onDismissRequest = { dosageDropdownExpanded = false }
                                ) {
                                    dosageAmountOptions.forEach { option ->
                                        val optionLabel = if (option == "Other") stringResource(R.string.route_other) else option
                                        DropdownMenuItem(
                                            text = { Text(optionLabel) },
                                            onClick = {
                                                selectedDosageOption = option
                                                dosageDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        val routeBox: @Composable (Modifier) -> Unit = { boxMod ->
                            ExposedDropdownMenuBox(
                                expanded = routeDropdownExpanded,
                                onExpandedChange = { routeDropdownExpanded = it },
                                modifier = boxMod
                            ) {
                                val selectedRouteDisplay = administrationRouteOptions.find { it.first == selectedRouteOption }?.second
                                    ?: selectedRouteOption
                                OutlinedTextField(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = textFieldColors,
                                    value = selectedRouteDisplay,
                                    onValueChange = {},
                                    readOnly = true,
                                    singleLine = true,
                                    label = {
                                        Text(
                                            text = stringResource(R.string.administration_route_label),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = routeDropdownExpanded) },
                                    modifier = Modifier
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .fillMaxWidth()
                                        .testTag("add_administration_route_dropdown")
                                )
                                ExposedDropdownMenu(
                                    expanded = routeDropdownExpanded,
                                    onDismissRequest = { routeDropdownExpanded = false }
                                ) {
                                    administrationRouteOptions.forEach { (routeKey, routeLabel) ->
                                        DropdownMenuItem(
                                            text = { Text(routeLabel) },
                                            onClick = {
                                                selectedRouteOption = routeKey
                                                routeDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (isCompactRow) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                dosageBox(Modifier.fillMaxWidth())
                                routeBox(Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                dosageBox(Modifier.weight(1f))
                                routeBox(Modifier.weight(1f))
                            }
                        }
                    }

                    if (selectedDosageOption == "Other") {
                        OutlinedTextField(
                            shape = RoundedCornerShape(12.dp),
                            colors = textFieldColors,
                            value = customDosageAmount,
                            onValueChange = { customDosageAmount = it },
                            label = { Text(stringResource(R.string.custom_prescribed_dosage_label, defaultUnit)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = !isDosageValid,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_custom_dosage_input")
                        )
                    }

                    if (selectedRouteOption == "Other") {
                        OutlinedTextField(
                            shape = RoundedCornerShape(12.dp),
                            colors = textFieldColors,
                            value = customRouteText,
                            onValueChange = { customRouteText = it },
                            label = { Text(stringResource(R.string.custom_administration_route_label)) },
                            isError = !isRouteValid,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("add_custom_route_input")
                        )
                    }

                    // Dosage Frequency Selector
                    DosageFrequencySelector(
                        selectedFrequency = selectedFrequency,
                        onFrequencySelected = { selectedFrequency = it },
                        intervalHoursText = intervalHoursText,
                        onIntervalHoursChange = { intervalHoursText = it },
                        intervalDaysText = intervalDaysText,
                        onIntervalDaysChange = { intervalDaysText = it },
                        intervalWeeksText = intervalWeeksText,
                        onIntervalWeeksChange = { intervalWeeksText = it },
                        selectedDaysOfWeek = selectedDaysOfWeek,
                        onToggleDayOfWeek = { day ->
                            selectedDaysOfWeek = if (selectedDaysOfWeek.contains(day)) {
                                selectedDaysOfWeek - day
                            } else {
                                selectedDaysOfWeek + day
                            }
                        },
                        testTagPrefix = "add_med_freq"
                    )

                    // Section 4.1: Medication Refill Classification Checkboxes
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_refill_classification_section")
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = stringResource(R.string.med_classification_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        refillClassification = MedicationRefillClassification.ONGOING_REFILL
                                    }
                                    .padding(vertical = 4.dp)
                                    .testTag("checkbox_ongoing_refill"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = refillClassification == MedicationRefillClassification.ONGOING_REFILL,
                                    onCheckedChange = {
                                        refillClassification = MedicationRefillClassification.ONGOING_REFILL
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.classification_ongoing_refill),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        refillClassification = MedicationRefillClassification.ONE_TIME
                                    }
                                    .padding(vertical = 4.dp)
                                    .testTag("checkbox_one_time"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = refillClassification == MedicationRefillClassification.ONE_TIME,
                                    onCheckedChange = {
                                        refillClassification = MedicationRefillClassification.ONE_TIME
                                    }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.classification_one_time),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        value = quantity,
                        onValueChange = { quantity = it },
                        label = { Text(stringResource(R.string.remaining_quantity)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = !isQuantityValid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_quantity_input")
                    )
                    OutlinedTextField(
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        value = manufacturer,
                        onValueChange = { manufacturer = it },
                        label = { Text(stringResource(R.string.manufacturer)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_manufacturer_input")
                    )
                    OutlinedTextField(
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        value = batchNumber,
                        onValueChange = { batchNumber = it },
                        label = { Text(stringResource(R.string.batch_number_label)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_batch_number_input")
                    )

                    OutlinedTextField(
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors,
                        value = storageLocation,
                        onValueChange = { storageLocation = it },
                        label = { Text(stringResource(R.string.storage_location)) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // If prefilled from OCR and not yet confirmed, require explicit expiry confirmation
                    if (isOcrPrefilled && !ocrExpiryConfirmed) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFFEF3C7))
                                .clickable { ocrExpiryConfirmed = true }
                                .padding(10.dp)
                                .testTag("add_confirm_ocr_expiry_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = ocrExpiryConfirmed,
                                onCheckedChange = { ocrExpiryConfirmed = it }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.box_scan_confirm_expiry_named, selectedDateString),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF92400E)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = needsRefrigeration,
                            onCheckedChange = { needsRefrigeration = it }
                        )
                        Text(
                            stringResource(R.string.needs_refrigeration),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (allCategories.isNotEmpty()) {
                        Text(
                            stringResource(R.string.categories),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            allCategories.forEach { category ->
                                val isSelected = selectedCategories.contains(category.id)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedCategories = if (isSelected) {
                                            selectedCategories - category.id
                                        } else {
                                            selectedCategories + category.id
                                        }
                                    },
                                    label = { Text(category.getLocalizedName()) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }

                    submissionErrorMessage?.let { errMsg ->
                        Text(
                            text = errMsg,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        shape = RoundedCornerShape(12.dp),
                        enabled = tradeName.isNotBlank() &&
                            !isExpiryDateInvalid &&
                            isDosageValid &&
                            isRouteValid &&
                            isQuantityValid &&
                            isFrequencyValid &&
                            (!isOcrPrefilled || ocrExpiryConfirmed),
                        onClick = {
                            if (!ExpiryService.isValidNewMedicineExpiryYearMonth(LocalDate.now(), selectedExpiryYearMonth)) {
                                submissionErrorMessage = context.getString(R.string.invalid_expiry_entry_error)
                                return@Button
                            }
                            if (tradeName.isNotBlank() && (!isOcrPrefilled || ocrExpiryConfirmed)) {
                                val storedExpiryMillis = ExpiryService.yearMonthToStoredExpiryMillis(selectedExpiryYearMonth)
                                val derivedUnit = when (form) {
                                    formTablets -> "tablet"
                                    formCapsules -> "capsule"
                                    formSyrup -> "mL"
                                    formDrops -> "drop"
                                    formSpray -> "puff"
                                    formCream -> "application"
                                    formInjections -> "injection"
                                    else -> defaultUnit
                                }
                                val freqIntervalVal = when (selectedFrequency) {
                                    ScheduleFrequency.EVERY_X_HOURS -> intervalHoursText.trim().toIntOrNull()
                                    ScheduleFrequency.INTERVAL_DAYS, ScheduleFrequency.CUSTOM_REPEAT -> intervalDaysText.trim().toIntOrNull()
                                    ScheduleFrequency.WEEKLY -> intervalWeeksText.trim().toIntOrNull()
                                    else -> null
                                }
                                val freqDaysMask = if (selectedFrequency == ScheduleFrequency.SELECTED_DAYS) {
                                    encodeDaysMask(selectedDaysOfWeek)
                                } else null
                                val freqSummary = formatDosageFrequencySummary(
                                    context = context,
                                    frequency = selectedFrequency,
                                    intervalHours = freqIntervalVal,
                                    intervalDays = freqIntervalVal,
                                    intervalWeeks = freqIntervalVal,
                                    daysMask = freqDaysMask
                                )
                                viewModel.insertMedicine(
                                    tradeName = tradeName,
                                    scientificName = scientificName.takeIf { it.isNotBlank() },
                                    barcode = null,
                                    form = form,
                                    strength = strength.takeIf { it.isNotBlank() },
                                    manufacturer = manufacturer.takeIf { it.isNotBlank() },
                                    imagePath = null,
                                    indications = indications.takeIf { it.isNotBlank() },
                                    warnings = null,
                                    quantity = parsedQuantity ?: 1.0,
                                    unit = derivedUnit,
                                    purchaseDate = System.currentTimeMillis(),
                                    expiryDate = storedExpiryMillis,
                                    batchNumber = batchNumber.takeIf { it.isNotBlank() },
                                    storageLocation = storageLocation.takeIf { it.isNotBlank() },
                                    needsRefrigeration = needsRefrigeration,
                                    usageMode = "$effectiveDosageValue $derivedUnit ($effectiveRouteValue) • $freqSummary",
                                    userNotes = userNotes.takeIf { it.isNotBlank() },
                                    categoryIds = selectedCategories,
                                    refillClassification = refillClassification.key,
                                    prescribedDosage = "$effectiveDosageValue $derivedUnit",
                                    administrationRoute = effectiveRouteValue,
                                    dosageFrequencyType = selectedFrequency.key,
                                    dosageIntervalValue = freqIntervalVal,
                                    dosageDaysMask = freqDaysMask,
                                    onValidationError = { err -> submissionErrorMessage = err },
                                    onSuccess = { onSave() }
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("save_medicine_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text(
                            text = stringResource(R.string.save_medicine_button),
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        }
    }
}
