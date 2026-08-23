package com.cadria.app.assistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantFollowUpPolicyTest {
    @Test
    fun `foreground listens only with voice enabled and visible activity`() {
        assertTrue(AssistantFollowUpPolicy.inForeground(true, true, true))
        assertFalse(AssistantFollowUpPolicy.inForeground(true, false, true))
        assertFalse(AssistantFollowUpPolicy.inForeground(true, true, false))
    }

    @Test
    fun `background listens only while service mode owns the turn`() {
        assertTrue(AssistantFollowUpPolicy.inBackground(true, true, false))
        assertFalse(AssistantFollowUpPolicy.inBackground(true, true, true))
        assertFalse(AssistantFollowUpPolicy.inBackground(true, false, false))
        assertFalse(AssistantFollowUpPolicy.inBackground(false, true, false))
    }
}
