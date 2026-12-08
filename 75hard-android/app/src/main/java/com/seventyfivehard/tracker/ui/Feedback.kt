package com.seventyfivehard.tracker.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.seventyfivehard.tracker.MainActivity
import com.seventyfivehard.tracker.R
import com.seventyfivehard.tracker.program.Cue

/** Vibration, beeps and the rest-timer notification. */
object Feedback {
    private const val REST_CHANNEL = "rest_timer"
    private const val REST_DONE_CHANNEL = "rest_done"
    private const val REST_ID = 7501

    /** Set by MainActivity so we only pop a heads-up when the app isn't on screen. */
    @Volatile var appVisible = false

    fun vibrate(context: Context, pattern: LongArray = longArrayOf(0, 350, 150, 350)) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        } ?: return
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    fun tick(context: Context) = vibrate(context, longArrayOf(0, 60))

    /** A different buzz for each kind of phase, so guided timers work with eyes closed. */
    fun cue(context: Context, cue: Cue, seconds: Int) {
        val quick = seconds <= 1
        val pattern = when (cue) {
            Cue.SQUEEZE, Cue.DRAW -> if (quick) longArrayOf(0, 35) else longArrayOf(0, 220)
            Cue.RELAX -> if (quick) return else longArrayOf(0, 60, 90, 60)
            Cue.LET_GO -> longArrayOf(0, 400)
            Cue.INHALE -> longArrayOf(0, 90)
            Cue.EXHALE -> longArrayOf(0, 50, 80, 50)
            Cue.READY -> longArrayOf(0, 30)
        }
        vibrate(context, pattern)
    }

    fun beep() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tone.release() }, 800)
        } catch (e: RuntimeException) {
            // Audio unavailable; the vibration still fires.
        }
    }

    private fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun channels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(REST_CHANNEL, "Rest timer", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(REST_DONE_CHANNEL, "Rest finished", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 1, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission")
    fun showRestCountdown(context: Context, seconds: Int, label: String) {
        if (!canNotify(context) || seconds <= 0) return
        channels(context)
        val n = NotificationCompat.Builder(context, REST_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Resting")
            .setContentText(label)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + seconds * 1000L)
            .setTimeoutAfter(seconds * 1000L + 2000L)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .build()
        try { NotificationManagerCompat.from(context).notify(REST_ID, n) } catch (e: SecurityException) { }
    }

    fun cancelRest(context: Context) = NotificationManagerCompat.from(context).cancel(REST_ID)

    @SuppressLint("MissingPermission")
    fun restOver(context: Context, label: String) {
        cancelRest(context)
        vibrate(context)
        beep()
        if (appVisible || !canNotify(context)) return
        channels(context)
        val n = NotificationCompat.Builder(context, REST_DONE_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Rest over")
            .setContentText("Next set: $label")
            .setTimeoutAfter(30_000L)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        try { NotificationManagerCompat.from(context).notify(REST_ID, n) } catch (e: SecurityException) { }
    }
}
