package io.github.impostor343.luma.reminders

import android.content.Context
import android.content.SharedPreferences

/**
 * Remembers events whose screen-off flash closed after 5 seconds without an answer.
 * Those events are not penalised in the productivity score, because the person may be doing
 * non-phone work. Only an explicit "No" or an unfinished, answered task counts as missed.
 */
object FlashExcuse {
    private const val PREFS = "luma_flash_excuse"

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
    }

    fun markUnanswered(context: Context, eventId: String) {
        init(context)
        if (eventId.isNotBlank()) prefs?.edit()?.putBoolean(eventId, true)?.apply()
    }

    fun isExcused(eventId: String): Boolean = prefs?.getBoolean(eventId, false) ?: false
}
