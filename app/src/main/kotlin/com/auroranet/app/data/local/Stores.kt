package com.auroranet.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.auroranet.app.core.model.AuroraSettings
import com.auroranet.app.core.optimizer.ProbeBudget
import com.auroranet.app.core.optimizer.ProbeUsage
import com.auroranet.app.core.model.HistoryRecord
import com.auroranet.app.core.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.auroraDataStore: DataStore<Preferences> by preferencesDataStore(name = "aurora_prefs")

class SettingsRepository(context: Context) {

    private val dataStore = context.applicationContext.auroraDataStore

    val settings: Flow<AuroraSettings> = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs -> decode(prefs) }

    suspend fun update(transform: (AuroraSettings) -> AuroraSettings) {
        dataStore.edit { prefs ->
            val next = transform(decode(prefs)).sanitized()
            prefs[Keys.PROBE_PRESET] = next.probePresetId
            prefs[Keys.CUSTOM_HOST] = next.customProbeHost
            prefs[Keys.SAMPLE_COUNT] = next.sampleCount
            prefs[Keys.DNS_HOSTS] = next.dnsHostsRaw
            prefs[Keys.SPEED_DOWNLOAD_URL] = next.speedDownloadUrl
            prefs[Keys.SPEED_UPLOAD_URL] = next.speedUploadUrl
            prefs[Keys.SPEED_MAX_MB] = next.speedMaxMegabytes
            prefs[Keys.SPEED_MAX_SECONDS] = next.speedMaxSeconds
            prefs[Keys.SPEED_CONSENT] = next.speedConsent
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.KEEP_HISTORY] = next.keepHistory
            prefs[Keys.ONBOARDING_SEEN] = next.onboardingSeen
            prefs[Keys.SMART_DNS_HOST] = next.smartDnsHost
            prefs[Keys.SMART_DNS_AUTO] = next.smartDnsAuto
            prefs[Keys.SMART_DNS_AUTO_HOST] = next.smartDnsAutoHost
            prefs[Keys.SMART_DNS_AUTO_SELECTED_AT] = next.smartDnsAutoSelectedAtMillis
            prefs[Keys.DAILY_PROBE_BUDGET_MB] = next.dailyProbeBudgetMb
        }
    }

    private fun decode(prefs: Preferences): AuroraSettings {
        val defaults = AuroraSettings()
        return AuroraSettings(
            probePresetId = prefs[Keys.PROBE_PRESET] ?: defaults.probePresetId,
            customProbeHost = prefs[Keys.CUSTOM_HOST] ?: defaults.customProbeHost,
            sampleCount = prefs[Keys.SAMPLE_COUNT] ?: defaults.sampleCount,
            dnsHostsRaw = prefs[Keys.DNS_HOSTS] ?: defaults.dnsHostsRaw,
            speedDownloadUrl = prefs[Keys.SPEED_DOWNLOAD_URL] ?: defaults.speedDownloadUrl,
            speedUploadUrl = prefs[Keys.SPEED_UPLOAD_URL] ?: defaults.speedUploadUrl,
            speedMaxMegabytes = prefs[Keys.SPEED_MAX_MB] ?: defaults.speedMaxMegabytes,
            speedMaxSeconds = prefs[Keys.SPEED_MAX_SECONDS] ?: defaults.speedMaxSeconds,
            speedConsent = prefs[Keys.SPEED_CONSENT] ?: defaults.speedConsent,
            themeMode = runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: "") }
                .getOrDefault(ThemeMode.SYSTEM),
            keepHistory = prefs[Keys.KEEP_HISTORY] ?: defaults.keepHistory,
            onboardingSeen = prefs[Keys.ONBOARDING_SEEN] ?: defaults.onboardingSeen,
            smartDnsHost = prefs[Keys.SMART_DNS_HOST] ?: defaults.smartDnsHost,
            smartDnsAuto = prefs[Keys.SMART_DNS_AUTO] ?: defaults.smartDnsAuto,
            smartDnsAutoHost = prefs[Keys.SMART_DNS_AUTO_HOST] ?: defaults.smartDnsAutoHost,
            smartDnsAutoSelectedAtMillis = prefs[Keys.SMART_DNS_AUTO_SELECTED_AT] ?: defaults.smartDnsAutoSelectedAtMillis,
            dailyProbeBudgetMb = prefs[Keys.DAILY_PROBE_BUDGET_MB] ?: defaults.dailyProbeBudgetMb,
        ).sanitized()
    }

    private object Keys {
        val PROBE_PRESET = stringPreferencesKey("probe_preset")
        val CUSTOM_HOST = stringPreferencesKey("custom_probe_host")
        val SAMPLE_COUNT = intPreferencesKey("sample_count")
        val DNS_HOSTS = stringPreferencesKey("dns_hosts")
        val SPEED_DOWNLOAD_URL = stringPreferencesKey("speed_download_url")
        val SPEED_UPLOAD_URL = stringPreferencesKey("speed_upload_url")
        val SPEED_MAX_MB = intPreferencesKey("speed_max_mb")
        val SPEED_MAX_SECONDS = intPreferencesKey("speed_max_seconds")
        val SPEED_CONSENT = booleanPreferencesKey("speed_consent")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val KEEP_HISTORY = booleanPreferencesKey("keep_history")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
        val SMART_DNS_HOST = stringPreferencesKey("smart_dns_host")
        val SMART_DNS_AUTO = booleanPreferencesKey("smart_dns_auto")
        val SMART_DNS_AUTO_HOST = stringPreferencesKey("smart_dns_auto_host")
        val SMART_DNS_AUTO_SELECTED_AT = longPreferencesKey("smart_dns_auto_selected_at")
        val DAILY_PROBE_BUDGET_MB = intPreferencesKey("daily_probe_budget_mb")
    }
}

class HistoryRepository(context: Context) {

    private val dataStore = context.applicationContext.auroraDataStore

    val records: Flow<List<HistoryRecord>> = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { HistoryCodec.decode(it[Keys.HISTORY]) }

    suspend fun append(record: HistoryRecord) {
        dataStore.edit { prefs ->
            val existing = HistoryCodec.decode(prefs[Keys.HISTORY])
            val updated = (listOf(record) + existing).take(MAX_RECORDS)
            prefs[Keys.HISTORY] = HistoryCodec.encode(updated)
        }
    }

    suspend fun clear() {
        dataStore.edit { prefs -> prefs.remove(Keys.HISTORY) }
    }

    private object Keys {
        val HISTORY = stringPreferencesKey("history_v1")
    }

    companion object {
        const val MAX_RECORDS = 200
    }
}

/**
 * Counts the probe bytes the app itself has spent today. Android exposes no per-app usage API, so the
 * counter is fed only with byte counts the probes actually measured; it is a guard rail, not a meter.
 */
class ProbeUsageRepository(context: Context) {

    private val dataStore = context.applicationContext.auroraDataStore

    val usage: Flow<ProbeUsage> = dataStore.data
        .catch { emit(androidx.datastore.preferences.core.emptyPreferences()) }
        .map { prefs ->
            ProbeUsage(
                dayKey = prefs[Keys.DAY_KEY] ?: "",
                bytes = prefs[Keys.BYTES] ?: 0L,
            )
        }

    suspend fun record(bytes: Long) {
        if (bytes <= 0) return
        dataStore.edit { prefs ->
            val today = ProbeBudget.todayKey()
            val current = ProbeBudget.normalized(
                ProbeUsage(dayKey = prefs[Keys.DAY_KEY] ?: "", bytes = prefs[Keys.BYTES] ?: 0L),
                today,
            )
            val next = ProbeBudget.record(current, bytes, today)
            prefs[Keys.DAY_KEY] = next.dayKey
            prefs[Keys.BYTES] = next.bytes
        }
    }

    suspend fun reset() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.DAY_KEY)
            prefs.remove(Keys.BYTES)
        }
    }

    private object Keys {
        val DAY_KEY = stringPreferencesKey("probe_usage_day")
        val BYTES = longPreferencesKey("probe_usage_bytes")
    }
}
