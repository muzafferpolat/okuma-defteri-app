package com.example.util

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object DateUtils {
    private val ISO_DATE_REGEX = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")

    fun todayIsoDate(): String {
        val cal = Calendar.getInstance()
        return formatCalendarIso(cal)
    }

    fun startOfMonthIsoDate(): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return formatCalendarIso(cal)
    }

    fun formatDateTr(isoDate: String): String {
        val parts = isoDate.split("-")
        return if (parts.size == 3) {
            "${parts[2]}.${parts[1]}.${parts[0]}"
        } else {
            isoDate
        }
    }

    fun isValidIsoDate(value: String): Boolean {
        if (!ISO_DATE_REGEX.matches(value)) return false
        val parts = value.split("-")
        val month = parts[1].toIntOrNull() ?: return false
        val day = parts[2].toIntOrNull() ?: return false
        return month in 1..12 && day in 1..31
    }

    fun isoToUtcMillis(isoDate: String): Long? {
        if (!isValidIsoDate(isoDate)) return null
        val parts = isoDate.split("-")
        val year = parts[0].toIntOrNull() ?: return null
        val month = (parts[1].toIntOrNull() ?: return null) - 1
        val day = parts[2].toIntOrNull() ?: return null
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day, 12, 0, 0)
        }.timeInMillis
    }

    fun utcMillisToIso(millis: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = millis
        }
        return formatCalendarIso(cal)
    }

    private fun formatCalendarIso(cal: Calendar): String {
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }
}
