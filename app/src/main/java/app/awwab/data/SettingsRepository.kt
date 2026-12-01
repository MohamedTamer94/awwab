package app.awwab.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/** All user settings, stored only on this phone (sitr). */
class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val GENDER = stringPreferencesKey("gender")
        val LETTER = stringPreferencesKey("letter_to_self")
        val COOLING_OFF_HOURS = intPreferencesKey("cooling_off_hours")
        val REMINDERS_ON = booleanPreferencesKey("reminders_on")
        val MORNING = intPreferencesKey("morning_minute")
        val NIGHT = intPreferencesKey("night_minute")
        val SLEEP_ON = booleanPreferencesKey("sleep_on")
        val SLEEP_START = intPreferencesKey("sleep_start")
        val SLEEP_END = intPreferencesKey("sleep_end")
        val RISKY = stringSetPreferencesKey("risky_apps")
        val BED = booleanPreferencesKey("bed_detect")
        val PARTNER_NAME = stringPreferencesKey("partner_name")
        val PARTNER_PHONE = stringPreferencesKey("partner_phone")
        val ONBOARDING_STEP = stringPreferencesKey("onboarding_step")
    }

    val settings: Flow<UserSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            UserSettings(
                onboardingDone = p[Keys.ONBOARDING_DONE] ?: false,
                gender = p[Keys.GENDER]?.let { runCatching { Gender.valueOf(it) }.getOrNull() } ?: Gender.MALE,
                letterToSelf = p[Keys.LETTER] ?: "",
                coolingOffHours = p[Keys.COOLING_OFF_HOURS] ?: CoolingOff.DEFAULT_HOURS,
                remindersOn = p[Keys.REMINDERS_ON] ?: true,
                morningMinute = p[Keys.MORNING] ?: (7 * 60),
                nightMinute = p[Keys.NIGHT] ?: (22 * 60),
                sleepModeOn = p[Keys.SLEEP_ON] ?: false,
                sleepStart = p[Keys.SLEEP_START] ?: (23 * 60),
                sleepEnd = p[Keys.SLEEP_END] ?: (6 * 60),
                riskyApps = p[Keys.RISKY].orEmpty(),
                bedDetectOn = p[Keys.BED] ?: false,
                partnerName = p[Keys.PARTNER_NAME] ?: "",
                partnerPhone = p[Keys.PARTNER_PHONE] ?: "",
                onboardingStep = p[Keys.ONBOARDING_STEP],
            )
        }

    /** Saves everything chosen during onboarding in one write. */
    suspend fun completeOnboarding(gender: Gender, letter: String, coolingOffHours: Int) {
        require(coolingOffHours in CoolingOff.OPTIONS_HOURS) { "Unsupported cooling-off: $coolingOffHours" }
        dataStore.edit { p ->
            p[Keys.GENDER] = gender.name
            p[Keys.LETTER] = letter.trim()
            p[Keys.COOLING_OFF_HOURS] = coolingOffHours
            p[Keys.ONBOARDING_DONE] = true
            p.remove(Keys.ONBOARDING_STEP)
        }
    }

    /** Remembers where onboarding stopped, so a trip to system settings or a killed process resumes there. */
    suspend fun setOnboardingStep(key: String) {
        dataStore.edit { it[Keys.ONBOARDING_STEP] = key }
    }

    /**
     * The first cooling-off choice, saved the moment it is made (before protection is switched on).
     * Unlike [requestCoolingOff] it may also shorten, because nothing is protected yet and the person is still choosing.
     */
    suspend fun setInitialCoolingOff(hours: Int) {
        require(hours in CoolingOff.OPTIONS_HOURS) { "Unsupported cooling-off: $hours" }
        dataStore.edit { p ->
            if (p[Keys.ONBOARDING_DONE] != true) p[Keys.COOLING_OFF_HOURS] = hours
        }
    }

    suspend fun setGender(gender: Gender) {
        dataStore.edit { it[Keys.GENDER] = gender.name }
    }

    suspend fun setLetter(letter: String) {
        dataStore.edit { it[Keys.LETTER] = letter.trim() }
    }

    /** Only ever lengthens the wait; see [CoolingOff.resolveChange]. */
    suspend fun requestCoolingOff(hours: Int) {
        dataStore.edit { p ->
            val current = p[Keys.COOLING_OFF_HOURS] ?: CoolingOff.DEFAULT_HOURS
            p[Keys.COOLING_OFF_HOURS] = CoolingOff.resolveChange(current, hours)
        }
    }

    suspend fun setReminders(on: Boolean, morning: Int, night: Int) {
        dataStore.edit { it[Keys.REMINDERS_ON] = on; it[Keys.MORNING] = morning; it[Keys.NIGHT] = night }
    }

    /**
     * Sleep mode settings. Weakening them (off, shorter window, fewer risky apps) is refused while
     * the window is active, so it can't be undone in the very moment it exists for.
     * Returns false when refused.
     */
    suspend fun setSleepMode(on: Boolean, start: Int, end: Int, risky: Set<String>, nowMinute: Int): Boolean {
        var ok = true
        dataStore.edit { p ->
            val curOn = p[Keys.SLEEP_ON] ?: false
            val curStart = p[Keys.SLEEP_START] ?: (23 * 60)
            val curEnd = p[Keys.SLEEP_END] ?: (6 * 60)
            val curRisky = p[Keys.RISKY].orEmpty()
            val active = curOn && SleepWindow.contains(curStart, curEnd, nowMinute)
            val weakens = (curOn && !on) || start != curStart || end != curEnd || !risky.containsAll(curRisky)
            if (active && weakens) { ok = false; return@edit }
            p[Keys.SLEEP_ON] = on; p[Keys.SLEEP_START] = start; p[Keys.SLEEP_END] = end; p[Keys.RISKY] = risky
        }
        return ok
    }

    suspend fun setPartner(name: String, phone: String) {
        dataStore.edit { it[Keys.PARTNER_NAME] = name.trim(); it[Keys.PARTNER_PHONE] = phone.trim() }
    }

    /**
     * In-bed detection. Turning it off is refused in the late hours (9 pm–5 am or the sleep window), so it can't
     * be undone in the moment it exists for. Returns false when refused.
     */
    suspend fun setBedDetect(on: Boolean, nowMinute: Int): Boolean {
        var ok = true
        dataStore.edit { p ->
            val cur = p[Keys.BED] ?: false
            val s = UserSettings(
                sleepModeOn = p[Keys.SLEEP_ON] ?: false,
                sleepStart = p[Keys.SLEEP_START] ?: (23 * 60),
                sleepEnd = p[Keys.SLEEP_END] ?: (6 * 60),
            )
            if (cur && !on && app.awwab.sleep.BedDetector.late(nowMinute, s)) { ok = false; return@edit }
            p[Keys.BED] = on
        }
        return ok
    }

    /** Debug builds only: wipes settings so onboarding can be tested again. */
    suspend fun resetForDevelopment() {
        dataStore.edit { it.clear() }
    }
}
