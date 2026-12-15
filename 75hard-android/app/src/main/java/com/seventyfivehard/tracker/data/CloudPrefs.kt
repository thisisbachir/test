package com.seventyfivehard.tracker.data

import android.content.Context
import java.util.Base64

/**
 * Cloud sync settings: your site address, the keys made from your passphrase (never the passphrase
 * itself) and what was last agreed with the server. App-private, never in tracker.json or backups.
 */
object CloudAuth {
    private fun prefs(context: Context) = context.getSharedPreferences("cloud", Context.MODE_PRIVATE)

    fun url(context: Context): String = prefs(context).getString("url", "") ?: ""

    fun keys(context: Context): SyncKeys? {
        val p = prefs(context)
        val key = p.getString("key", null) ?: return null
        val token = p.getString("token", null) ?: return null
        return SyncKeys(Base64.getDecoder().decode(key), token)
    }

    fun connect(context: Context, url: String, keys: SyncKeys) = prefs(context).edit()
        .clear()
        .putString("url", url)
        .putString("key", Base64.getEncoder().encodeToString(keys.encKey))
        .putString("token", keys.token)
        .commit()

    fun disconnect(context: Context) = prefs(context).edit().clear().commit()

    fun lastRev(context: Context): Int = prefs(context).getInt("rev", 0)
    fun lastHash(context: Context): String? = prefs(context).getString("hash", null)
    fun lastSyncAt(context: Context): Long = prefs(context).getLong("at", 0)

    /** Records what the phone and the cloud now agree on. */
    fun synced(context: Context, rev: Int, hash: String) =
        prefs(context).edit().putInt("rev", rev).putString("hash", hash).putLong("at", System.currentTimeMillis()).commit()

    fun includeRetention(context: Context): Boolean = prefs(context).getBoolean("retention", false)
    fun setIncludeRetention(context: Context, on: Boolean) = prefs(context).edit().putBoolean("retention", on).remove("hash").commit()
}
