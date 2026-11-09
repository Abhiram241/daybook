package com.daybook.app.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plain prefs file `privacy_prefs` (SEC-007 / F-027). Deliberately NOT the encrypted AiKeyStore
 * (a Keystore fallback would reset consent) and NOT in the backup include-list, so a restored
 * phone asks again.
 */
@Singleton
class PrivacyPrefs @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs get() = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var aiConsentAccepted: Boolean
        get() = prefs.getBoolean(KEY_AI_CONSENT, false)
        set(v) { prefs.edit().putBoolean(KEY_AI_CONSENT, v).apply() }

    /** Set when the Settings "Fix" button has already shown the system notification dialog once. */
    var notifPermissionRequested: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_ASKED, false)
        set(v) { prefs.edit().putBoolean(KEY_NOTIF_ASKED, v).apply() }

    var hideNamesOnLockScreen: Boolean
        get() = readHideNamesOnLockScreen(context)
        set(v) { prefs.edit().putBoolean(KEY_HIDE_NAMES, v).apply() }

    companion object {
        const val FILE = "privacy_prefs"
        private const val KEY_AI_CONSENT = "aiConsentAccepted"
        private const val KEY_NOTIF_ASKED = "notifPermissionRequested"
        private const val KEY_HIDE_NAMES = "hideNamesOnLockScreen"

        /** Static read for code without DI (NotificationUtils). Default ON (owner decision D3). */
        fun readHideNamesOnLockScreen(context: Context): Boolean =
            runCatching { context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_HIDE_NAMES, true) }
                .getOrDefault(true)
    }
}
