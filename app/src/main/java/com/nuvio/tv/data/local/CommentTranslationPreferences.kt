package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.LocaleCache
import com.nuvio.tv.core.profile.ProfileManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-profile preferences for Trakt comment translation.
 *
 * Defaults:
 * - [sourceLanguage]: [SOURCE_AUTO] (automatic source language detection)
 * - [targetLanguage]: [TARGET_APP_DEFAULT] (follows Nuvio's active app/system language)
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class CommentTranslationPreferences @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "comment_translation_settings"
        const val SOURCE_AUTO = "auto"
        const val TARGET_APP_DEFAULT = "app"
    }

    private val sourceLanguageKey = stringPreferencesKey("source_language")
    private val targetLanguageKey = stringPreferencesKey("target_language")

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    val sourceLanguage: Flow<String> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            prefs[sourceLanguageKey]?.takeIf { it.isNotBlank() } ?: SOURCE_AUTO
        }
    }

    val targetLanguage: Flow<String> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, FEATURE).data.map { prefs ->
            prefs[targetLanguageKey]?.takeIf { it.isNotBlank() } ?: TARGET_APP_DEFAULT
        }
    }

    suspend fun setSourceLanguage(code: String) {
        val normalized = if (code.equals(SOURCE_AUTO, ignoreCase = true) || code.isBlank()) {
            SOURCE_AUTO
        } else {
            CommentTranslationLanguages.normalizeLanguageCode(code).ifBlank { SOURCE_AUTO }
        }
        store().edit { prefs ->
            prefs[sourceLanguageKey] = normalized
        }
    }

    suspend fun setTargetLanguage(code: String) {
        val normalized = if (code.equals(TARGET_APP_DEFAULT, ignoreCase = true) || code.isBlank()) {
            TARGET_APP_DEFAULT
        } else {
            CommentTranslationLanguages.normalizeLanguageCode(code).ifBlank { TARGET_APP_DEFAULT }
        }
        store().edit { prefs ->
            prefs[targetLanguageKey] = normalized
        }
    }
}

/**
 * Language resolution and normalization helpers shared by translation service,
 * detail screen ViewModel, and tracking settings.
 */
object CommentTranslationLanguages {
    val SUPPORTED_CODES: List<String> = listOf(
        "en", "tr", "de", "fr", "es", "it", "pt", "ru", "ar", "ja", "ko",
        "zh-CN", "zh-TW", "nl", "pl", "uk", "sv", "da", "no", "cs", "hu",
        "el", "ro", "bg", "hr", "sk", "sl", "sr", "sq", "bs", "lt", "hi",
        "bn", "ta", "vi", "id", "he"
    )

    fun normalizeLanguageCode(rawTag: String): String {
        val cleaned = rawTag.trim().replace('_', '-')
        if (cleaned.isEmpty() || cleaned.equals("und", ignoreCase = true)) return ""
        if (cleaned.equals(CommentTranslationPreferences.SOURCE_AUTO, ignoreCase = true)) {
            return CommentTranslationPreferences.SOURCE_AUTO
        }

        val lower = cleaned.lowercase(Locale.ROOT)
        return when {
            lower == "in" || lower.startsWith("in-") -> "id"
            lower == "iw" || lower.startsWith("iw-") -> "he"
            lower == "zh-tw" || lower == "zh-hant" || lower == "zh-hk" || lower == "zh-mo" -> "zh-TW"
            lower == "zh" || lower == "zh-cn" || lower == "zh-hans" || lower == "zh-sg" -> "zh-CN"
            lower == "nb" || lower.startsWith("nb-") || lower == "nn" || lower.startsWith("nn-") -> "no"
            else -> lower.substringBefore('-')
        }
    }

    fun resolveSourceLanguage(storedSource: String): String {
        if (storedSource.isBlank() || storedSource.equals(CommentTranslationPreferences.SOURCE_AUTO, ignoreCase = true)) {
            return CommentTranslationPreferences.SOURCE_AUTO
        }
        return normalizeLanguageCode(storedSource).ifBlank { CommentTranslationPreferences.SOURCE_AUTO }
    }

    fun resolveTargetLanguage(
        storedTarget: String,
        appLocaleTag: String = LocaleCache.localeTag,
        systemLocale: Locale = Locale.getDefault()
    ): String {
        if (storedTarget.isNotBlank() && !storedTarget.equals(CommentTranslationPreferences.TARGET_APP_DEFAULT, ignoreCase = true)) {
            return normalizeLanguageCode(storedTarget).ifBlank { "en" }
        }
        val explicitAppLocale = appLocaleTag.takeIf { it.isNotBlank() && it != LocaleCache.UNSET }
        val candidate = explicitAppLocale ?: systemLocale.toLanguageTag()
        return normalizeLanguageCode(candidate).ifBlank { "en" }
    }

    fun displayName(code: String, displayLocale: Locale = Locale.getDefault()): String {
        val normalized = normalizeLanguageCode(code)
        val locale = Locale.forLanguageTag(normalized)
        val name = locale.getDisplayName(displayLocale).trim()
        if (name.isEmpty() || name.equals(normalized, ignoreCase = true)) {
            return normalized.uppercase(Locale.ROOT)
        }
        return name.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(displayLocale) else ch.toString()
        }
    }

    fun supportedOptions(displayLocale: Locale = Locale.getDefault()): List<Pair<String, String>> {
        return SUPPORTED_CODES
            .map { code -> code to displayName(code, displayLocale) }
            .sortedBy { (_, label) -> label.lowercase(displayLocale) }
    }
}
