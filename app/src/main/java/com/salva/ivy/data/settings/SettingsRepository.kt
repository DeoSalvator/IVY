package com.salva.ivy.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "ivy_settings")

data class ClassificationThresholds(
    val highConfidence: Float = 0.65f,
    val mediumConfidence: Float = 0.35f
)

/** MEDIUM-confidence messages: what should IVY do? Spec calls this "configurable behavior". */
enum class MediumConfidenceBehavior { QUIET_NOTIFICATION, SOFT_ALERT, FULL_ALERT }

data class IvySettings(
    val workAlertsEnabled: Boolean = true,
    val voiceAlertsEnabled: Boolean = true,
    val workWordRepeatCount: Int = 2,
    val includeSenderName: Boolean = true,
    val includeDate: Boolean = true,
    val includeTime: Boolean = true,
    val includeLocation: Boolean = true,
    val includeDescription: Boolean = true,
    val mediumConfidenceBehavior: MediumConfidenceBehavior = MediumConfidenceBehavior.SOFT_ALERT,
    val thresholds: ClassificationThresholds = ClassificationThresholds(),
    val alertVolumePercent: Int = 90,
    val alertRepeatIntervalSeconds: Int = 20,
    val alertMaxRepeats: Int = 5,
    val useDndPolicyAccess: Boolean = true,
    val onboardingComplete: Boolean = false,
    /** FOMO: people whose every text alerts (comma-separated names or numbers). */
    val watchNames: String = "Shawn Hayes",
    /** FOMO: email a copy of each alert to the owner's inbox. */
    val emailCopies: Boolean = true,
    val replyYes: String = "I'm available",
    val replyNo: String = "Sorry, I can't make that one.",
    /** Say "new work opportunity from X" without reading message details aloud or on the lock screen. */
    val privacyMode: Boolean = false,
    /** Hours after saying yes before reminding you that no confirmation came (0 = off). */
    val followUpHours: Int = 3,
    /** Minutes before a confirmed shift to remind you (0 = off). */
    val reminderLeadMinutes: Int = 120,
    /** Default hourly rate in dollars (0 = not tracked). */
    val defaultRate: Float = 0f,
    /** Urgent people: maximum minutes an unanswered alarm keeps ringing. */
    val persistentMinutes: Int = 10,
    /** Alert only for watched people; ignore every other message (default). */
    val onlyWatched: Boolean = true
) {
    fun watchList(): List<String> = watchNames.split(',', ';', '\n').map { it.trim() }.filter { it.length >= 3 }

    /** True when the conversation or sender matches someone on the watch list (by name or by number). */
    fun isWatched(vararg ids: String?): Boolean {
        val list = watchList(); if (list.isEmpty()) return false
        return ids.filterNotNull().any { id ->
            val idL = id.lowercase(); val idDigits = id.filter { it.isDigit() }.takeLast(10)
            list.any { w ->
                val wDigits = w.filter { it.isDigit() }
                if (wDigits.length >= 7) idDigits.isNotEmpty() && idDigits.endsWith(wDigits.takeLast(10))
                else idL.contains(w.lowercase())
            }
        }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val WORK_ALERTS_ENABLED = booleanPreferencesKey("work_alerts_enabled")
        val VOICE_ALERTS_ENABLED = booleanPreferencesKey("voice_alerts_enabled")
        val WORK_WORD_REPEAT_COUNT = intPreferencesKey("work_word_repeat_count")
        val INCLUDE_SENDER = booleanPreferencesKey("include_sender")
        val INCLUDE_DATE = booleanPreferencesKey("include_date")
        val INCLUDE_TIME = booleanPreferencesKey("include_time")
        val INCLUDE_LOCATION = booleanPreferencesKey("include_location")
        val INCLUDE_DESCRIPTION = booleanPreferencesKey("include_description")
        val MEDIUM_BEHAVIOR = intPreferencesKey("medium_behavior")
        val HIGH_THRESHOLD = floatPreferencesKey("high_threshold")
        val MEDIUM_THRESHOLD = floatPreferencesKey("medium_threshold")
        val ALERT_VOLUME = intPreferencesKey("alert_volume")
        val REPEAT_INTERVAL_SECONDS = intPreferencesKey("repeat_interval_seconds")
        val MAX_REPEATS = intPreferencesKey("max_repeats")
        val USE_DND_POLICY = booleanPreferencesKey("use_dnd_policy")
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboarding_complete")
        val WATCH_NAMES = stringPreferencesKey("watch_names")
        val EMAIL_COPIES = booleanPreferencesKey("email_copies")
        val REPLY_YES = stringPreferencesKey("reply_yes")
        val REPLY_NO = stringPreferencesKey("reply_no")
        val PRIVACY = booleanPreferencesKey("privacy_mode")
        val FOLLOW_UP = intPreferencesKey("follow_up_hours")
        val REMINDER = intPreferencesKey("reminder_lead_minutes")
        val RATE = floatPreferencesKey("default_rate")
        val PERSIST = intPreferencesKey("persistent_minutes")
        val ONLY_WATCHED = booleanPreferencesKey("only_watched")
    }

    val settingsFlow: Flow<IvySettings> = context.dataStore.data.map { p ->
        IvySettings(
            workAlertsEnabled = p[Keys.WORK_ALERTS_ENABLED] ?: true,
            voiceAlertsEnabled = p[Keys.VOICE_ALERTS_ENABLED] ?: true,
            workWordRepeatCount = p[Keys.WORK_WORD_REPEAT_COUNT] ?: 2,
            includeSenderName = p[Keys.INCLUDE_SENDER] ?: true,
            includeDate = p[Keys.INCLUDE_DATE] ?: true,
            includeTime = p[Keys.INCLUDE_TIME] ?: true,
            includeLocation = p[Keys.INCLUDE_LOCATION] ?: true,
            includeDescription = p[Keys.INCLUDE_DESCRIPTION] ?: true,
            mediumConfidenceBehavior = MediumConfidenceBehavior.entries.getOrElse(
                p[Keys.MEDIUM_BEHAVIOR] ?: 2
            ) { MediumConfidenceBehavior.SOFT_ALERT },
            thresholds = ClassificationThresholds(
                highConfidence = p[Keys.HIGH_THRESHOLD] ?: 0.65f,
                mediumConfidence = p[Keys.MEDIUM_THRESHOLD] ?: 0.35f
            ),
            alertVolumePercent = p[Keys.ALERT_VOLUME] ?: 90,
            alertRepeatIntervalSeconds = p[Keys.REPEAT_INTERVAL_SECONDS] ?: 20,
            alertMaxRepeats = p[Keys.MAX_REPEATS] ?: 5,
            useDndPolicyAccess = p[Keys.USE_DND_POLICY] ?: true,
            onboardingComplete = p[Keys.ONBOARDING_COMPLETE] ?: false,
            watchNames = p[Keys.WATCH_NAMES] ?: "Shawn Hayes",
            emailCopies = p[Keys.EMAIL_COPIES] ?: true,
            replyYes = p[Keys.REPLY_YES] ?: "I'm available",
            replyNo = p[Keys.REPLY_NO] ?: "Sorry, I can't make that one.",
            privacyMode = p[Keys.PRIVACY] ?: false,
            followUpHours = p[Keys.FOLLOW_UP] ?: 3,
            reminderLeadMinutes = p[Keys.REMINDER] ?: 120,
            defaultRate = p[Keys.RATE] ?: 0f,
            persistentMinutes = p[Keys.PERSIST] ?: 10,
            onlyWatched = p[Keys.ONLY_WATCHED] ?: true
        )
    }

    suspend fun setWorkAlertsEnabled(enabled: Boolean) = edit(Keys.WORK_ALERTS_ENABLED, enabled)
    suspend fun setVoiceAlertsEnabled(enabled: Boolean) = edit(Keys.VOICE_ALERTS_ENABLED, enabled)
    suspend fun setWorkWordRepeatCount(count: Int) = edit(Keys.WORK_WORD_REPEAT_COUNT, count.coerceIn(1, 3))
    suspend fun setIncludeSenderName(v: Boolean) = edit(Keys.INCLUDE_SENDER, v)
    suspend fun setIncludeDate(v: Boolean) = edit(Keys.INCLUDE_DATE, v)
    suspend fun setIncludeTime(v: Boolean) = edit(Keys.INCLUDE_TIME, v)
    suspend fun setIncludeLocation(v: Boolean) = edit(Keys.INCLUDE_LOCATION, v)
    suspend fun setIncludeDescription(v: Boolean) = edit(Keys.INCLUDE_DESCRIPTION, v)
    suspend fun setMediumConfidenceBehavior(b: MediumConfidenceBehavior) = edit(Keys.MEDIUM_BEHAVIOR, b.ordinal)
    suspend fun setHighThreshold(v: Float) = edit(Keys.HIGH_THRESHOLD, v.coerceIn(0f, 1f))
    suspend fun setMediumThreshold(v: Float) = edit(Keys.MEDIUM_THRESHOLD, v.coerceIn(0f, 1f))
    suspend fun setAlertVolumePercent(v: Int) = edit(Keys.ALERT_VOLUME, v.coerceIn(0, 100))
    suspend fun setAlertRepeatIntervalSeconds(v: Int) = edit(Keys.REPEAT_INTERVAL_SECONDS, v.coerceIn(5, 120))
    suspend fun setAlertMaxRepeats(v: Int) = edit(Keys.MAX_REPEATS, v.coerceIn(1, 20))
    suspend fun setUseDndPolicyAccess(v: Boolean) = edit(Keys.USE_DND_POLICY, v)
    suspend fun setOnboardingComplete(v: Boolean) = edit(Keys.ONBOARDING_COMPLETE, v)
    suspend fun setWatchNames(v: String) = edit(Keys.WATCH_NAMES, v.take(500))
    suspend fun setEmailCopies(v: Boolean) = edit(Keys.EMAIL_COPIES, v)
    suspend fun setReplyYes(v: String) = edit(Keys.REPLY_YES, v.take(300))
    suspend fun setReplyNo(v: String) = edit(Keys.REPLY_NO, v.take(300))
    suspend fun setPrivacyMode(v: Boolean) = edit(Keys.PRIVACY, v)
    suspend fun setFollowUpHours(v: Int) = edit(Keys.FOLLOW_UP, v.coerceIn(0, 48))
    suspend fun setReminderLeadMinutes(v: Int) = edit(Keys.REMINDER, v.coerceIn(0, 24 * 60))
    suspend fun setDefaultRate(v: Float) = edit(Keys.RATE, v.coerceIn(0f, 1000f))
    suspend fun setPersistentMinutes(v: Int) = edit(Keys.PERSIST, v.coerceIn(1, 60))
    suspend fun setOnlyWatched(v: Boolean) = edit(Keys.ONLY_WATCHED, v)

    private suspend fun <T> edit(key: androidx.datastore.preferences.core.Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
