package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.MedicationSchedule
import com.example.data.Medicine
import com.example.schedule.ScheduleFrequency

/**
 * Formats a Medicine's saved dosage frequency into a localized human-readable summary.
 * On [Medicine], [Medicine.dosageIntervalValue] stores:
 * - hours for EVERY_X_HOURS
 * - days for INTERVAL_DAYS
 * - weeks for WEEKLY
 */
fun formatMedicineFrequencySummary(context: Context, medicine: Medicine): String? {
    val freqKey = medicine.dosageFrequencyType?.takeIf { it.isNotBlank() } ?: return null
    return formatDosageFrequencyParts(
        context = context,
        frequency = ScheduleFrequency.fromKey(freqKey),
        intervalHours = medicine.dosageIntervalValue,
        intervalDays = medicine.dosageIntervalValue,
        intervalWeeks = medicine.dosageIntervalValue,
        daysMask = medicine.dosageDaysMask
    )
}

/**
 * Formats a MedicationSchedule's dosage frequency into a localized human-readable summary.
 * On [MedicationSchedule], intervalDays stores total days (multiples of 7 for WEEKLY),
 * and intervalHours stores hours for EVERY_X_HOURS.
 */
fun formatScheduleFrequencySummary(context: Context, schedule: MedicationSchedule): String {
    val freq = ScheduleFrequency.fromKey(schedule.frequencyType)
    val weeks = ((schedule.intervalDays ?: 7) / 7).coerceAtLeast(1)
    return formatDosageFrequencyParts(
        context = context,
        frequency = freq,
        intervalHours = schedule.intervalHours,
        intervalDays = schedule.intervalDays,
        intervalWeeks = weeks,
        daysMask = schedule.selectedDaysMask
    )
}

fun formatDosageFrequencySummary(
    context: Context,
    frequency: ScheduleFrequency,
    intervalHours: Int? = null,
    intervalDays: Int? = null,
    intervalWeeks: Int? = null,
    daysMask: String? = null
): String = formatDosageFrequencyParts(
    context = context,
    frequency = frequency,
    intervalHours = intervalHours,
    intervalDays = intervalDays,
    intervalWeeks = intervalWeeks,
    daysMask = daysMask
)

private fun formatDosageFrequencyParts(
    context: Context,
    frequency: ScheduleFrequency,
    intervalHours: Int?,
    intervalDays: Int?,
    intervalWeeks: Int?,
    daysMask: String?
): String {
    return when (frequency) {
        ScheduleFrequency.EVERY_X_HOURS -> {
            val hrs = (intervalHours ?: 8).coerceIn(1, 24)
            context.getString(R.string.freq_summary_every_x_hours, hrs)
        }
        ScheduleFrequency.DAILY -> context.getString(R.string.freq_summary_daily)
        ScheduleFrequency.INTERVAL_DAYS, ScheduleFrequency.CUSTOM_REPEAT -> {
            val days = (intervalDays ?: 2).coerceAtLeast(1)
            if (days == 1) {
                context.getString(R.string.freq_summary_daily)
            } else {
                context.getString(R.string.freq_summary_every_x_days, days)
            }
        }
        ScheduleFrequency.WEEKLY -> {
            val weeks = (intervalWeeks ?: 1).coerceAtLeast(1)
            if (weeks == 1) {
                context.getString(R.string.freq_summary_weekly)
            } else {
                context.getString(R.string.freq_summary_every_x_weeks, weeks)
            }
        }
        ScheduleFrequency.SELECTED_DAYS -> {
            val dayLabels = parseDaysMask(daysMask).map { day ->
                when (day) {
                    1 -> context.getString(R.string.sched_day_mon)
                    2 -> context.getString(R.string.sched_day_tue)
                    3 -> context.getString(R.string.sched_day_wed)
                    4 -> context.getString(R.string.sched_day_thu)
                    5 -> context.getString(R.string.sched_day_fri)
                    6 -> context.getString(R.string.sched_day_sat)
                    7 -> context.getString(R.string.sched_day_sun)
                    else -> ""
                }
            }.filter { it.isNotBlank() }
            if (dayLabels.isEmpty()) {
                context.getString(R.string.sched_freq_selected_days)
            } else {
                dayLabels.joinToString(", ")
            }
        }
        ScheduleFrequency.AS_NEEDED -> context.getString(R.string.freq_summary_as_needed)
    }
}

fun parseDaysMask(daysMask: String?): List<Int> {
    return daysMask.orEmpty()
        .split(",")
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 1..7 }
        .distinct()
        .sorted()
}

fun encodeDaysMask(days: Set<Int>): String? {
    val clean = days.filter { it in 1..7 }.sorted()
    return if (clean.isEmpty()) null else clean.joinToString(",")
}

/**
 * Shared responsive dosage frequency selector used in Add Medicine, Edit Medicine,
 * and Add/Edit Medication Schedule.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DosageFrequencySelector(
    selectedFrequency: ScheduleFrequency,
    onFrequencySelected: (ScheduleFrequency) -> Unit,
    intervalHoursText: String,
    onIntervalHoursChange: (String) -> Unit,
    intervalDaysText: String,
    onIntervalDaysChange: (String) -> Unit,
    intervalWeeksText: String,
    onIntervalWeeksChange: (String) -> Unit,
    selectedDaysOfWeek: Set<Int>,
    onToggleDayOfWeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showFirstDoseTimeControl: Boolean = false,
    firstDoseTimeHm: String = "08:00",
    onClickFirstDoseTime: () -> Unit = {},
    hourlyPreviewTimes: List<String> = emptyList(),
    testTagPrefix: String = "freq"
) {
    val frequencyOptions = listOf(
        ScheduleFrequency.DAILY to stringResource(R.string.sched_freq_daily),
        ScheduleFrequency.EVERY_X_HOURS to stringResource(R.string.sched_freq_every_x_hours),
        ScheduleFrequency.INTERVAL_DAYS to stringResource(R.string.sched_freq_interval),
        ScheduleFrequency.WEEKLY to stringResource(R.string.sched_freq_weekly),
        ScheduleFrequency.SELECTED_DAYS to stringResource(R.string.sched_freq_selected_days),
        ScheduleFrequency.AS_NEEDED to stringResource(R.string.sched_freq_as_needed)
    )

    val dayLabels = listOf(
        1 to stringResource(R.string.sched_day_mon),
        2 to stringResource(R.string.sched_day_tue),
        3 to stringResource(R.string.sched_day_wed),
        4 to stringResource(R.string.sched_day_thu),
        5 to stringResource(R.string.sched_day_fri),
        6 to stringResource(R.string.sched_day_sat),
        7 to stringResource(R.string.sched_day_sun)
    )

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    )

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_selector_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.EventRepeat,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.dosage_frequency_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                frequencyOptions.forEach { (freq, label) ->
                    val isSelected = selectedFrequency == freq ||
                        (freq == ScheduleFrequency.INTERVAL_DAYS && selectedFrequency == ScheduleFrequency.CUSTOM_REPEAT)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onFrequencySelected(freq) },
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.testTag("${testTagPrefix}_mode_${freq.key}")
                    )
                }
            }

            when (selectedFrequency) {
                ScheduleFrequency.EVERY_X_HOURS -> {
                    val presetHours = listOf(4, 6, 8, 12)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        presetHours.forEach { hrs ->
                            FilterChip(
                                selected = intervalHoursText.trim().toIntOrNull() == hrs,
                                onClick = { onIntervalHoursChange(hrs.toString()) },
                                label = { Text("${hrs}h") },
                                modifier = Modifier.testTag("${testTagPrefix}_hours_preset_$hrs")
                            )
                        }
                    }

                    val parsedHrs = intervalHoursText.trim().toIntOrNull()
                    OutlinedTextField(
                        value = intervalHoursText,
                        onValueChange = { raw ->
                            onIntervalHoursChange(raw.filter { it.isDigit() }.take(2))
                        },
                        label = { Text(stringResource(R.string.sched_interval_hours_label)) },
                        singleLine = true,
                        isError = parsedHrs == null || parsedHrs !in 1..24,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${testTagPrefix}_interval_hours_input")
                    )

                    if (showFirstDoseTimeControl) {
                        OutlinedButton(
                            onClick = onClickFirstDoseTime,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("${testTagPrefix}_first_dose_time_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccessTime,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${stringResource(R.string.sched_first_dose_time_label)}: $firstDoseTimeHm",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hourlyPreviewTimes.isNotEmpty()) {
                            Text(
                                text = stringResource(
                                    R.string.sched_hourly_preview_label,
                                    hourlyPreviewTimes.size,
                                    hourlyPreviewTimes.joinToString(", ")
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                ScheduleFrequency.INTERVAL_DAYS, ScheduleFrequency.CUSTOM_REPEAT -> {
                    val presetDays = listOf(2, 3, 5, 7)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        presetDays.forEach { days ->
                            FilterChip(
                                selected = intervalDaysText.trim().toIntOrNull() == days,
                                onClick = { onIntervalDaysChange(days.toString()) },
                                label = { Text(stringResource(R.string.freq_summary_every_x_days, days)) },
                                modifier = Modifier.testTag("${testTagPrefix}_days_preset_$days")
                            )
                        }
                    }

                    val parsedDays = intervalDaysText.trim().toIntOrNull()
                    OutlinedTextField(
                        value = intervalDaysText,
                        onValueChange = { raw ->
                            onIntervalDaysChange(raw.filter { it.isDigit() }.take(3))
                        },
                        label = { Text(stringResource(R.string.sched_interval_days_label)) },
                        singleLine = true,
                        isError = parsedDays == null || parsedDays < 2,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${testTagPrefix}_interval_days_input")
                    )
                }

                ScheduleFrequency.WEEKLY -> {
                    val presetWeeks = listOf(1, 2, 3, 4)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        presetWeeks.forEach { weeks ->
                            FilterChip(
                                selected = intervalWeeksText.trim().toIntOrNull() == weeks,
                                onClick = { onIntervalWeeksChange(weeks.toString()) },
                                label = {
                                    Text(
                                        if (weeks == 1) stringResource(R.string.freq_summary_weekly)
                                        else stringResource(R.string.freq_summary_every_x_weeks, weeks)
                                    )
                                },
                                modifier = Modifier.testTag("${testTagPrefix}_weeks_preset_$weeks")
                            )
                        }
                    }

                    val parsedWeeks = intervalWeeksText.trim().toIntOrNull()
                    OutlinedTextField(
                        value = intervalWeeksText,
                        onValueChange = { raw ->
                            onIntervalWeeksChange(raw.filter { it.isDigit() }.take(2))
                        },
                        label = { Text(stringResource(R.string.sched_interval_weeks_label)) },
                        singleLine = true,
                        isError = parsedWeeks == null || parsedWeeks !in 1..52,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${testTagPrefix}_interval_weeks_input")
                    )
                }

                ScheduleFrequency.SELECTED_DAYS -> {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        dayLabels.forEach { (dayNum, dayLabel) ->
                            FilterChip(
                                selected = selectedDaysOfWeek.contains(dayNum),
                                onClick = { onToggleDayOfWeek(dayNum) },
                                label = { Text(dayLabel, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.testTag("${testTagPrefix}_day_$dayNum")
                            )
                        }
                    }
                }

                ScheduleFrequency.AS_NEEDED -> {
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.sched_as_needed_helper),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                ScheduleFrequency.DAILY -> {
                    // No extra inputs needed for Daily
                }
            }
        }
    }
}
