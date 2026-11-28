package com.jotnotes.app.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val TIME_FORMAT = SimpleDateFormat("HH:mm", Locale.getDefault())
private val MONTH_DAY_FORMAT = SimpleDateFormat("M月d日", Locale.getDefault())
private val FULL_DATE_FORMAT = SimpleDateFormat("yyyy年M月d日", Locale.getDefault())
private val DATE_TIME_FORMAT = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

private fun Calendar.sameDayAs(other: Calendar): Boolean =
    get(Calendar.YEAR) == other.get(Calendar.YEAR) &&
        get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)

/** "14:03" today, "昨天", "3月9日" this year, otherwise the full date. */
fun formatRelative(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    val then = Calendar.getInstance().apply { timeInMillis = timestamp }
    val now = Calendar.getInstance()
    if (then.sameDayAs(now)) return TIME_FORMAT.format(Date(timestamp))
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (then.sameDayAs(yesterday)) return "昨天"
    return if (then.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
        MONTH_DAY_FORMAT.format(Date(timestamp))
    } else {
        FULL_DATE_FORMAT.format(Date(timestamp))
    }
}

fun formatDateTime(timestamp: Long): String =
    if (timestamp <= 0L) "" else DATE_TIME_FORMAT.format(Date(timestamp))

/** Days left before a trashed note is removed for good. */
fun daysLeftInTrash(trashedAt: Long, maxAgeMillis: Long = 30L * 24 * 60 * 60 * 1000): Long {
    if (trashedAt <= 0L) return 0
    val elapsed = System.currentTimeMillis() - trashedAt
    val remaining = maxAgeMillis - elapsed
    return (remaining / (24L * 60 * 60 * 1000)).coerceAtLeast(0)
}
