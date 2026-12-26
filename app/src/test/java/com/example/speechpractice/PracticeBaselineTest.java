package com.example.speechpractice;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PracticeBaselineTest {
    private static final PracticeAudioConfiguration CONFIGURATION =
            PracticeAudioConfiguration.observed(16000, "BUILT_IN_MIC", "audio-measurement-v2");

    @Test
    public void fewerThanThreeGoodEarlierAttemptsRemainNotEnoughData() {
        List<PracticeSession> sessions = Arrays.asList(
                session("one", 10.0, CONFIGURATION),
                session("two", 11.0, CONFIGURATION));

        assertTrue(PracticeBaselineSummary.fromSessions(
                PracticeExerciseType.SUSTAINED_VOWEL, CONFIGURATION, sessions, 100L).isEmpty());
        assertEquals("Personal baseline: There's not enough data to figure out your personal baseline. Please complete 1 more attempt. (2 of 3). Measurement: microphone level (RMS dBFS).",
                PracticeBaselineSummary.notEnoughData(2));
        assertEquals("Personal baseline: There's not enough data to figure out your personal baseline. Please complete 3 more attempts. (0 of 3). Measurement: microphone level (RMS dBFS).",
                PracticeBaselineSummary.notEnoughData(0));
    }

    @Test
    public void baselineStoresMeanAndSpreadAndUsesNeutralComparisonWords() {
        List<PracticeSession> sessions = Arrays.asList(
                session("one", 10.0, CONFIGURATION),
                session("two", 11.0, CONFIGURATION),
                session("three", 12.0, CONFIGURATION));
        PracticeBaselineSummary summary = PracticeBaselineSummary.fromSessions(
                PracticeExerciseType.SUSTAINED_VOWEL, CONFIGURATION, sessions, 100L).get();

        assertEquals(3, summary.attemptCount);
        assertEquals(11.0, summary.averageLevelDbfs, 0.001);
        assertEquals(Math.sqrt(2.0 / 3.0), summary.averageLevelSpreadDb, 0.001);
        assertEquals("Personal baseline: higher. Measurement: microphone level (RMS dBFS).",
                summary.describe(session("later", 20.0, CONFIGURATION).microphoneMeasurement));
        assertTrue(summary.describe(session("similar", 11.2, CONFIGURATION).microphoneMeasurement)
                .contains("Personal baseline: similar"));
    }

    @Test
    public void resultsBaselineTextNamesTheComparedMeasurementAndCount() {
        List<PracticeSession> sessions = Arrays.asList(
                session("one", 10.0, CONFIGURATION),
                session("two", 11.0, CONFIGURATION),
                session("three", 12.0, CONFIGURATION));
        PracticeBaselineSummary summary = PracticeBaselineSummary.fromSessions(
                PracticeExerciseType.SUSTAINED_VOWEL, CONFIGURATION, sessions, 100L).get();

        assertTrue(summary.describe(session("later", 13.0, CONFIGURATION).microphoneMeasurement)
                .contains("Measurement: microphone level (RMS dBFS)"));
        assertEquals("Personal baseline: There's not enough data to figure out your personal baseline. Please complete 1 more attempt. (2 of 3). Measurement: microphone level (RMS dBFS).",
                PracticeBaselineSummary.notEnoughData(2));
    }

    @Test
    public void differentTaskConfigurationOrLimitedQualityIsExcluded() {
        List<PracticeSession> sessions = Arrays.asList(
                session("one", 10.0, CONFIGURATION),
                session("two", 11.0, CONFIGURATION),
                session("wrong-config", 12.0,
                        PracticeAudioConfiguration.observed(44100, "USB", "audio-measurement-v2")),
                session(PracticeExerciseType.CONTROLLED_VOICE_ONSET, "wrong-task", 13.0, CONFIGURATION),
                limitedSession("limited", 14.0, CONFIGURATION));

        assertTrue(PracticeBaselineSummary.fromSessions(
                PracticeExerciseType.SUSTAINED_VOWEL, CONFIGURATION, sessions, 100L).isEmpty());
    }

    @Test
    public void oldSessionWithoutConfigurationIsKeptButCannotBecomeEligible() {
        PracticeSession old = new PracticeSession("old", 1L, 2L,
                PracticeExerciseType.SUSTAINED_VOWEL, microphone(10.0, "USABLE"),
                null, null, Collections.emptyList(), Collections.emptyList());

        assertTrue(PracticeBaselineSummary.fromSessions(
                PracticeExerciseType.SUSTAINED_VOWEL, CONFIGURATION,
                Arrays.asList(old, old, old), 100L).isEmpty());
    }

    private PracticeSession session(String id, double level, PracticeAudioConfiguration configuration) {
        return session(PracticeExerciseType.SUSTAINED_VOWEL, id, level, configuration);
    }

    private PracticeSession session(PracticeExerciseType type, String id, double level,
                                    PracticeAudioConfiguration configuration) {
        return new PracticeSession(id, 1L, 2L, type, microphone(level, "USABLE"),
                null, null, Collections.emptyList(), Collections.emptyList(), configuration);
    }

    private PracticeSession limitedSession(String id, double level, PracticeAudioConfiguration configuration) {
        return new PracticeSession(id, 1L, 2L, PracticeExerciseType.SUSTAINED_VOWEL,
                microphone(level, "LIMITED"), null, null, Collections.emptyList(),
                Collections.emptyList(), configuration);
    }

    private MicrophoneMeasurement microphone(double level, String quality) {
        return new MicrophoneMeasurement(1L, 1000L, level, -2.0, -50.0, 20.0,
                800.0, 220.0, quality, "", true);
    }
}
