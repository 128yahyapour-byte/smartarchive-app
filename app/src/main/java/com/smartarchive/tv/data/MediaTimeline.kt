package com.smartarchive.tv.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed interface MediaTimelineItem {
    val key: String

    data class MonthHeader(override val key: String, val label: String) : MediaTimelineItem
    data class Row(override val key: String, val entries: List<MediaEntry>) : MediaTimelineItem
}

/**
 * Incrementally builds the month-grouped timeline off the main thread so paging through very
 * large archives does not re-group and re-format every loaded item.
 */
class MediaTimelineBuilder {
    private val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.forLanguageTag("fa-IR"))
    private val calendar: Calendar = (monthFormat.calendar.clone() as Calendar).apply {
        timeZone = TimeZone.getDefault()
    }
    private val items = ArrayList<MediaTimelineItem>()
    private var lastMonthKey: Int? = null
    private var rowEntries: ArrayList<MediaEntry>? = null
    private var rowIndex: Int = -1
    private var rowSize: Int = 0

    fun reset() {
        items.clear()
        lastMonthKey = null
        rowEntries = null
        rowIndex = -1
        rowSize = 0
    }

    fun appendAll(entries: List<MediaEntry>) {
        for (entry in entries) append(entry)
    }

    fun snapshot(): List<MediaTimelineItem> = items.toList()

    private fun append(entry: MediaEntry) {
        val monthKey = monthKeyOf(entry.dateTaken)
        if (monthKey != lastMonthKey) {
            lastMonthKey = monthKey
            val label = if (entry.dateTaken > 0) {
                monthFormat.format(Date(entry.dateTaken))
            } else {
                "تاریخ نامشخص"
            }
            items.add(MediaTimelineItem.MonthHeader("month-$monthKey", label))
            rowEntries = null
            rowIndex = -1
            rowSize = 0
        }

        val currentEntries = rowEntries
        if (currentEntries == null || rowSize >= ROW_SIZE) {
            val newEntries = arrayListOf(entry)
            rowEntries = newEntries
            rowIndex = items.size
            rowSize = 1
            items.add(MediaTimelineItem.Row("row-${entry.uri}", newEntries.toList()))
        } else {
            currentEntries.add(entry)
            rowSize = currentEntries.size
            items[rowIndex] = MediaTimelineItem.Row(
                "row-${currentEntries.first().uri}",
                currentEntries.toList()
            )
            if (rowSize >= ROW_SIZE) {
                rowEntries = null
                rowIndex = -1
            }
        }
    }

    private fun monthKeyOf(dateTaken: Long): Int {
        if (dateTaken <= 0) return UNKNOWN_MONTH_KEY
        calendar.timeInMillis = dateTaken
        return calendar.get(Calendar.YEAR) * 12 + calendar.get(Calendar.MONTH)
    }

    companion object {
        private const val ROW_SIZE = 6
        private const val UNKNOWN_MONTH_KEY = Int.MIN_VALUE
    }
}

fun buildMediaTimeline(entries: List<MediaEntry>): List<MediaTimelineItem> =
    MediaTimelineBuilder().apply { appendAll(entries) }.snapshot()
