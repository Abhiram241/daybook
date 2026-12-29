package com.daybook.app.data.ai.routine

import android.content.Context
import com.daybook.app.data.ai.AiKeyStore
import com.daybook.app.data.ai.AiProviderId
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Which provider/key/model the routine AI flows use, plus the shared "data leaves device" notice flag. */
@Singleton
class RoutineAiAccess @Inject constructor(
    private val keyStore: AiKeyStore,
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("daybook_ai_routine", Context.MODE_PRIVATE)

    val states get() = keyStore.states

    fun noticeAcknowledged(): Boolean = runCatching { prefs.getBoolean("notice_ack", false) }.getOrDefault(false)
    fun acknowledge() { runCatching { prefs.edit().putBoolean("notice_ack", true).apply() } }

    fun available(): List<AiProviderId> = AiProviderId.entries.filter { keyStore.states.value[it]?.hasKey == true }

    data class Credentials(val provider: AiProviderId, val apiKey: String, val model: String)

    fun credentials(preferred: AiProviderId?): Credentials? {
        val avail = available()
        val p = (preferred ?: avail.firstOrNull())?.takeIf { it in avail } ?: return null
        val st = keyStore.states.value[p] ?: return null
        val key = st.apiKey ?: return null
        return Credentials(p, key, st.model).takeIf { st.model.isNotBlank() }
    }
}
