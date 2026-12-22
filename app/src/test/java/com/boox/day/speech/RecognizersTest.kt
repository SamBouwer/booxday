package com.boox.day.speech

import android.content.ComponentName
import com.boox.day.speech.Recognizers.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which speech recognizer BooxDay may use (Dec 2026: Home Assistant's Assist crashed voice input). */
@RunWith(RobolectricTestRunner::class)
class RecognizersTest {

    private val assist = Candidate(
        "io.homeassistant.companion.android", "io.homeassistant.companion.android.assist.service.AssistRecognitionService",
        exported = true, permission = "android.permission.BIND_VOICE_INTERACTION"
    )
    private val google = Candidate("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.serviceapi.GoogleRecognitionService", true, null)
    private val other = Candidate("org.example.speech", "org.example.speech.Service", true, null)

    @Test
    fun `a recognizer guarded by a permission BooxDay lacks is never used`() {
        assertNull(Recognizers.choose(listOf(assist)) { false })
        assertNull(Recognizers.choose(listOf(other.copy(exported = false))) { true })
    }

    @Test
    fun `Google's recognizer comes first, then any other BooxDay may bind to`() {
        assertEquals(ComponentName(google.packageName, google.className), Recognizers.choose(listOf(assist, other, google)) { false })
        assertEquals(ComponentName(other.packageName, other.className), Recognizers.choose(listOf(assist, other)) { false })
    }
}
