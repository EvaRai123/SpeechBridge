package com.example.speechpractice;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.Serializable;
import java.util.Objects;

/** The audio settings observed by Android for one microphone practice attempt. */
public final class PracticeAudioConfiguration implements Serializable {
    private static final long serialVersionUID = 1L;
    public static final String CURRENT_ALGORITHM_VERSION = "audio-measurement-v2";

    public final int sampleRateHz;
    public final String microphoneType;
    public final String algorithmVersion;

    private PracticeAudioConfiguration(int sampleRateHz, String microphoneType,
                                       String algorithmVersion) {
        if (sampleRateHz <= 0 || microphoneType == null || microphoneType.trim().isEmpty()
                || algorithmVersion == null || algorithmVersion.trim().isEmpty()) {
            throw new IllegalArgumentException("Observed sample rate, microphone type, and algorithm version are required.");
        }
        this.sampleRateHz = sampleRateHz;
        this.microphoneType = microphoneType;
        this.algorithmVersion = algorithmVersion;
    }

    public static PracticeAudioConfiguration observed(int sampleRateHz, String microphoneType,
                                                      String algorithmVersion) {
        return new PracticeAudioConfiguration(sampleRateHz, microphoneType, algorithmVersion);
    }

    public static PracticeAudioConfiguration from(AudioCaptureManager.AudioConfiguration configuration) {
        if (configuration == null) return null;
        return observed(configuration.sampleRateHz, configuration.actualInputType,
                CURRENT_ALGORITHM_VERSION);
    }

    public String stableId() {
        return "sampleRateHz=" + sampleRateHz + ";microphoneType=" + microphoneType
                + ";algorithmVersion=" + algorithmVersion;
    }

    JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject();
        json.put("sampleRateHz", sampleRateHz);
        json.put("microphoneType", microphoneType);
        json.put("algorithmVersion", algorithmVersion);
        return json;
    }

    static PracticeAudioConfiguration fromJson(JSONObject json) {
        if (json == null || !json.has("sampleRateHz") || !json.has("microphoneType")
                || !json.has("algorithmVersion")) return null;
        return observed(json.optInt("sampleRateHz", 0),
                json.optString("microphoneType", ""),
                json.optString("algorithmVersion", ""));
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof PracticeAudioConfiguration)) return false;
        PracticeAudioConfiguration that = (PracticeAudioConfiguration) other;
        return sampleRateHz == that.sampleRateHz
                && microphoneType.equals(that.microphoneType)
                && algorithmVersion.equals(that.algorithmVersion);
    }

    @Override public int hashCode() {
        return Objects.hash(sampleRateHz, microphoneType, algorithmVersion);
    }
}
