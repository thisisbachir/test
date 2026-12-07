package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.RetentionData
import com.seventyfivehard.tracker.data.RetentionPeriod
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object Retention {
    val MILESTONES = listOf(7, 14, 30, 60, 90)

    private fun days(from: LocalDate, to: LocalDate) = ChronoUnit.DAYS.between(from, to).toInt()

    fun current(r: RetentionData): RetentionPeriod? = r.periods.lastOrNull { it.resetOn == null }

    /** Day count of the current streak; the start date is day 1. */
    fun currentDays(r: RetentionData, today: LocalDate): Int {
        val start = current(r)?.let { LocalDate.parse(it.start) } ?: return 0
        return if (today.isBefore(start)) 0 else days(start, today) + 1
    }

    /** Days held in a period: up to the day before its reset, or up to today. */
    fun length(p: RetentionPeriod, today: LocalDate): Int {
        val start = LocalDate.parse(p.start)
        val end = p.resetOn?.let { LocalDate.parse(it) } ?: today.plusDays(1)
        return days(start, end).coerceAtLeast(0)
    }

    fun longest(r: RetentionData, today: LocalDate): Int = r.periods.maxOfOrNull { length(it, today) } ?: 0

    fun nextMilestone(days: Int): Int? = MILESTONES.firstOrNull { it > days }

    /** 0..1 progress from the last milestone passed to the next one. */
    fun progress(days: Int): Float {
        val next = nextMilestone(days) ?: return 1f
        val prev = MILESTONES.lastOrNull { it <= days } ?: 0
        return (days - prev).toFloat() / (next - prev)
    }

    /** Ends the current streak on [date] and starts a new one the next day. */
    fun reset(r: RetentionData, date: LocalDate, note: String): RetentionData {
        val cur = current(r)
        if (cur != null && LocalDate.parse(cur.start).isAfter(date)) {
            // Already reset for this date: just keep the note.
            val prev = r.periods.lastOrNull { it.resetOn == date.toString() } ?: return r
            return r.copy(periods = r.periods.map { if (it === prev && note.isNotBlank()) it.copy(note = note) else it })
        }
        val closed = r.periods.map { if (it === cur) it.copy(resetOn = date.toString(), note = note.trim()) else it }
        return r.copy(periods = closed + RetentionPeriod(start = date.plusDays(1).toString()))
    }

    /** Undo the most recent reset (e.g. tapped by mistake). */
    fun undoLastReset(r: RetentionData): RetentionData {
        val cur = current(r) ?: return r
        val lastReset = r.periods.lastOrNull { it.resetOn != null } ?: return r
        if (lastReset.resetOn != LocalDate.parse(cur.start).minusDays(1).toString()) return r
        return r.copy(periods = r.periods.filter { it !== cur }.map { if (it === lastReset) it.copy(resetOn = null, note = "") else it })
    }

    enum class DayStatus { HELD, RESET, NONE }

    fun status(r: RetentionData, date: LocalDate): DayStatus {
        if (r.periods.any { it.resetOn == date.toString() }) return DayStatus.RESET
        val held = r.periods.any { p ->
            val start = LocalDate.parse(p.start)
            !date.isBefore(start) && (p.resetOn == null || date.isBefore(LocalDate.parse(p.resetOn)))
        }
        return if (held) DayStatus.HELD else DayStatus.NONE
    }
}
