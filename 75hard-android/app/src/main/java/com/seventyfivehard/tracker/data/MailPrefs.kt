package com.seventyfivehard.tracker.data

import android.content.Context

/**
 * Report mail settings: your address and the mail app authorization code (not your password),
 * plus where the last check stopped. App-private, never in tracker.json, backups or cloud sync.
 */
object MailAuth {
    private fun prefs(context: Context) = context.getSharedPreferences("report_mail", Context.MODE_PRIVATE)

    fun email(context: Context): String = prefs(context).getString("email", "") ?: ""
    fun code(context: Context): String? = prefs(context).getString("code", null)
    fun connected(context: Context): Boolean = code(context) != null

    fun save(context: Context, email: String, code: String) =
        prefs(context).edit().clear().putString("email", email.trim()).putString("code", code.replace(" ", "").trim()).commit()

    fun disconnect(context: Context) = prefs(context).edit().clear().commit()

    fun uidValidity(context: Context): Long = prefs(context).getLong("uidvalidity", 0)
    fun lastUid(context: Context): Long = prefs(context).getLong("uid", 0)
    fun lastCheck(context: Context): Long = prefs(context).getLong("checked", 0)
    fun found(context: Context): Int = prefs(context).getInt("found", 0)

    fun checked(context: Context, uidValidity: Long, lastUid: Long, newReports: Int) = prefs(context).edit()
        .putLong("uidvalidity", uidValidity).putLong("uid", lastUid).putLong("checked", System.currentTimeMillis())
        .putInt("found", found(context) + newReports).commit()
}
