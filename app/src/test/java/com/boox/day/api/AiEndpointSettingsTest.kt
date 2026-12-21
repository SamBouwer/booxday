package com.boox.day.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The user's own OpenAI-compatible endpoint (Dec 2026): its address and the model per job. */
class AiEndpointSettingsTest {

    @Test
    fun `the chat address from a base URL as users copy it`() {
        val expected = "https://api.openai.com/v1/chat/completions"
        assertEquals(expected, AiEndpointSettings.chatUrl("https://api.openai.com/v1"))
        assertEquals(expected, AiEndpointSettings.chatUrl(" https://api.openai.com/v1/ "))
        assertEquals(expected, AiEndpointSettings.chatUrl("https://api.openai.com/v1/chat/completions"))
    }

    @Test
    fun `only https addresses`() {
        assertNull(AiEndpointSettings.chatUrl("http://192.168.1.5:11434/v1"))
        assertNull(AiEndpointSettings.chatUrl("api.openai.com/v1"))
        assertNull(AiEndpointSettings.chatUrl("https://"))
        assertNull(AiEndpointSettings.chatUrl("https://my host/v1"))
        assertNull(AiEndpointSettings.chatUrl(""))
    }

    @Test
    fun `a job's own model, else the one for every job`() {
        val settings = AiEndpointSettings(model = " gpt-x ", jobModels = mapOf(AiJob.VOICE to "audio-model", AiJob.WRITING to " "))
        assertEquals("audio-model", settings.modelFor(AiJob.VOICE))
        assertEquals("gpt-x", settings.modelFor(AiJob.WRITING))
        assertEquals("gpt-x", settings.modelFor(AiJob.PLANNING))
    }

    @Test
    fun `ready with an address and a model, a key is optional`() {
        assertTrue(AiEndpointSettings(AiProvider.CUSTOM, "https://example.com/v1", "m").customReady)
        assertFalse(AiEndpointSettings(AiProvider.CUSTOM, "https://example.com/v1", "").customReady)
        assertFalse(AiEndpointSettings(AiProvider.CUSTOM, "http://example.com/v1", "m").customReady)
    }

    @Test
    fun `the endpoint model has the job's abilities and no reasoning level`() {
        val model = ModelConfigProvider.endpointModel(AiJob.HANDWRITING, AiEndpointSettings(model = "vendor/vision-1"))
        assertEquals("vendor/vision-1", model.id)
        assertEquals("vision-1", model.displayName)
        assertEquals(AiJob.HANDWRITING.capabilities, model.capabilities)
        assertNull(model.reasoning)
        assertFalse(model.userChoice)
    }
}
