package com.example.speechpractice;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Mean and population spread from good earlier attempts with one exact configuration. */
public final class PracticeBaselineSummary {
    public static final int MINIMUM_GOOD_ATTEMPTS = 3;

    public final PracticeExerciseType exerciseType;
    public final PracticeAudioConfiguration configuration;
    public final int attemptCount;
    public final double averageLevelDbfs;
    public final double averageLevelSpreadDb;
    public final double speechActivityMs;
    public final double speechActivitySpreadMs;
    public final double pitchHz;
    public final double pitchSpreadHz;
    public final long updatedAtMs;

    private PracticeBaselineSummary(PracticeExerciseType exerciseType,
                                    PracticeAudioConfiguration configuration,
                                    int attemptCount, double averageLevelDbfs,
                                    double averageLevelSpreadDb, double speechActivityMs,
                                    double speechActivitySpreadMs, double pitchHz,
                                    double pitchSpreadHz, long updatedAtMs) {
        this.exerciseType = exerciseType;
        this.configuration = configuration;
        this.attemptCount = attemptCount;
        this.averageLevelDbfs = averageLevelDbfs;
        this.averageLevelSpreadDb = averageLevelSpreadDb;
        this.speechActivityMs = speechActivityMs;
        this.speechActivitySpreadMs = speechActivitySpreadMs;
        this.pitchHz = pitchHz;
        this.pitchSpreadHz = pitchSpreadHz;
        this.updatedAtMs = updatedAtMs;
    }

    public static Optional<PracticeBaselineSummary> fromSessions(
            PracticeExerciseType exerciseType, PracticeAudioConfiguration configuration,
            List<PracticeSession> sessions, long updatedAtMs) {
        List<PracticeSession> eligible = eligibleSessions(exerciseType, configuration, sessions);
        if (eligible.size() < MINIMUM_GOOD_ATTEMPTS) return Optional.empty();
        List<Double> levels = new ArrayList<>();
        List<Double> activity = new ArrayList<>();
        List<Double> pitches = new ArrayList<>();
        for (PracticeSession session : eligible) {
            MicrophoneMeasurement measurement = session.microphoneMeasurement;
            levels.add(measurement.rmsDbfs);
            if (Double.isFinite(measurement.speechActiveDurationMs)) activity.add(measurement.speechActiveDurationMs);
            if (Double.isFinite(measurement.estimatedF0Hz)) pitches.add(measurement.estimatedF0Hz);
        }
        return Optional.of(new PracticeBaselineSummary(exerciseType, configuration, eligible.size(),
                mean(levels), spread(levels), meanOrNaN(activity), spreadOrNaN(activity),
                meanOrNaN(pitches), spreadOrNaN(pitches), updatedAtMs));
    }

    public static int countEligibleSessions(PracticeExerciseType exerciseType,
                                            PracticeAudioConfiguration configuration,
                                            List<PracticeSession> sessions) {
        return eligibleSessions(exerciseType, configuration, sessions).size();
    }

    public static String notEnoughData(int count) {
        int remainingAttempts = MINIMUM_GOOD_ATTEMPTS - count;
        String attemptWord = remainingAttempts == 1 ? "attempt" : "attempts";
        return "Personal baseline: There's not enough data to figure out your personal baseline. Please complete "
                + remainingAttempts + " more " + attemptWord + ". (" + count + " of " + MINIMUM_GOOD_ATTEMPTS
                + "). Measurement: microphone level (RMS dBFS).";
    }

    public String describe(MicrophoneMeasurement measurement) {
        if (measurement == null || !isGood(measurement)) {
            return "Unavailable: this recording is not a good-quality baseline comparison.";
        }
        StringBuilder text = new StringBuilder("Personal baseline: ");
        appendDirection(text, measurement.rmsDbfs, averageLevelDbfs, averageLevelSpreadDb, 1.0);
        text.append(". Measurement: microphone level (RMS dBFS).");
        return text.toString().trim();
    }

    JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("exerciseType", exerciseType.name());
        json.put("configuration", configuration.toJson());
        json.put("attemptCount", attemptCount);
        json.put("averageLevelDbfs", averageLevelDbfs);
        json.put("averageLevelSpreadDb", averageLevelSpreadDb);
        json.put("speechActivityMs", speechActivityMs);
        json.put("speechActivitySpreadMs", speechActivitySpreadMs);
        json.put("pitchHz", pitchHz);
        json.put("pitchSpreadHz", pitchSpreadHz);
        json.put("updatedAtMs", updatedAtMs);
        return json;
    }

    static PracticeBaselineSummary fromJson(JSONObject json) {
        PracticeExerciseType type = PracticeExerciseType.fromName(json.optString("exerciseType", null));
        PracticeAudioConfiguration configuration = PracticeAudioConfiguration.fromJson(
                json.optJSONObject("configuration"));
        int count = json.optInt("attemptCount", 0);
        if (configuration == null || count < MINIMUM_GOOD_ATTEMPTS) return null;
        return new PracticeBaselineSummary(type, configuration, count,
                json.optDouble("averageLevelDbfs", Double.NaN),
                json.optDouble("averageLevelSpreadDb", Double.NaN),
                json.optDouble("speechActivityMs", Double.NaN),
                json.optDouble("speechActivitySpreadMs", Double.NaN),
                json.optDouble("pitchHz", Double.NaN),
                json.optDouble("pitchSpreadHz", Double.NaN),
                json.optLong("updatedAtMs", 0L));
    }

    private static List<PracticeSession> eligibleSessions(PracticeExerciseType type,
                                                           PracticeAudioConfiguration configuration,
                                                           List<PracticeSession> sessions) {
        List<PracticeSession> eligible = new ArrayList<>();
        if (type == null || configuration == null || sessions == null) return eligible;
        for (PracticeSession session : sessions) {
            if (session != null && type == session.exerciseType
                    && configuration.equals(session.audioConfiguration)
                    && session.microphoneMeasurement != null
                    && isGood(session.microphoneMeasurement)) eligible.add(session);
        }
        return eligible;
    }

    private static boolean isGood(MicrophoneMeasurement measurement) {
        return measurement.available && "USABLE".equals(measurement.quality)
                && Double.isFinite(measurement.rmsDbfs);
    }

    private static double mean(List<Double> values) {
        double total = 0.0;
        for (double value : values) total += value;
        return total / values.size();
    }

    private static double spread(List<Double> values) {
        double center = mean(values);
        double total = 0.0;
        for (double value : values) total += (value - center) * (value - center);
        return Math.sqrt(total / values.size());
    }

    private static double meanOrNaN(List<Double> values) { return values.isEmpty() ? Double.NaN : mean(values); }
    private static double spreadOrNaN(List<Double> values) { return values.isEmpty() ? Double.NaN : spread(values); }

    private static void appendDirection(StringBuilder text, double value, double center,
                                        double spread, double minimumSimilarRange) {
        if (!Double.isFinite(value) || !Double.isFinite(center)) {
            text.append("Not enough data");
            return;
        }
        double difference = value - center;
        double range = Math.max(spread, minimumSimilarRange);
        String direction = Math.abs(difference) <= range ? "Similar" : difference > 0 ? "Higher" : "Lower";
        text.append(direction.toLowerCase(java.util.Locale.US));
    }
}
