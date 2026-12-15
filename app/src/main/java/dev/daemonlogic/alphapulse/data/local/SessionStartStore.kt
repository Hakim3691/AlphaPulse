package dev.daemonlogic.alphapulse.data.local

import android.content.Context
import android.content.SharedPreferences

/**
 * C-71 — one persisted session clock, and one boot row per session.
 *
 * `AlphaPulseViewModel` used `System.currentTimeMillis()` captured at construction, so every
 * recreated view model restarted the header at `00:00:00` and the same sitting showed
 * `00:07:49` after `00:02:04`. The start instant is persisted here and resumed by every
 * view model. A stored start that is missing, non-positive or in the future (the device
 * clock moved back) begins at "now" rather than producing a negative elapsed time, and
 * `SYS_BOOT` is claimed once per session instead of once per view-model construction.
 *
 * The store holds two numbers and no credentials.
 *
 * Spec Ref: §2, §29, C-71
 */
object SessionClock {

    /** The start instant to resume: the stored one when it is usable, otherwise [nowMs]. */
    fun startFor(storedStartMs: Long?, nowMs: Long): Long =
        if (storedStartMs == null || storedStartMs <= 0L || storedStartMs > nowMs) nowMs
        else storedStartMs

    /** Whole seconds since [startMs], never negative. */
    fun elapsedSeconds(startMs: Long, nowMs: Long): Long =
        ((nowMs - startMs) / 1000L).coerceAtLeast(0L)
}

class SessionStartStore(private val prefs: SharedPreferences) {

    /** Records [startMs] as this session's start (used by a fresh start or a resume). */
    fun begin(startMs: Long): Long {
        prefs.edit().putLong(KEY_START_MS, startMs).apply()
        return startMs
    }

    fun currentStart(): Long? = prefs.getLong(KEY_START_MS, 0L).takeIf { it > 0L }

    /** Resumes the stored session, beginning one at [nowMs] when there is none to resume. */
    fun startOrBegin(nowMs: Long): Long {
        val stored = currentStart()
        val resolved = SessionClock.startFor(stored, nowMs)
        if (resolved != stored) prefs.edit().putLong(KEY_START_MS, resolved).apply()
        return resolved
    }

    /**
     * True when this call begins a session and should therefore write the one `SYS_BOOT`
     * row. A recreated view model in the same session gets false and writes nothing.
     */
    fun claimBoot(nowMs: Long): Boolean {
        val stored = currentStart()
        val resolved = SessionClock.startFor(stored, nowMs)
        if (stored == null || resolved != stored) {
            prefs.edit()
                .putLong(KEY_START_MS, resolved)
                .putBoolean(KEY_BOOT_LOGGED, true)
                .apply()
            return true
        }
        if (prefs.getBoolean(KEY_BOOT_LOGGED, false)) return false
        prefs.edit().putBoolean(KEY_BOOT_LOGGED, true).apply()
        return true
    }

    /** Ends the stored session; the next claim begins a new one. */
    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFERENCES_NAME = "session_start_prefs"
        const val KEY_START_MS = "session_start_ms"
        const val KEY_BOOT_LOGGED = "session_boot_logged"

        fun from(context: Context): SessionStartStore = SessionStartStore(
            context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        )
    }
}
