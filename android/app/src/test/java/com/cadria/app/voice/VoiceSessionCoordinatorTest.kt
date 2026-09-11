package com.cadria.app.voice

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSessionCoordinatorTest {
    @Test
    fun manualSpeechReleasesWakeWordBeforeStartingSpeechAndRestoresItAfterwards() = runBlocking {
        val events = mutableListOf<String>()
        val wakeWord = FakeWakeWord(events)
        val speech = FakeSpeech(events)
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)

        coordinator.updateConditions(
            wakeWordEnabled = true,
            activityVisible = true,
            ttsSpeaking = false,
            backgroundOwnsMicrophone = false,
        ).join()
        coordinator.requestSpeech(VoiceActivationSource.MANUAL).join()

        assertEquals(listOf("wake:start", "wake:stop", "speech:start"), events)
        assertFalse(wakeWord.isRunning)

        coordinator.onSpeechTerminated().join()

        assertTrue(wakeWord.isRunning)
        assertEquals("wake:start", events.last())
    }

    @Test
    fun repeatedDetectionDoesNotStartASecondSpeechSession() = runBlocking {
        val events = mutableListOf<String>()
        val wakeWord = FakeWakeWord(events)
        val speech = FakeSpeech(events)
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)

        coordinator.updateConditions(true, true, false, false).join()
        coordinator.requestSpeech(VoiceActivationSource.WAKE_WORD).join()
        coordinator.onSpeechStateChanged(SpeechRecognitionState.LISTENING).join()
        coordinator.requestSpeech(VoiceActivationSource.WAKE_WORD).join()

        assertEquals(1, speech.starts)
        assertEquals(1, wakeWord.stops)
    }

    @Test
    fun disablingWakeWordDuringSpeechPreventsRestoration() = runBlocking {
        val wakeWord = FakeWakeWord(mutableListOf())
        val speech = FakeSpeech(mutableListOf())
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)

        coordinator.updateConditions(true, true, false, false).join()
        coordinator.requestSpeech(VoiceActivationSource.MANUAL).join()
        coordinator.updateConditions(false, true, false, false).join()
        coordinator.onSpeechTerminated().join()

        assertFalse(wakeWord.isRunning)
        assertEquals(1, wakeWord.starts)
    }

    @Test
    fun leavingVisibleLifecycleCancelsSpeechAndDoesNotRestoreWakeWord() = runBlocking {
        val wakeWord = FakeWakeWord(mutableListOf())
        val speech = FakeSpeech(mutableListOf())
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)

        coordinator.updateConditions(true, true, false, false).join()
        coordinator.requestSpeech(VoiceActivationSource.MANUAL).join()
        coordinator.onSpeechStateChanged(SpeechRecognitionState.LISTENING).join()
        coordinator.updateConditions(true, false, false, false).join()

        assertEquals(1, speech.cancels)
        assertFalse(wakeWord.isRunning)
    }

    @Test
    fun repeatedWakeWordTogglesNeverCreateMultipleRunningEngines() = runBlocking {
        val wakeWord = FakeWakeWord(mutableListOf())
        val speech = FakeSpeech(mutableListOf())
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)

        repeat(3) {
            coordinator.updateConditions(true, true, false, false).join()
            coordinator.updateConditions(true, true, false, false).join()
            coordinator.updateConditions(false, true, false, false).join()
        }

        assertFalse(wakeWord.isRunning)
        assertEquals(3, wakeWord.starts)
        assertEquals(3, wakeWord.stops)
    }

    @Test
    fun backgroundMicrophoneOwnershipStopsInAppWakeWord() = runBlocking {
        val wakeWord = FakeWakeWord(mutableListOf())
        val speech = FakeSpeech(mutableListOf())
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)

        coordinator.updateConditions(true, true, false, false).join()
        assertTrue(wakeWord.isRunning)

        coordinator.updateConditions(true, true, false, true).join()

        assertFalse(wakeWord.isRunning)
        assertEquals(1, wakeWord.stops)
    }

    @Test
    fun followUpKeepsWakeWordStoppedAndStartsSecondSpeechOnlyWhenRequested() = runBlocking {
        val events = mutableListOf<String>()
        val states = mutableListOf<VoiceSessionState>()
        val wakeWord = FakeWakeWord(events)
        val speech = FakeSpeech(events)
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech, states::add)

        coordinator.updateConditions(true, true, false, false).join()
        coordinator.requestSpeech(VoiceActivationSource.WAKE_WORD).join()
        coordinator.holdForFollowUp().join()

        assertFalse(wakeWord.isRunning)
        assertEquals(1, speech.starts)
        assertEquals(VoiceSessionState.TTS_SPEAKING, states.last())

        coordinator.requestFollowUpSpeech().join()

        assertFalse(wakeWord.isRunning)
        assertEquals(2, speech.starts)
        assertTrue(states.indexOf(VoiceSessionState.TTS_SPEAKING) < states.indexOf(VoiceSessionState.FOLLOW_UP_LISTENING))
    }

    @Test fun followUpTimeoutCancellationStopsSpeechAndRestoresWakeWord() = runBlocking {
        val wakeWord = FakeWakeWord(mutableListOf())
        val speech = FakeSpeech(mutableListOf())
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)
        coordinator.updateConditions(true, true, false, false).join()
        coordinator.requestSpeech(VoiceActivationSource.WAKE_WORD).join()
        coordinator.holdForFollowUp().join()
        coordinator.requestFollowUpSpeech().join()
        coordinator.cancelActiveSession().join()
        assertEquals(1, speech.cancels)
        assertTrue(wakeWord.isRunning)
    }

    @Test fun sttErrorDuringFollowUpRestoresWakeWord() = runBlocking {
        val wakeWord = FakeWakeWord(mutableListOf())
        val speech = FakeSpeech(mutableListOf())
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)
        coordinator.updateConditions(true, true, false, false).join()
        coordinator.requestSpeech(VoiceActivationSource.WAKE_WORD).join()
        coordinator.holdForFollowUp().join()
        coordinator.requestFollowUpSpeech().join()
        coordinator.onSpeechTerminated().join()
        assertTrue(wakeWord.isRunning)
    }

    @Test
    fun finishingOrCancelingFollowUpRestoresWakeWord() = runBlocking {
        val wakeWord = FakeWakeWord(mutableListOf())
        val speech = FakeSpeech(mutableListOf())
        val coordinator = VoiceSessionCoordinator(this, wakeWord, speech)

        coordinator.updateConditions(true, true, false, false).join()
        coordinator.requestSpeech(VoiceActivationSource.MANUAL).join()
        coordinator.holdForFollowUp().join()
        coordinator.finishFollowUp().join()

        assertTrue(wakeWord.isRunning)
    }

    private class FakeWakeWord(
        private val events: MutableList<String>,
    ) : WakeWordSession {
        override var isRunning = false
        var starts = 0
        var stops = 0

        override suspend fun start() {
            check(!isRunning)
            starts++
            isRunning = true
            events += "wake:start"
        }

        override suspend fun stopAndRelease() {
            if (!isRunning) return
            stops++
            isRunning = false
            events += "wake:stop"
        }
    }

    private class FakeSpeech(
        private val events: MutableList<String>,
    ) : SpeechRecognitionSession {
        var starts = 0
        var cancels = 0

        override fun startListening() {
            starts++
            events += "speech:start"
        }

        override fun cancel() {
            cancels++
            events += "speech:cancel"
        }
    }
}
