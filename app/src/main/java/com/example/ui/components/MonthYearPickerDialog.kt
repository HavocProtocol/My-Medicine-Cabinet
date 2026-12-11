package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.safety.ExpiryService
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * Responsive Material 3 Month & Year picker dialog for medicine expiration dates (MM/YYYY).
 * Supports enforcing a minimum allowed YearMonth (e.g., next month since medicines expire
 * starting on the 1st of the expiry month).
 */
@Composable
fun MonthYearPickerDialog(
    initialYearMonth: YearMonth,
    minAllowedYearMonth: YearMonth? = null,
    maxYear: Int = YearMonth.now().year + 25,
    onDismiss: () -> Unit,
    onConfirm: (YearMonth) -> Unit
) {
    val effectiveMinYear = remember(minAllowedYearMonth) {
        minAllowedYearMonth?.year ?: 2000
    }
    val safeInitial = remember(initialYearMonth, minAllowedYearMonth, maxYear) {
        val clampedYear = initialYearMonth.year.coerceIn(effectiveMinYear, maxYear)
        val candidate = YearMonth.of(clampedYear, initialYearMonth.monthValue)
        if (minAllowedYearMonth != null && candidate.isBefore(minAllowedYearMonth)) {
            minAllowedYearMonth
        } else {
            candidate
        }
    }

    var displayedYear by remember(safeInitial) { mutableIntStateOf(safeInitial.year) }
    var selectedYearMonth by remember(safeInitial) { mutableStateOf(safeInitial) }

    val quickYears = remember(effectiveMinYear, maxYear) {
        val start = maxOf(effectiveMinYear, YearMonth.now().year)
        val end = minOf(maxYear, start + 10)
        (start..end).toList()
    }

    val isSelectionValid = minAllowedYearMonth == null || !selectedYearMonth.isBefore(minAllowedYearMonth)
    val locale = remember { Locale.getDefault() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 420.dp)
                .testTag("month_year_picker_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.select_expiry_month_year_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Selected MM/YYYY summary pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = ExpiryService.formatExpiryMonthYear(selectedYearMonth),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.testTag("month_year_picker_preview")
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.expiry_rule_first_of_month_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Year stepper row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { if (displayedYear > effectiveMinYear) displayedYear-- },
                        enabled = displayedYear > effectiveMinYear,
                        modifier = Modifier.testTag("month_year_prev_year_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.previous_year)
                        )
                    }

                    Text(
                        text = displayedYear.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("month_year_displayed_year")
                    )

                    IconButton(
                        onClick = { if (displayedYear < maxYear) displayedYear++ },
                        enabled = displayedYear < maxYear,
                        modifier = Modifier.testTag("month_year_next_year_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.next_year)
                        )
                    }
                }

                // Quick year chips
                if (quickYears.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(quickYears) { year ->
                            FilterChip(
                                selected = displayedYear == year,
                                onClick = { displayedYear = year },
                                label = { Text(year.toString(), maxLines = 1) },
                                modifier = Modifier.testTag("month_year_quick_year_$year")
                            )
                        }
                    }
                }

                // 4x3 Month Grid (01..12)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (rowIndex in 0 until 4) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (colIndex in 0 until 3) {
                                val monthNumber = rowIndex * 3 + colIndex + 1
                                val candidateYm = YearMonth.of(displayedYear, monthNumber)
                                val enabled = minAllowedYearMonth == null || !candidateYm.isBefore(minAllowedYearMonth)
                                val isSelected = selectedYearMonth == candidateYm
                                val shortMonthName = remember(monthNumber, locale) {
                                    Month.of(monthNumber).getDisplayName(TextStyle.SHORT, locale)
                                }
                                val mmText = String.format(Locale.US, "%02d", monthNumber)

                                Surface(
                                    onClick = {
                                        if (enabled) {
                                            selectedYearMonth = candidateYm
                                        }
                                    },
                                    enabled = enabled,
                                    shape = RoundedCornerShape(12.dp),
                                    color = when {
                                        isSelected -> MaterialTheme.colorScheme.primary
                                        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    },
                                    border = if (isSelected) {
                                        null
                                    } else {
                                        BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 0.25f else 0.1f)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 52.dp)
                                        .testTag("month_picker_item_$monthNumber")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = mmText,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                isSelected -> MaterialTheme.colorScheme.onPrimary
                                                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                                else -> MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1
                                        )
                                        Text(
                                            text = shortMonthName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = when {
                                                isSelected -> MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("month_year_picker_cancel")
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = { onConfirm(selectedYearMonth) },
                        enabled = isSelectionValid,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("month_year_picker_confirm")
                    ) {
                        Text(stringResource(R.string.save), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
