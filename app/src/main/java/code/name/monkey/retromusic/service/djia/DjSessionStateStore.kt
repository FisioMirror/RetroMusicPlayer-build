package code.name.monkey.retromusic.service.djia

import android.content.Context
import androidx.core.content.edit

class DjSessionStateStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): DjAssistantContext = DjAssistantContext(
        mood = preferences.getString(KEY_MOOD, null)?.take(MAX_TEXT_CHARS),
        status = preferences.getString(KEY_STATUS, null)?.take(MAX_TEXT_CHARS),
        activity = preferences.getString(KEY_ACTIVITY, null)?.take(MAX_TEXT_CHARS)
    )

    fun write(state: DjAssistantContext) {
        preferences.edit {
            putString(KEY_MOOD, state.mood?.take(MAX_TEXT_CHARS))
            putString(KEY_STATUS, state.status?.take(MAX_TEXT_CHARS))
            putString(KEY_ACTIVITY, state.activity?.take(MAX_TEXT_CHARS))
        }
    }

    fun clear() {
        preferences.edit { clear() }
    }

    private companion object {
        const val PREFS_NAME = "dj_session_labels"
        const val KEY_MOOD = "mood"
        const val KEY_STATUS = "status"
        const val KEY_ACTIVITY = "activity"
        const val MAX_TEXT_CHARS = 200
    }
}
