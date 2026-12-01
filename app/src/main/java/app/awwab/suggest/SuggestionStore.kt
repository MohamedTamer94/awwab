package app.awwab.suggest

import android.content.Context

/** Which suggestions the person put off, and until when. A bookkeeping detail, not a protection, so plain SharedPreferences. */
class SuggestionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("suggestions", Context.MODE_PRIVATE)

    fun snoozed(): Map<String, Long> = prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    fun snooze(id: String, today: Long) {
        prefs.edit().putLong(id, today + Suggestions.SNOOZE_DAYS).apply()
    }

    /** Debug builds only. */
    fun clear() {
        prefs.edit().clear().apply()
    }
}
