package com.example.speechpractice;

/**
 * UI-facing state for one recording attempt. It contains observations only;
 * it never turns voice activity into a transcript or a pronunciation score.
 */
final class LiveRecordingFeedback {
    enum RecognitionState { UNAVAILABLE, WAITING, INTERIM, FINAL, NO_RESULT, FAILED, INTERRUPTED }

    static final class Snapshot {
        final boolean microphoneReceiving;
        final boolean voiceActivityDetected;
        final RecognitionState recognitionState;
        final String interimTranscript;
        final String finalTranscript;
        final String recognitionDetail;

        Snapshot(boolean microphoneReceiving, boolean voiceActivityDetected,
                 RecognitionState recognitionState, String interimTranscript,
                 String finalTranscript, String recognitionDetail) {
            this.microphoneReceiving = microphoneReceiving;
            this.voiceActivityDetected = voiceActivityDetected;
            this.recognitionState = recognitionState;
            this.interimTranscript = interimTranscript;
            this.finalTranscript = finalTranscript;
            this.recognitionDetail = recognitionDetail;
        }
    }

    private boolean microphoneReceiving;
    private boolean voiceActivityDetected;
    private RecognitionState recognitionState = RecognitionState.UNAVAILABLE;
    private String interimTranscript = "";
    private String finalTranscript = "";
    private String recognitionDetail = "Recognition is not available for this recording.";

    void start(boolean recognitionAvailable) {
        microphoneReceiving = false;
        voiceActivityDetected = false;
        interimTranscript = "";
        finalTranscript = "";
        recognitionState = recognitionAvailable ? RecognitionState.WAITING : RecognitionState.UNAVAILABLE;
        recognitionDetail = recognitionAvailable
                ? "Waiting for words from the offline recognizer."
                : "Recognition is not available for this recording.";
    }

    void onInputLevel(boolean receiving, boolean voiceDetected) {
        microphoneReceiving = receiving;
        voiceActivityDetected = voiceDetected;
    }

    void onPartial(String transcript) {
        if (transcript == null || transcript.trim().isEmpty()) return;
        interimTranscript = transcript.trim();
        recognitionState = RecognitionState.INTERIM;
        recognitionDetail = "Interim transcription is changing as the recognizer processes audio.";
    }

    void onFinal(String transcript) {
        finalTranscript = transcript == null ? "" : transcript.trim();
        interimTranscript = "";
        recognitionState = finalTranscript.isEmpty() ? RecognitionState.WAITING : RecognitionState.FINAL;
        recognitionDetail = finalTranscript.isEmpty()
                ? "No confident words were returned. Voice activity can still be detected separately."
                : "Final transcription for this recording.";
    }

    void onRecognitionUnavailable(String detail) {
        recognitionState = RecognitionState.UNAVAILABLE;
        recognitionDetail = detail == null || detail.trim().isEmpty()
                ? "Recognition is not available for this recording." : detail;
    }

    void onRecognitionFailure(String detail) {
        recognitionState = RecognitionState.FAILED;
        recognitionDetail = detail == null || detail.trim().isEmpty()
                ? "Recognition failed. Voice activity is still reported separately." : detail;
    }

    void onInterrupted() {
        recognitionState = RecognitionState.INTERRUPTED;
        recognitionDetail = "Recording was interrupted. No final transcription was produced.";
    }

    void onCompletedWithoutTranscript() {
        recognitionState = RecognitionState.NO_RESULT;
        recognitionDetail = "Recording finished, but no confident words were returned. Voice activity is separate.";
    }

    Snapshot snapshot() {
        return new Snapshot(microphoneReceiving, voiceActivityDetected, recognitionState,
                interimTranscript, finalTranscript, recognitionDetail);
    }
}
