package com.cadria.app.ui.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureHelpCatalogTest {
    private val features = FeatureHelpCatalog.features

    @Test fun `every visible feature has exactly five non-empty examples`() {
        features.forEach { feature ->
            assertEquals("${feature.title} debe tener exactamente 5 ejemplos", 5, feature.examples.size)
            assertTrue("${feature.title} contiene un ejemplo vacío", feature.examples.all { it.isNotBlank() })
        }
    }

    @Test fun `feature ids are unique`() {
        assertEquals(features.size, features.map { it.id }.distinct().size)
    }

    @Test fun `catalog covers every feature rendered on the functions screen`() {
        assertEquals(setOf("whatsapp", "calls", "youtube_music", "media_controls", "reminders", "scheduled_actions", "smart_replies", "routines", "alarms", "timers", "calendar", "web_search", "conversation", "contextual_memory", "gmail", "flashlight", "volume", "battery", "apps", "device_status", "navigation"), features.map { it.id }.toSet())
    }
}
