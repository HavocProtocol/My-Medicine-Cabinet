package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.InventoryItem
import com.example.data.MedicationRefillClassification
import com.example.safety.ExpiryService
import com.example.safety.MedicineExpirationStatus
import com.example.schedule.ScheduleFrequency
import com.example.ui.components.DosageFrequencySelector
import com.example.ui.components.MonthYearPickerDialog
import com.example.ui.components.encodeDaysMask
import com.example.ui.components.formatDosageFrequencySummary
import com.example.ui.components.formatMedicineFrequencySummary
import com.example.ui.components.parseDaysMask
import com.example.ui.utils.getLocalizedName
import com.example.ui.viewmodels.AppViewModel
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicineDetailScreen(
    medicineId: Int,
    onBack: () -> Unit,
    onNavigateToMedInfo: (String, String) -> Unit,
    onScheduleMedicine: (Int) -> Unit = {},
    viewModel: AppViewModel = viewModel()
) {
    val context = LocalContext.current
    val allMedicines by viewModel.allMedicines.collectAsState()
    val availableItems by viewModel.availableItems.collectAsState()
    val expiredItems by viewModel.expiredItems.collectAsState()
    val allCategories by viewModel.allCategories.collectAsState()
    val medCategoryIds by viewModel.getCategoriesForMedicine(medicineId).collectAsState(initial = emptyList())
    val medInventoryList by viewModel.getInventoryForMedicine(medicineId).collectAsState(initial = emptyList())
    val allInventory by viewModel.allInventoryItems.collectAsState()
    val currentTime by viewModel.currentTimeMillis.collectAsState()
    val warningDays by viewModel.expiryWarningDays.collectAsState()

    val medicine = allMedicines.find { it.id == medicineId }
    val inventory = medInventoryList.firstOrNull()
        ?: allInventory.find { it.medicineId == medicineId }
        ?: (availableItems + expiredItems).find { it.medicineId == medicineId }

    val expStatus = inventory?.let {
        ExpiryService.evaluateExpirationStatusMillis(currentTime, it.expiryDate, warningDays)
    } ?: MedicineExpirationStatus.ACTIVE
    val isExpired = expStatus == MedicineExpirationStatus.EXPIRED
    val isExpiringSoon = expStatus == MedicineExpirationStatus.EXPIRING_SOON

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showLogUsageDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }

    fun shareMedicine() {
        if (medicine == null) return
        val shareText = buildString {
            appendLine("${medicine.tradeName} ${medicine.scientificName?.let { "($it)" } ?: ""}")
            if (!medicine.strength.isNullOrBlank()) {
                appendLine("${context.getString(R.string.strength)}: ${medicine.strength}")
            }
            appendLine("${context.getString(R.string.form_label)}: ${getLocalizedForm(medicine.form, context)}")
            formatMedicineFrequencySummary(context, medicine)?.let { freqSummary ->
                appendLine(context.getString(R.string.dosage_frequency_label_value, freqSummary))
            }
            val currentUnit = getLocalizedUnit(inventory?.unit, context)
            val qtyText = if (inventory != null) "${inventory.quantity} $currentUnit" else context.getString(R.string.not_recorded)
            appendLine("${context.getString(R.string.remaining_quantity)}: $qtyText")
            if (inventory != null) {
                appendLine("${context.getString(R.string.expiry_date)}: ${ExpiryService.formatExpiryMonthYear(inventory.expiryDate)}")
                if (!inventory.storageLocation.isNullOrBlank()) {
                    appendLine("${context.getString(R.string.storage_location)}: ${getLocalizedStorageLocation(inventory.storageLocation, context)}")
                }
                appendLine("${context.getString(R.string.needs_refrigeration)}: ${if (inventory.needsRefrigeration) context.getString(R.string.yes) else context.getString(R.string.no)}")
            }
            if (!medicine.indications.isNullOrBlank()) {
                appendLine("${context.getString(R.string.indications)}: ${medicine.indications}")
            }
        }
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, shareText)
            putExtra(Intent.EXTRA_SUBJECT, medicine.tradeName)
            type = "text/plain"
        }
        val chooserIntent = Intent.createChooser(sendIntent, context.getString(R.string.share)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooserIntent)
        } catch (_: Exception) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = ClipData.newPlainText(context.getString(R.string.medicine_detail_title), shareText)
            clipboard?.setPrimaryClip(clip)
            Toast.makeText(
                context,
                "${medicine.tradeName}: ${context.getString(R.string.copied_to_clipboard)}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Text(
                        text = medicine?.tradeName ?: stringResource(R.string.medicine_detail_title),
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
                    if (medicine != null) {
                        IconButton(onClick = { showEditDialog = true }) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = stringResource(R.string.edit)
                            )
                        }
                        IconButton(onClick = { shareMedicine() }) {
                            Icon(
                                Icons.Default.Share,
                                contentDescription = stringResource(R.string.share)
                            )
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (medicine == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.medicine_not_found),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        } else {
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
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header Info Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = medicine.tradeName,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                        medicine.scientificName?.let {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Form Badge
                            SuggestionChip(
                                onClick = {},
                                label = {
                                    Text(
                                        text = getLocalizedForm(medicine.form, context),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                                )
                            )

                            // Strength
                            medicine.strength?.let { strength ->
                                SuggestionChip(
                                    onClick = {},
                                    label = {
                                        Text(
                                            text = strength,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                                    )
                                )
                            }

                            // Saved Dosage Frequency badge
                            formatMedicineFrequencySummary(context, medicine)?.let { freqLabel ->
                                SuggestionChip(
                                    onClick = {},
                                    label = {
                                        Text(
                                            text = freqLabel,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    colors = SuggestionChipDefaults.suggestionChipColors(
                                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
                                    )
                                )
                            }
                        }

                        // Categories Chips
                        val assignedCats = remember(allCategories, medCategoryIds) {
                            allCategories.filter { it.id in medCategoryIds }
                        }
                        if (assignedCats.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                assignedCats.forEach { cat ->
                                    AssistChip(
                                        onClick = {},
                                        label = { Text(cat.getLocalizedName(), fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Expired / Expiring Soon Warning Banner
                if (isExpired) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.expired_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                } else if (isExpiringSoon && inventory != null) {
                    val daysRem = ExpiryService.daysUntilMillis(currentTime, inventory.expiryDate).coerceAtLeast(1)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = Color(0xFFB45309)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.expiring_soon_detail_banner, daysRem),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF92400E)
                            )
                        }
                    }
                }

                // Inventory Details
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.medicine_detail_title),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        val classificationLabel = getLocalizedClassificationLabel(
                            MedicationRefillClassification.fromKey(medicine.refillClassification),
                            context
                        )
                        Text(
                            text = stringResource(R.string.classification_label_prefix, classificationLabel),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (!medicine.prescribedDosage.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.dosage_label_value, medicine.prescribedDosage),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        if (!medicine.administrationRoute.isNullOrBlank()) {
                            Text(
                                text = stringResource(
                                    R.string.route_label_value,
                                    getLocalizedRoute(medicine.administrationRoute, context)
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        formatMedicineFrequencySummary(context, medicine)?.let { freqLabel ->
                            Text(
                                text = stringResource(R.string.dosage_frequency_label_value, freqLabel),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        if (inventory != null) {
                            val unitStr = getLocalizedUnit(inventory.unit, context)
                            Text(
                                text = "${stringResource(R.string.remaining_quantity)}: ${inventory.quantity} $unitStr",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            val localizedExpStatus = when (expStatus) {
                                MedicineExpirationStatus.ACTIVE -> stringResource(R.string.valid_badge)
                                MedicineExpirationStatus.EXPIRING_SOON -> stringResource(R.string.expiring_soon)
                                MedicineExpirationStatus.EXPIRED -> stringResource(R.string.expired_badge)
                            }
                            Text(
                                text = "${stringResource(R.string.expiry_date)}: ${ExpiryService.formatExpiryMonthYear(inventory.expiryDate)} ($localizedExpStatus)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            inventory.storageLocation?.let { loc ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${stringResource(R.string.storage_location)}: ${getLocalizedStorageLocation(loc, context)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${stringResource(R.string.needs_refrigeration)}: ${if (inventory.needsRefrigeration) stringResource(R.string.yes) else stringResource(R.string.no)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "${stringResource(R.string.remaining_quantity)}: ${stringResource(R.string.not_recorded)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.edit_medicine_title),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { showEditDialog = true }
                            )
                        }
                    }
                }

                // Indications & Warnings
                medicine.indications?.let { ind ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.indications),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = ind,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Primary Actions Row (Log Used Quantity & Medicine Info)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        shape = RoundedCornerShape(14.dp),
                        onClick = { showLogUsageDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.log_used_quantity),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    Button(
                        shape = RoundedCornerShape(14.dp),
                        onClick = {
                            onNavigateToMedInfo(medicine.tradeName, medicine.scientificName ?: "")
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.med_info_title),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Schedule Medication Reminder Button
                OutlinedButton(
                    shape = RoundedCornerShape(14.dp),
                    onClick = { onScheduleMedicine(medicine.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Default.AlarmAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.sched_title),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                // Secondary Action Buttons (Edit, Share, Delete)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        shape = RoundedCornerShape(12.dp),
                        onClick = { showEditDialog = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.edit),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        shape = RoundedCornerShape(12.dp),
                        onClick = { shareMedicine() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.share),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        shape = RoundedCornerShape(12.dp),
                        onClick = { showDeleteDialog = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.delete),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            }
        }
    }

    // 1. Delete Confirmation Dialog
    if (showDeleteDialog && medicine != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(stringResource(R.string.delete_confirm_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.delete_confirm_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteMedicine(medicineId) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.medicine_deleted_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                            onBack()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.onError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // 2. Log Used Quantity Dialog
    if (showLogUsageDialog && medicine != null) {
        var usedInput by remember { mutableStateOf("1") }
        var inputError by remember { mutableStateOf<String?>(null) }
        val remainingQty = inventory?.quantity ?: 1.0
        val remainingUnit = getLocalizedUnit(inventory?.unit, context)

        AlertDialog(
            onDismissRequest = { showLogUsageDialog = false },
            icon = {
                Icon(
                    Icons.Default.Medication,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.log_used_quantity), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${stringResource(R.string.remaining_quantity)}: $remainingQty $remainingUnit",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.log_usage_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1.0, 2.0, 0.5).forEach { chipVal ->
                            val chipLabel = if (chipVal % 1.0 == 0.0) chipVal.toInt().toString() else chipVal.toString()
                            FilterChip(
                                selected = usedInput == chipLabel,
                                onClick = {
                                    usedInput = chipLabel
                                    inputError = null
                                },
                                label = { Text("-$chipLabel") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = usedInput,
                        onValueChange = {
                            usedInput = it
                            inputError = null
                        },
                        label = { Text(stringResource(R.string.quantity_used_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = inputError != null,
                        supportingText = inputError?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    val entered = usedInput.toDoubleOrNull() ?: 0.0
                    val projectedRemaining = (remainingQty - entered).coerceAtLeast(0.0)
                    Text(
                        text = "${stringResource(R.string.remaining_quantity)}: $projectedRemaining $remainingUnit",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amount = usedInput.toDoubleOrNull()
                        if (amount == null || amount <= 0.0) {
                            inputError = context.getString(R.string.amount_must_be_positive)
                        } else {
                            viewModel.logUsedQuantity(
                                medicineId = medicine.id,
                                inventoryItemId = inventory?.id,
                                currentQuantity = remainingQty,
                                amountUsed = amount
                            ) {
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.usage_logged_toast),
                                    Toast.LENGTH_SHORT
                                ).show()
                                showLogUsageDialog = false
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogUsageDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // 3. Edit Medicine Dialog
    if (showEditDialog && medicine != null) {
        var editTradeName by remember { mutableStateOf(medicine.tradeName) }
        var editScientificName by remember { mutableStateOf(medicine.scientificName ?: "") }
        var editStrength by remember { mutableStateOf(medicine.strength ?: "") }
        var editForm by remember { mutableStateOf(medicine.form) }
        var editQuantity by remember { mutableStateOf(inventory?.quantity?.toString() ?: "1") }
        var editStorageLocation by remember { mutableStateOf(inventory?.storageLocation ?: "") }
        var editNeedsRefrig by remember { mutableStateOf(inventory?.needsRefrigeration ?: false) }
        var editIndications by remember { mutableStateOf(medicine.indications ?: "") }
        var editRefillClassification by remember {
            mutableStateOf(MedicationRefillClassification.fromKey(medicine.refillClassification))
        }
        var editExpiryYearMonth by remember {
            mutableStateOf(
                inventory?.expiryDate?.takeIf { it > 0L }?.let {
                    ExpiryService.millisToExpiryYearMonth(it)
                } ?: YearMonth.now().plusYears(1)
            )
        }
        val initialEditFreq = remember(medicine) {
            ScheduleFrequency.fromKey(medicine.dosageFrequencyType)
        }
        var editFrequency by remember { mutableStateOf(initialEditFreq) }
        var editIntervalHoursText by remember {
            mutableStateOf(
                if (initialEditFreq == ScheduleFrequency.EVERY_X_HOURS) {
                    (medicine.dosageIntervalValue ?: 8).toString()
                } else "8"
            )
        }
        var editIntervalDaysText by remember {
            mutableStateOf(
                if (initialEditFreq == ScheduleFrequency.INTERVAL_DAYS || initialEditFreq == ScheduleFrequency.CUSTOM_REPEAT) {
                    (medicine.dosageIntervalValue ?: 2).toString()
                } else "2"
            )
        }
        var editIntervalWeeksText by remember {
            mutableStateOf(
                if (initialEditFreq == ScheduleFrequency.WEEKLY) {
                    (medicine.dosageIntervalValue ?: 1).toString()
                } else "1"
            )
        }
        var editSelectedDays by remember {
            mutableStateOf(parseDaysMask(medicine.dosageDaysMask).toSet().ifEmpty { setOf(1, 3, 5) })
        }

        var formMenuExpanded by remember { mutableStateOf(false) }
        val formOptions = remember {
            listOf(
                context.getString(R.string.form_tablets),
                context.getString(R.string.form_capsules),
                context.getString(R.string.form_syrup),
                context.getString(R.string.form_cream),
                context.getString(R.string.form_spray),
                context.getString(R.string.form_drops),
                context.getString(R.string.form_injections),
                context.getString(R.string.form_other)
            )
        }

        var showDatePicker by remember { mutableStateOf(false) }

        if (showDatePicker) {
            MonthYearPickerDialog(
                initialYearMonth = editExpiryYearMonth,
                minAllowedYearMonth = null,
                onDismiss = { showDatePicker = false },
                onConfirm = { pickedYm ->
                    editExpiryYearMonth = pickedYm
                    showDatePicker = false
                }
            )
        }

        Dialog(
            onDismissRequest = { showEditDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.88f)
                    .imePadding(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Text(
                        text = stringResource(R.string.edit_medicine_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = editTradeName,
                            onValueChange = { editTradeName = it },
                            label = { Text(stringResource(R.string.trade_name)) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        OutlinedTextField(
                            value = editScientificName,
                            onValueChange = { editScientificName = it },
                            label = { Text(stringResource(R.string.scientific_name)) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        OutlinedTextField(
                            value = editStrength,
                            onValueChange = { editStrength = it },
                            label = { Text(stringResource(R.string.strength)) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        // Form Selector
                        val formInteractionSource = remember { MutableInteractionSource() }
                        LaunchedEffect(formInteractionSource) {
                            formInteractionSource.interactions.collect { interaction ->
                                if (interaction is PressInteraction.Release) {
                                    formMenuExpanded = true
                                }
                            }
                        }
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = getLocalizedForm(editForm, context),
                                onValueChange = {},
                                readOnly = true,
                                interactionSource = formInteractionSource,
                                label = { Text(stringResource(R.string.form_label)) },
                                modifier = Modifier.fillMaxWidth(),
                                trailingIcon = {
                                    IconButton(onClick = { formMenuExpanded = true }) {
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp)
                            )
                            DropdownMenu(
                                expanded = formMenuExpanded,
                                onDismissRequest = { formMenuExpanded = false }
                            ) {
                                formOptions.forEach { formOpt ->
                                    DropdownMenuItem(
                                        text = { Text(formOpt) },
                                        onClick = {
                                            editForm = formOpt
                                            formMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        // Medication Refill Classification Checkboxes (Section 4.1)
                        Text(
                            text = stringResource(R.string.med_classification_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editRefillClassification = MedicationRefillClassification.ONGOING_REFILL },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = editRefillClassification == MedicationRefillClassification.ONGOING_REFILL,
                                onCheckedChange = { editRefillClassification = MedicationRefillClassification.ONGOING_REFILL }
                            )
                            Text(stringResource(R.string.classification_ongoing_refill), fontSize = 13.sp)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { editRefillClassification = MedicationRefillClassification.ONE_TIME },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = editRefillClassification == MedicationRefillClassification.ONE_TIME,
                                onCheckedChange = { editRefillClassification = MedicationRefillClassification.ONE_TIME }
                            )
                            Text(stringResource(R.string.classification_one_time), fontSize = 13.sp)
                        }

                        // Quantity
                        OutlinedTextField(
                            value = editQuantity,
                            onValueChange = { editQuantity = it },
                            label = { Text(stringResource(R.string.remaining_quantity)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        // Expiry Date Clickable Field (MM/YYYY)
                        val expiryInteractionSource = remember { MutableInteractionSource() }
                        LaunchedEffect(expiryInteractionSource) {
                            expiryInteractionSource.interactions.collect { interaction ->
                                if (interaction is PressInteraction.Release) {
                                    showDatePicker = true
                                }
                            }
                        }
                        OutlinedTextField(
                            value = ExpiryService.formatExpiryMonthYear(editExpiryYearMonth),
                            onValueChange = {},
                            readOnly = true,
                            interactionSource = expiryInteractionSource,
                            label = { Text("${stringResource(R.string.expiry_date)} (${stringResource(R.string.expiry_month_year_format_hint)})") },
                            supportingText = { Text(stringResource(R.string.expiry_rule_first_of_month_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                IconButton(onClick = { showDatePicker = true }) {
                                    Icon(
                                        Icons.Default.CalendarToday,
                                        contentDescription = stringResource(R.string.pick_expiry_month_year_cd)
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        )

                        // Dosage Frequency Selector
                        DosageFrequencySelector(
                            selectedFrequency = editFrequency,
                            onFrequencySelected = { editFrequency = it },
                            intervalHoursText = editIntervalHoursText,
                            onIntervalHoursChange = { editIntervalHoursText = it },
                            intervalDaysText = editIntervalDaysText,
                            onIntervalDaysChange = { editIntervalDaysText = it },
                            intervalWeeksText = editIntervalWeeksText,
                            onIntervalWeeksChange = { editIntervalWeeksText = it },
                            selectedDaysOfWeek = editSelectedDays,
                            onToggleDayOfWeek = { day ->
                                editSelectedDays = if (editSelectedDays.contains(day)) {
                                    editSelectedDays - day
                                } else {
                                    editSelectedDays + day
                                }
                            },
                            testTagPrefix = "edit_med_freq"
                        )

                        // Storage Location
                        OutlinedTextField(
                            value = editStorageLocation,
                            onValueChange = { editStorageLocation = it },
                            label = { Text(stringResource(R.string.storage_location)) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        // Refrigeration Toggle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.needs_refrigeration),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = editNeedsRefrig,
                                onCheckedChange = { editNeedsRefrig = it }
                            )
                        }

                        // Indications
                        OutlinedTextField(
                            value = editIndications,
                            onValueChange = { editIndications = it },
                            label = { Text(stringResource(R.string.indications)) },
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3,
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { showEditDialog = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        val isEditFrequencyValid = when (editFrequency) {
                            ScheduleFrequency.EVERY_X_HOURS -> editIntervalHoursText.trim().toIntOrNull()?.let { it in 1..24 } ?: false
                            ScheduleFrequency.INTERVAL_DAYS, ScheduleFrequency.CUSTOM_REPEAT -> editIntervalDaysText.trim().toIntOrNull()?.let { it >= 2 } ?: false
                            ScheduleFrequency.WEEKLY -> editIntervalWeeksText.trim().toIntOrNull()?.let { it in 1..52 } ?: false
                            ScheduleFrequency.SELECTED_DAYS -> editSelectedDays.isNotEmpty()
                            ScheduleFrequency.DAILY, ScheduleFrequency.AS_NEEDED -> true
                        }
                        val isEditQuantityValid = editQuantity.trim().isEmpty() || (editQuantity.trim().toDoubleOrNull()?.let { it >= 0.0 } ?: false)
                        Button(
                            enabled = editTradeName.isNotBlank() && isEditFrequencyValid && isEditQuantityValid,
                            onClick = {
                                if (editTradeName.isNotBlank()) {
                                    val storedExpiryMillis = ExpiryService.yearMonthToStoredExpiryMillis(editExpiryYearMonth)
                                    val freqIntervalVal = when (editFrequency) {
                                        ScheduleFrequency.EVERY_X_HOURS -> editIntervalHoursText.trim().toIntOrNull()?.coerceIn(1, 24)
                                        ScheduleFrequency.INTERVAL_DAYS, ScheduleFrequency.CUSTOM_REPEAT -> editIntervalDaysText.trim().toIntOrNull()?.coerceAtLeast(2)
                                        ScheduleFrequency.WEEKLY -> editIntervalWeeksText.trim().toIntOrNull()?.coerceIn(1, 52)
                                        else -> null
                                    }
                                    val freqDaysMask = if (editFrequency == ScheduleFrequency.SELECTED_DAYS) {
                                        encodeDaysMask(editSelectedDays)
                                    } else null
                                    val freqSummary = formatDosageFrequencySummary(
                                        context = context,
                                        frequency = editFrequency,
                                        intervalHours = freqIntervalVal,
                                        intervalDays = freqIntervalVal,
                                        intervalWeeks = freqIntervalVal,
                                        daysMask = freqDaysMask
                                    )
                                    val updatedMed = medicine.copy(
                                        tradeName = editTradeName.trim(),
                                        scientificName = editScientificName.trim().takeIf { it.isNotBlank() },
                                        strength = editStrength.trim().takeIf { it.isNotBlank() },
                                        form = editForm,
                                        indications = editIndications.trim().takeIf { it.isNotBlank() },
                                        refillClassification = editRefillClassification.key,
                                        dosageFrequencyType = editFrequency.key,
                                        dosageIntervalValue = freqIntervalVal,
                                        dosageDaysMask = freqDaysMask
                                    )
                                    val parsedQty = (editQuantity.toDoubleOrNull() ?: inventory?.quantity ?: 1.0).coerceAtLeast(0.0)
                                    val updatedInv = inventory?.copy(
                                        quantity = parsedQty,
                                        expiryDate = storedExpiryMillis,
                                        storageLocation = editStorageLocation.trim().takeIf { it.isNotBlank() },
                                        needsRefrigeration = editNeedsRefrig,
                                        usageMode = freqSummary
                                    ) ?: InventoryItem(
                                        medicineId = medicine.id,
                                        familyMemberId = null,
                                        quantity = parsedQty,
                                        unit = context.getString(R.string.unit_package),
                                        purchaseDate = System.currentTimeMillis(),
                                        expiryDate = storedExpiryMillis,
                                        batchNumber = null,
                                        storageLocation = editStorageLocation.trim().takeIf { it.isNotBlank() },
                                        needsRefrigeration = editNeedsRefrig,
                                        usageMode = freqSummary,
                                        userNotes = null
                                    )
                                    viewModel.updateMedicineWithInventory(updatedMed, updatedInv) {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.medicine_updated_toast),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        showEditDialog = false
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.save))
                        }
                    }
                }
            }
        }
    }
}

fun getLocalizedUnit(unit: String?, context: Context): String {
    if (unit.isNullOrBlank()) return context.getString(R.string.unit_package)
    val u = unit.lowercase().trim()
    return when {
        u.contains("عبو") || u.contains("علب") || u.contains("pack") || u.contains("boît") || u.contains("boit") || u.contains("box") -> context.getString(R.string.unit_package)
        u.contains("قرص") || u.contains("أقراص") || u.contains("tablet") || u.contains("comprim") -> context.getString(R.string.form_tablets)
        u.contains("كبسول") || u.contains("capsul") || u.contains("gélul") -> context.getString(R.string.form_capsules)
        u.contains("قطعة") || u.contains("piece") || u.contains("pièce") || u.contains("stk") || u.contains("stück") -> context.getString(R.string.unit_piece)
        u.contains("شريط") || u.contains("strip") || u.contains("plaquette") || u.contains("blister") -> context.getString(R.string.unit_strip)
        u.contains("مل") || u.contains("ml") -> "ml"
        u.contains("مغ") || u.contains("mg") -> "mg"
        else -> unit
    }
}

fun getLocalizedForm(form: String, context: Context): String {
    val f = form.lowercase().trim()
    return when {
        f.contains("tablet") || f.contains("comprim") || f.contains("tablett") || f.contains("قرص") || f.contains("أقراص") || f.contains("حبوب") -> context.getString(R.string.form_tablets)
        f.contains("capsul") || f.contains("gélul") || f.contains("gelul") || f.contains("kapsel") || f.contains("كبسول") -> context.getString(R.string.form_capsules)
        f.contains("syrup") || f.contains("sirop") || f.contains("sirup") || f.contains("saft") || f.contains("شراب") || f.contains("معلق") -> context.getString(R.string.form_syrup)
        f.contains("cream") || f.contains("crème") || f.contains("creme") || f.contains("pommade") || f.contains("salbe") || f.contains("مرهم") || f.contains("كريم") -> context.getString(R.string.form_cream)
        f.contains("spray") || f.contains("بخاخ") || f.contains("inhal") || f.contains("aerosol") -> context.getString(R.string.form_spray)
        f.contains("drop") || f.contains("goutte") || f.contains("tropf") || f.contains("قطر") -> context.getString(R.string.form_drops)
        f.contains("inject") || f.contains("injekt") || f.contains("حقن") || f.contains("seringue") -> context.getString(R.string.form_injections)
        f.contains("other") || f.contains("autre") || f.contains("sonstig") || f.contains("غير") -> context.getString(R.string.form_other)
        else -> form
    }
}

fun getLocalizedStorageLocation(location: String?, context: Context): String {
    if (location.isNullOrBlank()) return ""
    val l = location.lowercase().trim()
    return when {
        l.contains("ثلاج") || l.contains("براد") || l.contains("refrig") || l.contains("fridge") || l.contains("kühlschrank") -> context.getString(R.string.loc_refrigerator)
        l.contains("حمام") || l.contains("bath") || l.contains("salle de bain") || l.contains("badezimmer") -> context.getString(R.string.loc_bathroom)
        l.contains("غرفة") || l.contains("نوم") || l.contains("bedroom") || l.contains("chambre") || l.contains("schlafzimmer") -> context.getString(R.string.loc_bedroom)
        l.contains("مطبخ") || l.contains("kitchen") || l.contains("cuisine") || l.contains("küche") -> context.getString(R.string.loc_kitchen)
        l.contains("درج") || l.contains("drawer") || l.contains("tiroir") || l.contains("schublade") -> context.getString(R.string.loc_drawer)
        l.contains("إسعاف") || l.contains("صيدلية") || l.contains("first aid") || l.contains("secours") -> context.getString(R.string.loc_first_aid)
        else -> location
    }
}

fun getLocalizedRoute(route: String?, context: Context): String {
    if (route.isNullOrBlank()) return ""
    val r = route.lowercase().trim()
    return when {
        r == "oral" || r.contains("فم") || r.contains("orale") -> context.getString(R.string.sched_route_oral)
        r == "topical" || r.contains("موضعي") || r.contains("topique") || r.contains("topisch") -> context.getString(R.string.sched_route_topical)
        r == "inhalation" || r.contains("استنشاق") -> context.getString(R.string.sched_route_inhalation)
        r == "injection" || r.contains("حقن") || r.contains("injektion") -> context.getString(R.string.sched_route_injection)
        r == "drops (eye/ear/nasal)" || r.contains("eye/ear/nasal") -> context.getString(R.string.route_drops_eye_ear_nasal)
        r == "drops" || r.contains("قطر") || r.contains("goutte") || r.contains("tropf") -> context.getString(R.string.sched_route_Auto_drops)
        r == "sublingual" || r.contains("تحت اللسان") -> context.getString(R.string.route_sublingual)
        r == "nasal" || r.contains("أنف") || r.contains("nasale") -> context.getString(R.string.route_nasal)
        r == "ophthalmic" || r.contains("عين") || r.contains("ophtalm") || r.contains("ophthalm") -> context.getString(R.string.route_ophthalmic)
        r == "otic" || r.contains("أذن") || r.contains("auricul") || r.contains("otisch") -> context.getString(R.string.route_otic)
        r == "other" || r.contains("أخرى") || r.contains("autre") || r.contains("sonstig") -> context.getString(R.string.route_other)
        else -> route
    }
}

fun getLocalizedClassificationLabel(classification: MedicationRefillClassification, context: Context): String {
    return when (classification) {
        MedicationRefillClassification.ONGOING_REFILL -> context.getString(R.string.classification_ongoing_refill)
        MedicationRefillClassification.ONE_TIME -> context.getString(R.string.classification_one_time)
    }
}

