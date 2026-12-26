package com.example.speechpractice;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class LiveRecordingFeedbackTest {
    @Test
    public void partialTranscriptionUpdatesLiveTextWithoutCreatingFinalText() {
        LiveRecordingFeedback feedback = new LiveRecordingFeedback();
        feedback.start(true);
        feedback.onInputLevel(true, true);
        feedback.onPartial("hello wor");

        LiveRecordingFeedback.Snapshot snapshot = feedback.snapshot();
        assertTrue(snapshot.microphoneReceiving);
        assertTrue(snapshot.voiceActivityDetected);
        assertEquals(LiveRecordingFeedback.RecognitionState.INTERIM, snapshot.recognitionState);
        assertEquals("hello wor", snapshot.interimTranscript);
        assertEquals("", snapshot.finalTranscript);
    }

    @Test
    public void interruptionDoesNotInventFinalTranscription() {
        LiveRecordingFeedback feedback = new LiveRecordingFeedback();
        feedback.start(true);
        feedback.onPartial("hello");
        feedback.onInterrupted();

        LiveRecordingFeedback.Snapshot snapshot = feedback.snapshot();
        assertEquals(LiveRecordingFeedback.RecognitionState.INTERRUPTED, snapshot.recognitionState);
        assertEquals("", snapshot.finalTranscript);
    }

    @Test
    public void recognitionFailureRemainsSeparateFromVoiceActivity() {
        LiveRecordingFeedback feedback = new LiveRecordingFeedback();
        feedback.start(true);
        feedback.onInputLevel(true, true);
        feedback.onRecognitionFailure("Recognizer failed.");

        LiveRecordingFeedback.Snapshot snapshot = feedback.snapshot();
        assertTrue(snapshot.microphoneReceiving);
        assertTrue(snapshot.voiceActivityDetected);
        assertEquals(LiveRecordingFeedback.RecognitionState.FAILED, snapshot.recognitionState);
        assertEquals("", snapshot.finalTranscript);
        assertEquals("Recognizer failed.", snapshot.recognitionDetail);
    }
}
