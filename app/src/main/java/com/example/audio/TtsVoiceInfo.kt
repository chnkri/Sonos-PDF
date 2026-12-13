package com.example.audio

import android.speech.tts.Voice
import com.example.data.StudioSettings
import java.util.Locale

data class TtsEngineOption(
    val packageName: String,
    val label: String,
    val isGoogleEngine: Boolean
)

data class TtsVoiceOption(
    val name: String,
    val displayName: String,
    val languageCode: String,
    val languageDisplay: String,
    val countryDisplay: String,
    val isNetworkRequired: Boolean,
    val qualityLabel: String,
    val qualityScore: Int
)

object VoiceNameFormatter {

    fun fromAndroidVoice(voice: Voice): TtsVoiceOption {
        val locale = voice.locale ?: Locale.US
        val langDisplay = locale.getDisplayLanguage(Locale.getDefault())
            .replaceFirstChar { it.uppercase() }
            .ifBlank { locale.language.uppercase() }
        val countryDisplay = locale.getDisplayCountry(Locale.getDefault())
            .ifBlank { locale.country.uppercase() }

        val qualityLabel = when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> "Studio HD"
            voice.quality >= Voice.QUALITY_HIGH -> "High"
            voice.quality >= Voice.QUALITY_NORMAL -> "Standard"
            else -> "Compact"
        }

        val friendlyCode = extractFriendlyVoiceCode(voice.name)
        val regionSuffix = if (countryDisplay.isNotBlank()) " ($countryDisplay)" else ""
        val displayName = "$langDisplay$regionSuffix · $friendlyCode"

        return TtsVoiceOption(
            name = voice.name,
            displayName = displayName,
            languageCode = locale.language.lowercase(),
            languageDisplay = langDisplay,
            countryDisplay = countryDisplay,
            isNetworkRequired = voice.isNetworkConnectionRequired,
            qualityLabel = qualityLabel,
            qualityScore = voice.quality
        )
    }

    /**
     * Converts Google TTS voice identifiers like "en-us-x-tpf-local" or "en-gb-x-gba-network"
     * into readable narrator labels like "Voice TPF" or "Voice GBA".
     */
    private fun extractFriendlyVoiceCode(rawName: String): String {
        val parts = rawName.split('-', '_')
        val xIdx = parts.indexOfFirst { it.equals("x", ignoreCase = true) }
        if (xIdx >= 0 && xIdx + 1 < parts.size) {
            val code = parts[xIdx + 1].uppercase()
            return "Narrator $code"
        }
        val cleaned = parts
            .filterNot { it.equals("local", true) || it.equals("network", true) || it.equals("language", true) }
            .lastOrNull()
            ?.uppercase()
            ?.take(10)
            ?: "Default"
        return "Voice $cleaned"
    }

    fun isGoogleEngine(packageName: String): Boolean =
        packageName.equals(StudioSettings.GOOGLE_TTS_PACKAGE, ignoreCase = true) ||
            packageName.contains("google", ignoreCase = true)
}
