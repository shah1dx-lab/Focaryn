package dev.focaryn.sleep

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.KeyEvent
import dev.focaryn.data.Cat
import dev.focaryn.data.EventLog
import dev.focaryn.engine.PhoneNeeds
import dev.focaryn.engine.Suspender
import dev.focaryn.guard

/**
 * Stops music and video when the phone locks. First it asks politely (the pause key, then audio focus).
 * If something still plays, the other apps are paused by Android until the phone opens again.
 * Never touches a call, the clock, the ticked alarm apps or anything the phone needs.
 */
object Quiet {
    @Volatile private var running = false

    private fun audio(c: Context) = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun playing(c: Context): Boolean = try {
        val a = audio(c)
        // A ringing alarm that plays on the music channel is left alone.
        a.mode == AudioManager.MODE_NORMAL && a.isMusicActive &&
            a.activePlaybackConfigurations.none { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }
    } catch (_: Throwable) {
        false
    }

    /** Safe to call often. Does nothing when the phone is silent. Works on its own thread. */
    fun stopIfPlaying(c: Context) {
        if (running || !playing(c)) return
        running = true
        Thread {
            try {
                ask(c)
                Thread.sleep(3_000L)
                // The night may have ended, or a try started, while we waited.
                if (playing(c) && SleepEngine.current(c).locked) freeze(c)
            } catch (_: Throwable) {
            } finally {
                running = false
            }
        }.start()
    }

    private fun ask(c: Context) {
        val a = audio(c)
        guard { a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE)) }
        guard { a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE)) }
        guard {
            val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                )
                .setOnAudioFocusChangeListener { }
                .build()
            a.requestAudioFocus(focus)
            Thread.sleep(1_000L)
            a.abandonAudioFocusRequest(focus)
        }
    }

    private fun freeze(c: Context) {
        // Home screen apps stay: while the night runs Android calls Focaryn the home screen.
        val homes = c.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
        val keep = SleepEngine.allowedPackages(c) + homes
        val apps = c.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName }
            .filter { it !in keep && !PhoneNeeds.blocked(c, it) && !it.startsWith("moe.shizuku.") }
            .toSet()
        val result = Suspender.set(c, Suspender.Reason.SLEEP, apps)
        EventLog.add(c, Cat.LOCKS, "Sleep: something kept playing, so ${result.paused.size} apps are paused until the phone opens")
        // A try may have started while Android was working.
        if (!SleepEngine.current(c).locked) thaw(c)
    }

    /** Opens the apps that [freeze] paused. Safe to call when nothing was paused. */
    fun thaw(c: Context) {
        guard {
            if (Suspender.wants(c, Suspender.Reason.SLEEP)) Suspender.clear(c, Suspender.Reason.SLEEP)
        }
    }
}
