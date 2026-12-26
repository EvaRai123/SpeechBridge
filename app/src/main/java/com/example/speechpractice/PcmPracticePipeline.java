package com.example.speechpractice;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;

/** Owns the one microphone stream and fans each PCM frame to Vosk and analysis. */
public final class PcmPracticePipeline {
    interface TranscriberOperations {
        String accept(short[] samples, int count);
        String finish();
        void close();
    }

    public interface Listener {
        void onReady();
        void onStarted();
        void onInputLevel(double dbfs, boolean speechLikely);
        void onPartialTranscript(String transcript);
        void onFinalTranscript(String transcript);
        default void onInputRoute(String selectedInput, String actualRoute, boolean verified) { }
        default void onInputConfiguration(AudioCaptureManager.AudioConfiguration configuration) { }
        default void onAudioCaptured(short[] samples, int sampleRateHz) { }
        void onStopped(AudioMeasurementResult measurements);
        void onError(String message, Throwable cause);
    }

    static final class CaptureContext {
        final long generation;
        final short[] quietCalibration;
        final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        final short[] calibrationWindow =
                new short[AudioCaptureManager.DEFAULT_SAMPLE_RATE_HZ / 2];
        final AtomicBoolean terminalCallbackDelivered = new AtomicBoolean(false);
        final TranscriberOperations transcriber;
        final Object transcriberLock = new Object();
        int calibrationSamples;
        volatile boolean active = true;
        volatile long managerSessionId;

        CaptureContext(long generation, short[] quietCalibration,
                       VoskPcmTranscriber transcriber) {
            this(generation, quietCalibration, transcriber == null ? null : new TranscriberOperations() {
                @Override public String accept(short[] samples, int count) {
                    return transcriber.accept(samples, count);
                }

                @Override public String finish() { return transcriber.finish(); }

                @Override public void close() { transcriber.close(); }
            });
        }

        CaptureContext(long generation, short[] quietCalibration,
                       TranscriberOperations transcriber) {
            this.generation = generation;
            this.quietCalibration = quietCalibration;
            this.transcriber = transcriber;
        }

        synchronized boolean bind(long sessionId) {
            if (managerSessionId == 0L) managerSessionId = sessionId;
            return managerSessionId == sessionId;
        }

        boolean canAccept(long sessionId) {
            return active && !terminalCallbackDelivered.get() && bind(sessionId);
        }

        String acceptTranscription(short[] samples, int count) {
            synchronized (transcriberLock) {
                return active && transcriber != null ? transcriber.accept(samples, count) : "";
            }
        }

        String finishTranscription() {
            synchronized (transcriberLock) {
                return transcriber == null ? "" : transcriber.finish();
            }
        }

        void closeTranscription() {
            synchronized (transcriberLock) {
                active = false;
                if (transcriber != null) transcriber.close();
            }
        }
    }

    private final AudioCaptureManager capture;
    private final AudioMeasurementEngine measurements = new AudioMeasurementEngine();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Listener listener;
    private VoskPcmTranscriber transcriber;
    private volatile CaptureContext currentContext;
    private long nextGeneration;
    private volatile boolean running;
    private long lastLevelPostNanos;

    public PcmPracticePipeline(Context context) { capture = new AudioCaptureManager(context); }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean isRunning() { return running; }

    static boolean isSuccessfulCapture(AudioCaptureManager.AudioCaptureResult result) {
        return result != null && result.outcome == AudioCaptureManager.TerminalOutcome.COMPLETED;
    }

    public void prepareAsync(File modelDirectory, Listener listener) {
        this.listener = listener;
        new Thread(() -> {
            try {
                transcriber = new VoskPcmTranscriber(modelDirectory.getAbsolutePath());
                mainHandler.post(listener::onReady);
            } catch (Throwable failure) {
                mainHandler.post(() -> listener.onError("The offline transcription model could not be loaded.", failure));
            }
        }, "vosk-model-loader").start();
    }

    public boolean start(short[] quietCalibration) {
        return startInternal(quietCalibration, true, null, false);
    }

    public boolean startForMeasurement(short[] quietCalibration) {
        return startInternal(quietCalibration, false, null, false);
    }

    public boolean startForMeasurement(short[] quietCalibration, Integer externalInputDeviceId,
                                       boolean requireExternalInput) {
        return startInternal(quietCalibration, false, externalInputDeviceId, requireExternalInput);
    }

    private boolean startInternal(short[] quietCalibration, boolean requireTranscriber,
                                  Integer externalInputDeviceId, boolean requireExternalInput) {
        if (running) return false;
        if (requireTranscriber && transcriber == null) return false;

        VoskPcmTranscriber sessionTranscriber = transcriber;
        CaptureContext context = new CaptureContext(++nextGeneration, quietCalibration,
                sessionTranscriber);
        currentContext = context;
        running = true;
        if (sessionTranscriber != null) sessionTranscriber.start();
        boolean started = capture.start(AudioCaptureManager.DEFAULT_SAMPLE_RATE_HZ,
                createCaptureListener(context), externalInputDeviceId, requireExternalInput);
        if (!started) {
            running = false;
            if (sessionTranscriber != null) { sessionTranscriber.close(); transcriber = null; }
        }
        return started;
    }

    public void stop() {
        if (!running) return;
        capture.stop();
    }

    public void release() {
        CaptureContext context = currentContext;
        currentContext = null;
        running = false;
        if (context != null) {
            context.closeTranscription();
        }
        capture.release();
        transcriber = null;
    }

    private AudioCaptureManager.Listener createCaptureListener(CaptureContext context) {
        return new AudioCaptureManager.Listener() {
            @Override public void onStarted(long sessionId,
                                             AudioCaptureManager.AudioConfiguration configuration) {
                handleStarted(context, sessionId, configuration);
            }

            @Override public void onSamples(long sessionId, short[] samples, int count) {
                handleSamples(context, sessionId, samples, count);
            }

            @Override public void onStopped(long sessionId,
                                             AudioCaptureManager.AudioCaptureResult result) {
                handleStopped(context, sessionId, result);
            }

            @Override public void onError(long sessionId, String reason, Throwable cause) {
                handleError(context, sessionId, reason, cause);
            }
        };
    }

    private boolean isCurrent(CaptureContext context) {
        return currentContext == context;
    }

    private void handleStarted(CaptureContext context, long sessionId,
                               AudioCaptureManager.AudioConfiguration configuration) {
        if (!isCurrent(context) || !context.bind(sessionId)) return;
        postIfCurrent(context, () -> {
            if (listener != null) listener.onInputConfiguration(configuration);
        });
        postIfCurrent(context, () -> {
            if (listener != null) listener.onInputRoute(configuration.selectedInputName,
                    configuration.actualInputName, configuration.externalRouteVerified);
        });
        postIfCurrent(context, () -> { if (listener != null) listener.onStarted(); });
    }

    private void handleSamples(CaptureContext context, long sessionId,
                               short[] samples, int count) {
        if (!isCurrent(context) || !context.canAccept(sessionId)) return;
        ByteBuffer bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < count; i++) bytes.putShort(samples[i]);
        synchronized (context) { context.pcm.write(bytes.array(), 0, bytes.array().length); }
        synchronized (context) {
            if (context.quietCalibration == null
                    && context.calibrationSamples < context.calibrationWindow.length) {
                int copyCount = Math.min(count,
                        context.calibrationWindow.length - context.calibrationSamples);
                System.arraycopy(samples, 0, context.calibrationWindow,
                        context.calibrationSamples, copyCount);
                context.calibrationSamples += copyCount;
            }
        }
        if (context.transcriber != null) {
            String transcript = context.acceptTranscription(samples, count);
            if (!transcript.isEmpty()) {
                postIfCurrent(context, () -> {
                    if (listener != null) listener.onPartialTranscript(transcript);
                });
            }
        }
        long now = System.nanoTime();
        if (now - lastLevelPostNanos >= 100_000_000L) {
            lastLevelPostNanos = now;
            double dbfs = AudioMeasurementEngine.rmsDbfs(samples);
            double noiseDbfs = -60.0;
            synchronized (context) {
                if (context.calibrationSamples >= context.calibrationWindow.length) {
                    noiseDbfs = AudioMeasurementEngine.rmsDbfs(context.calibrationWindow);
                }
            }
            boolean speechLikely = context.calibrationSamples >= context.calibrationWindow.length
                    && dbfs >= noiseDbfs + 10.0;
            final double level = dbfs;
            final boolean active = speechLikely;
            postIfCurrent(context, () -> {
                if (listener != null) listener.onInputLevel(level, active);
            });
        }
    }

    private void handleStopped(CaptureContext context, long sessionId,
                               AudioCaptureManager.AudioCaptureResult result) {
        if (!isCurrent(context) || !context.bind(sessionId)
                || !context.terminalCallbackDelivered.compareAndSet(false, true)) return;
        running = false;
        if (!isSuccessfulCapture(result)) {
            String message = result != null
                    && result.outcome == AudioCaptureManager.TerminalOutcome.ROUTE_FAILED
                    ? "The external microphone route was not verified. No audio measurements were accepted."
                    : "The microphone capture did not complete successfully. No audio measurements were accepted.";
            postIfCurrent(context, () -> { if (listener != null) listener.onError(message, null); });
            return;
        }
        String finalText = context.finishTranscription();
        if (!finalText.isEmpty()) {
            postIfCurrent(context, () -> { if (listener != null) listener.onFinalTranscript(finalText); });
        }
        short[] samples;
        synchronized (context) {
            byte[] bytes = context.pcm.toByteArray();
            samples = new short[bytes.length / 2];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
        }
        short[] calibration = context.quietCalibration;
        synchronized (context) {
            if (calibration == null && context.calibrationSamples > 0) {
                calibration = new short[context.calibrationSamples];
                System.arraycopy(context.calibrationWindow, 0, calibration, 0,
                        context.calibrationSamples);
            }
        }
        AudioMeasurementResult measurement = measurements.analyze(samples,
                AudioCaptureManager.DEFAULT_SAMPLE_RATE_HZ, calibration);
        short[] capturedSamples = samples;
        postIfCurrent(context, () -> {
            if (listener != null) listener.onAudioCaptured(capturedSamples,
                    AudioCaptureManager.DEFAULT_SAMPLE_RATE_HZ);
        });
        postIfCurrent(context, () -> { if (listener != null) listener.onStopped(measurement); });
    }

    private void handleError(CaptureContext context, long sessionId,
                             String reason, Throwable cause) {
        if (!isCurrent(context) || !context.bind(sessionId)
                || !context.terminalCallbackDelivered.compareAndSet(false, true)) return;
        running = false;
        postIfCurrent(context, () -> { if (listener != null) listener.onError(reason, cause); });
    }

    private void postIfCurrent(CaptureContext context, Runnable callback) {
        mainHandler.post(() -> {
            if (isCurrent(context)) callback.run();
        });
    }
}
