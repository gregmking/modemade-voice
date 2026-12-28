package com.gregmking.modemade.voice

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class SettingsTest {
    @Test fun vocabularyIsValidatedAndStoredPrivately() {
        val settings = Settings(RuntimeEnvironment.getApplication())
        val terms = SpeechOptions.parse(" Sooner Said \n\nKotlin\nKotlin")!!
        assertEquals(listOf("Sooner Said", "Kotlin"), terms)
        assertEquals(null, SpeechOptions.parse("x".repeat(129)))
        assertEquals(null, SpeechOptions.parse((0..1000).joinToString("\n")))
        assertEquals(true, settings.saveVocabulary(terms))
        assertEquals(terms, settings.vocabulary())
        settings.saveVocabulary(emptyList())
        assertEquals(emptyList<String>(), settings.vocabulary())
    }

    @Test fun anUnreadableKeyIsSavedButNotUsable() {
        val app = RuntimeEnvironment.getApplication()
        val settings = Settings(app).apply { geminiKey = "sample" }
        app.getSharedPreferences("dictation", 0).edit().putString("gemini_key", "AAAA").commit()
        assertEquals(true, settings.hasKey)
        assertEquals("", settings.geminiKey)
        settings.geminiKey = "other"
        assertEquals("other", settings.geminiKey)
    }

    @Test fun keyCanBeReplacedAndRemoved() {
        val app = RuntimeEnvironment.getApplication()
        val settings = Settings(app)
        settings.geminiKey = "  sample  "
        assertEquals("sample", Settings(app).geminiKey)
        settings.geminiKey = "other"
        assertEquals("other", Settings(app).geminiKey)
        settings.geminiKey = ""
        assertEquals("", Settings(app).geminiKey)
    }
}
