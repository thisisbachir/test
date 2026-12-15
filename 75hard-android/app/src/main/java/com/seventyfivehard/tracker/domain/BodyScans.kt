package com.seventyfivehard.tracker.domain

import com.seventyfivehard.tracker.data.AppData
import com.seventyfivehard.tracker.data.BodyScan
import com.seventyfivehard.tracker.data.Youjiu
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Body composition scans: importing, comparing and what they feed into. */
object BodyScans {
    /** A measured BMR is used for food targets for this long after the scan. */
    const val BMR_VALID_DAYS = 90L

    data class ImportResult(val data: AppData, val added: Int, val latest: BodyScan?)

    /**
     * Adds scans (new ones, and fuller copies of known ones). Each scan's weight becomes that day's
     * weigh-in unless you already logged one.
     */
    fun import(d: AppData, scans: List<BodyScan>): ImportResult {
        val known = d.bodyScans.map { it.id }.toSet()
        val merged = Youjiu.merge(d.bodyScans, scans)
        val weighIns = d.weighIns.toMutableMap()
        scans.forEach { s -> if (s.weight != null && s.date !in weighIns) weighIns[s.date] = s.weight }
        return ImportResult(d.copy(bodyScans = merged, weighIns = weighIns), scans.count { it.id !in known }, merged.lastOrNull())
    }

    fun latest(d: AppData): BodyScan? = d.bodyScans.maxByOrNull { it.time }

    fun previous(d: AppData, scan: BodyScan): BodyScan? = d.bodyScans.filter { it.time < scan.time }.maxByOrNull { it.time }

    /** The scanner's measured BMR, if a scan is recent enough to trust over the formula. */
    fun recentBmr(d: AppData, today: LocalDate): Int? {
        val s = d.bodyScans.filter { it.bmr != null }.maxByOrNull { it.time } ?: return null
        val age = ChronoUnit.DAYS.between(LocalDate.parse(s.date), today)
        return s.bmr.takeIf { age in 0..BMR_VALID_DAYS }
    }

    /** Where a value sits against its normal range: -1 below, 0 inside, 1 above, null without a range. */
    fun position(value: Double?, low: Double?, high: Double?): Int? = when {
        value == null || low == null || high == null -> null
        value < low -> -1
        value > high -> 1
        else -> 0
    }

    /** Posture findings the guided posture routine works on. */
    val routineCovers = setOf("cervical_spine_front", "round_shouldered_hunchback", "pelvis", "pelvis_right", "uneven_shoulders")
}
