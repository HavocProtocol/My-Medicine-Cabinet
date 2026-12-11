package com.example.safety

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class ExpiryStatus {
    EXPIRED, WITHIN_30, WITHIN_60, WITHIN_90, OK
}

/**
 * Authoritative 3-tier expiration classification required across the application:
 * Expiry dates are Month & Year only (MM/YYYY), effective on the 1st of the expiry month:
 * - EXPIRED: Current date is on or after the 1st of the expiry month (current month or past).
 * - EXPIRING_SOON: Expires within the configured warning period (1 <= daysUntil(1st of expiry month) <= warningDays).
 * - ACTIVE: Not expired and outside the configured near-expiration warning period (daysUntil > warningDays).
 */
enum class MedicineExpirationStatus(val key: String) {
    ACTIVE("ACTIVE"),
    EXPIRING_SOON("EXPIRING_SOON"),
    EXPIRED("EXPIRED");

    companion object {
        fun fromKey(key: String?): MedicineExpirationStatus =
            entries.find { it.key.equals(key, ignoreCase = true) } ?: ACTIVE
    }
}

object ExpiryService {
    const val DEFAULT_WARNING_DAYS = 7

    fun currentLocalDate(zoneId: ZoneId = ZoneId.systemDefault()): LocalDate {
        return LocalDate.now(zoneId)
    }

    fun currentYearMonth(zoneId: ZoneId = ZoneId.systemDefault()): YearMonth {
        return YearMonth.now(zoneId)
    }

    fun normalizeToExpiryMonthStart(date: LocalDate): LocalDate {
        return date.withDayOfMonth(1)
    }

    fun daysUntil(now: LocalDate, expiry: LocalDate): Long {
        return ChronoUnit.DAYS.between(now, normalizeToExpiryMonthStart(expiry))
    }

    /**
     * Converts epoch milliseconds to a [LocalDate] without off-by-one-day drift.
     * Exact UTC midnight timestamps (multiples of 86,400,000 ms) are interpreted in UTC
     * so every timezone resolves the exact same calendar year/month/day.
     */
    fun millisToLocalDate(
        millis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): LocalDate {
        if (millis % 86_400_000L == 0L) {
            return Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
        }
        return Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
    }

    /**
     * Converts epoch milliseconds to the expiry [YearMonth].
     */
    fun millisToExpiryYearMonth(
        millis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): YearMonth {
        return YearMonth.from(millisToLocalDate(millis, zoneId))
    }

    /**
     * Stores a Month & Year expiry as UTC midnight on the 1st day of the expiry month.
     * This aligns with both the 1st-of-month expiry rule and timezone-safe UTC midnight detection.
     */
    fun yearMonthToStoredExpiryMillis(yearMonth: YearMonth): Long {
        return yearMonth.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    /**
     * Converts a [LocalDate] to stored expiry epoch milliseconds normalized to the 1st of its month.
     */
    fun localDateToStoredExpiryMillis(
        date: LocalDate,
        @Suppress("UNUSED_PARAMETER") zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        return yearMonthToStoredExpiryMillis(YearMonth.from(date))
    }

    /**
     * Formats an expiry [YearMonth] as "MM/YYYY" (e.g. "03/2028").
     */
    fun formatExpiryMonthYear(yearMonth: YearMonth): String {
        return String.format(Locale.US, "%02d/%04d", yearMonth.monthValue, yearMonth.year)
    }

    /**
     * Formats a [LocalDate] as "MM/YYYY" (e.g. "03/2028").
     */
    fun formatExpiryMonthYear(date: LocalDate): String {
        return formatExpiryMonthYear(YearMonth.from(date))
    }

    /**
     * Formats stored expiry epoch milliseconds as "MM/YYYY" (e.g. "03/2028").
     */
    fun formatExpiryMonthYear(
        millis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        return formatExpiryMonthYear(millisToExpiryYearMonth(millis, zoneId))
    }

    /**
     * Parses month/year expiry inputs such as "MM/YYYY", "M/YYYY", "MM-YYYY", "MM/YY",
     * "YYYY-MM", "YYYY-MM-DD", or "DD/MM/YYYY" into a [YearMonth].
     */
    fun parseExpiryMonthYear(rawInput: String?): YearMonth? {
        if (rawInput.isNullOrBlank()) return null
        val normalized = normalizeDigits(rawInput.trim())

        // 1. MM/YYYY, M/YYYY, MM-YYYY, MM.YYYY
        Regex("""^(\d{1,2})[/\-.](\d{4})$""").matchEntire(normalized)?.let { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return null
            val year = m.groupValues[2].toIntOrNull() ?: return null
            if (month in 1..12 && year in 1990..2100) return YearMonth.of(year, month)
            return null
        }

        // 2. MM/YY, M/YY, MM-YY
        Regex("""^(\d{1,2})[/\-.](\d{2})$""").matchEntire(normalized)?.let { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return null
            val yy = m.groupValues[2].toIntOrNull() ?: return null
            val year = if (yy in 0..69) 2000 + yy else 1900 + yy
            if (month in 1..12 && year in 1990..2100) return YearMonth.of(year, month)
            return null
        }

        // 3. YYYY-MM, YYYY/MM
        Regex("""^(\d{4})[/\-.](\d{1,2})$""").matchEntire(normalized)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return null
            val month = m.groupValues[2].toIntOrNull() ?: return null
            if (month in 1..12 && year in 1990..2100) return YearMonth.of(year, month)
            return null
        }

        // 4. YYYY-MM-DD or YYYY/MM/DD
        Regex("""^(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})$""").matchEntire(normalized)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return null
            val month = m.groupValues[2].toIntOrNull() ?: return null
            if (month in 1..12 && year in 1990..2100) return YearMonth.of(year, month)
            return null
        }

        // 5. DD/MM/YYYY or DD-MM-YYYY
        Regex("""^(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4})$""").matchEntire(normalized)?.let { m ->
            val month = m.groupValues[2].toIntOrNull() ?: return null
            val year = m.groupValues[3].toIntOrNull() ?: return null
            if (month in 1..12 && year in 1990..2100) return YearMonth.of(year, month)
            return null
        }

        return null
    }

    private fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Converts Material 3 DatePicker selectedDateMillis (UTC midnight) to a [LocalDate].
     */
    fun datePickerMillisToLocalDate(selectedDateMillis: Long): LocalDate {
        return Instant.ofEpochMilli(selectedDateMillis).atZone(ZoneOffset.UTC).toLocalDate()
    }

    /**
     * Converts a [LocalDate] to Material 3 DatePicker UTC midnight milliseconds.
     */
    fun localDateToDatePickerMillis(date: LocalDate): Long {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    /**
     * Calculates the number of calendar days between [nowMillis] and the 1st of the expiry month in [zoneId].
     */
    fun daysUntilMillis(
        nowMillis: Long,
        expiryMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val expiryStart = millisToExpiryYearMonth(expiryMillis, zoneId).atDay(1)
        return ChronoUnit.DAYS.between(today, expiryStart)
    }

    /**
     * Shared expiration status calculation used throughout the application.
     * Medicines expire starting on the 1st of their expiry month:
     * - EXPIRED: today is in the expiry month or later (daysUntil <= 0)
     * - EXPIRING_SOON: 1 <= daysUntil(1st of expiry month) <= warningDays
     * - ACTIVE: daysUntil > warningDays
     */
    fun evaluateExpirationStatus(
        now: LocalDate,
        expiry: LocalDate,
        warningDays: Int = DEFAULT_WARNING_DAYS
    ): MedicineExpirationStatus {
        val effectiveWarningDays = warningDays.coerceAtLeast(1)
        val d = daysUntil(now, expiry)
        return when {
            d <= 0L -> MedicineExpirationStatus.EXPIRED
            d <= effectiveWarningDays.toLong() -> MedicineExpirationStatus.EXPIRING_SOON
            else -> MedicineExpirationStatus.ACTIVE
        }
    }

    fun evaluateExpirationStatusYearMonth(
        now: LocalDate,
        expiry: YearMonth,
        warningDays: Int = DEFAULT_WARNING_DAYS
    ): MedicineExpirationStatus {
        return evaluateExpirationStatus(now, expiry.atDay(1), warningDays)
    }

    fun evaluateExpirationStatusMillis(
        nowMillis: Long,
        expiryMillis: Long?,
        warningDays: Int = DEFAULT_WARNING_DAYS,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): MedicineExpirationStatus {
        if (expiryMillis == null || expiryMillis <= 0L) {
            return MedicineExpirationStatus.EXPIRED
        }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val expiryStart = millisToExpiryYearMonth(expiryMillis, zoneId).atDay(1)
        return evaluateExpirationStatus(today, expiryStart, warningDays)
    }

    /**
     * Validation rule for Add Medicine:
     * Expiry month must be strictly after the current month (since medicines expire on the 1st of their expiry month).
     */
    fun isValidNewMedicineExpiryDate(
        today: LocalDate,
        expiry: LocalDate
    ): Boolean {
        return YearMonth.from(expiry).isAfter(YearMonth.from(today))
    }

    fun isValidNewMedicineExpiryYearMonth(
        today: LocalDate,
        expiry: YearMonth
    ): Boolean {
        return expiry.isAfter(YearMonth.from(today))
    }

    fun isValidNewMedicineExpiryMillis(
        nowMillis: Long,
        expiryMillis: Long?,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (expiryMillis == null || expiryMillis <= 0L) return false
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val expiryYm = millisToExpiryYearMonth(expiryMillis, zoneId)
        return isValidNewMedicineExpiryYearMonth(today, expiryYm)
    }

    fun classify(now: LocalDate, expiry: LocalDate): ExpiryStatus {
        val d = daysUntil(now, expiry)
        return when {
            d <= 0 -> ExpiryStatus.EXPIRED
            d <= 30 -> ExpiryStatus.WITHIN_30
            d <= 60 -> ExpiryStatus.WITHIN_60
            d <= 90 -> ExpiryStatus.WITHIN_90
            else -> ExpiryStatus.OK
        }
    }

    fun classifyYearMonth(now: LocalDate, expiry: YearMonth): ExpiryStatus {
        return classify(now, expiry.atDay(1))
    }

    fun alertsFor(now: LocalDate, expiry: LocalDate): List<String> {
        return when (classify(now, expiry)) {
            ExpiryStatus.EXPIRED -> listOf("expired")
            ExpiryStatus.WITHIN_30 -> listOf("expiry_30")
            ExpiryStatus.WITHIN_60 -> listOf("expiry_60")
            ExpiryStatus.WITHIN_90 -> listOf("expiry_90")
            ExpiryStatus.OK -> emptyList()
        }
    }

    fun isUsable(now: LocalDate, expiry: LocalDate): Boolean {
        return evaluateExpirationStatus(now, expiry) != MedicineExpirationStatus.EXPIRED
    }
}

/**
 * Shared quantity-change and refill classification evaluator (Section 4.1 - 4.4).
 * Ensures that:
 * - Refill Needed contains only medicines classified as ONGOING_REFILL whose total quantity is <= 0.
 * - One-Time Medications contains only medicines classified as ONE_TIME whose total quantity is <= 0.
 * - No medicine appears in both lists, and no duplicate entries exist.
 * - Increasing quantity > 0 immediately removes a medicine from the depleted lists.
 */
object MedicationRefillEvaluator {

    data class DepletedMedicineEntry(
        val medicine: com.example.data.Medicine,
        val primaryInventoryItem: com.example.data.InventoryItem?,
        val totalRemainingQuantity: Double,
        val classification: com.example.data.MedicationRefillClassification
    )

    data class RefillEvaluationResult(
        val refillNeeded: List<DepletedMedicineEntry>,
        val oneTimeCompleted: List<DepletedMedicineEntry>
    )

    fun evaluate(
        medicines: List<com.example.data.Medicine>,
        inventoryItems: List<com.example.data.InventoryItem>
    ): RefillEvaluationResult {
        val itemsByMedicineId = inventoryItems.groupBy { it.medicineId }
        val refillNeeded = mutableListOf<DepletedMedicineEntry>()
        val oneTimeCompleted = mutableListOf<DepletedMedicineEntry>()
        val seenMedicineIds = mutableSetOf<Int>()

        for (medicine in medicines) {
            if (!seenMedicineIds.add(medicine.id)) continue
            val medItems = itemsByMedicineId[medicine.id].orEmpty()
            val totalQty = if (medItems.isEmpty()) 0.0 else medItems.sumOf { it.quantity.coerceAtLeast(0.0) }
            if (totalQty <= 0.0) {
                val primaryItem = medItems.maxByOrNull { it.expiryDate }
                val classification = com.example.data.MedicationRefillClassification.fromKey(medicine.refillClassification)
                val entry = DepletedMedicineEntry(
                    medicine = medicine,
                    primaryInventoryItem = primaryItem,
                    totalRemainingQuantity = 0.0,
                    classification = classification
                )
                when (classification) {
                    com.example.data.MedicationRefillClassification.ONGOING_REFILL -> refillNeeded.add(entry)
                    com.example.data.MedicationRefillClassification.ONE_TIME -> oneTimeCompleted.add(entry)
                }
            }
        }

        return RefillEvaluationResult(
            refillNeeded = refillNeeded,
            oneTimeCompleted = oneTimeCompleted
        )
    }
}
