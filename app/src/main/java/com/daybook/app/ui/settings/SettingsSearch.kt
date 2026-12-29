package com.daybook.app.ui.settings

/**
 * Plan §9.2: the grouped settings hub and its search. Pure Kotlin (no Compose) so the filter and
 * grouping are covered by JVM tests.
 */
enum class SettingsSection(val title: String, val blurb: String?) {
    ACCOUNT("Account", "Profile, sign-in and sync."),
    PERSONALISE("Appearance & home", "Make Daybook look and behave your way."),
    REMINDERS("Notifications & reminders", "When and how Daybook nudges you."),
    BEAST("Health & workouts", "Beast Mode, health data and hydration."),
    AI("AI", "Summaries, API keys and what the AI can see."),
    DATA("Data & backup", "Export, restore and import."),
    PRIVACY("Privacy & security", "App lock and what shows on screen."),
    ABOUT("Help & about", null)
}

/** Stable ids for hub rows; the screen maps each id to an icon and a click handler. */
object SettingsIds {
    const val APPEARANCE = "appearance"
    const val TODAY = "today"
    const val NOTIFICATIONS = "notifications"
    const val OPEN_BEAST = "open_beast"
    const val BEAST_SETTINGS = "beast_settings"
    const val DATA = "data"
    const val AI_PROVIDERS = "ai_providers"
    const val DAILY_REPORT_AI = "daily_report_ai"
    const val ACCOUNT = "account"
    const val LOCK = "lock"
    const val SIGN_OUT = "sign_out"
    const val ABOUT = "about"
}

data class SettingsEntry(
    val id: String,
    val section: SettingsSection,
    val title: String,
    val subtitle: String?,
    /** Extra words that live on the destination screen (e.g. "font", "quiet hours"). */
    val keywords: List<String> = emptyList()
)

/** Every hub row, in display order. Subtitles that are live come in as parameters. */
fun settingsEntries(
    appearanceSubtitle: String,
    notificationsSubtitle: String,
    accountSubtitle: String,
    lockSubtitle: String
): List<SettingsEntry> = listOf(
    SettingsEntry(
        SettingsIds.APPEARANCE, SettingsSection.PERSONALISE, "Appearance", appearanceSubtitle,
        listOf(
            "theme", "colour", "color", "light", "dark", "system", "font", "corners", "rounded",
            "haptics", "vibration", "motion", "accent", "tabs", "navigation", "bottom bar", "landing", "palette", "style", "beast",
            "blur & transparency", "blur", "transparency", "glass", "frosted", "translucent", "opacity", "reduce transparency"
        )
    ),
    SettingsEntry(
        SettingsIds.TODAY, SettingsSection.PERSONALISE, "Today & habits",
        "Week start, clock, greeting, streaks",
        listOf("calendar", "week", "monday", "sunday", "24-hour", "time format", "greeting", "hide resolved", "streak", "flame")
    ),
    SettingsEntry(
        SettingsIds.NOTIFICATIONS, SettingsSection.REMINDERS, "Reminders & notifications",
        notificationsSubtitle,
        listOf(
            "permissions", "exact alarms", "battery", "quiet hours", "snooze", "batch", "check-in",
            "alerts", "do not disturb", "break", "cooldown", "snooze", "pause"
        )
    ),
    SettingsEntry(
        SettingsIds.OPEN_BEAST, SettingsSection.BEAST, "Open Beast Mode",
        "Jump into workouts, history and health",
        listOf("workout", "gym", "exercise", "routine")
    ),
    SettingsEntry(
        SettingsIds.BEAST_SETTINGS, SettingsSection.BEAST, "Beast Mode settings",
        "Workout defaults, hydration, health data",
        listOf("workout", "weight unit", "rest timer", "hydration", "water", "health connect", "import", "hevy",
            "audit", "library audit", "duplicates", "duplicate exercises", "merge", "fix exercises", "exercise library", "stretch library")
    ),
    SettingsEntry(
        SettingsIds.DATA, SettingsSection.DATA, "Backup & data",
        "Back up or restore your data",
        listOf("export", "import", "json", "restore", "share", "hevy", "csv")
    ),
    SettingsEntry(
        SettingsIds.AI_PROVIDERS, SettingsSection.AI, "AI Providers",
        "API keys for the Daily Report's AI summary",
        listOf("api key", "gemini", "openai", "anthropic", "model", "key")
    ),
    SettingsEntry(
        SettingsIds.DAILY_REPORT_AI, SettingsSection.AI, "Daily Report AI",
        "Custom instructions and what the AI can see",
        listOf("prompt", "instructions", "context", "exclusions", "hidden", "chat", "privacy")
    ),
    SettingsEntry(
        SettingsIds.ACCOUNT, SettingsSection.ACCOUNT, "Account & sync", accountSubtitle,
        listOf("google", "sign in", "cloud", "sync", "email", "delete account")
    ),
    SettingsEntry(
        SettingsIds.LOCK, SettingsSection.PRIVACY, "Privacy & lock", lockSubtitle,
        listOf("pin", "fingerprint", "biometric", "passcode", "app lock", "security", "timeout", "hide names", "lock screen")
    ),
    SettingsEntry(
        SettingsIds.SIGN_OUT, SettingsSection.ACCOUNT, "Sign out",
        "Clears Daybook's data on this device",
        listOf("log out", "logout")
    ),
    SettingsEntry(
        SettingsIds.ABOUT, SettingsSection.ABOUT, "About & help",
        "Version, tour, diagnostics, credits",
        listOf("version", "updates", "tour", "onboarding", "replay", "test flow", "diagnostics", "help", "credits", "crash log", "test notification", "re-arm")
    )
)

/**
 * Case-insensitive search: every whitespace-separated token of [query] must appear in the
 * entry's title, subtitle or one of its keywords. A blank query returns [entries] unchanged.
 */
fun filterSettingsEntries(entries: List<SettingsEntry>, query: String): List<SettingsEntry> {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return entries
    return entries.filter { e ->
        val haystack = buildString {
            append(e.title.lowercase()); append(' ')
            e.subtitle?.let { append(it.lowercase()); append(' ') }
            e.keywords.forEach { append(it.lowercase()); append(' ') }
        }
        tokens.all { haystack.contains(it) }
    }
}

/** Groups [entries] by section, in [SettingsSection] order, dropping empty sections. */
fun groupBySection(entries: List<SettingsEntry>): List<Pair<SettingsSection, List<SettingsEntry>>> =
    SettingsSection.entries.mapNotNull { s ->
        val rows = entries.filter { it.section == s }
        if (rows.isEmpty()) null else s to rows
    }

/** Live Appearance subtitle: the theme's name and style. */
fun appearanceSummary(themeId: String, accentName: String, fontLabel: String): String =
    if (themeId == com.daybook.app.ui.theme.SYSTEM_THEME_ID) "System"
    else com.daybook.app.ui.theme.themeOf(themeId).let { "${it.label} · ${it.style.label}" }
