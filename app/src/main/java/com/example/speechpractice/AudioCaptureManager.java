package com.example.speechpractice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Captures mono PCM16 audio for a future measurement path. It is deliberately
 * not started by PracticeActivity while SpeechRecognizer is active: Android
 * microphone ownership must belong to one capture path at a time.
 */
public final class AudioCaptureManager {
    public static final int DEFAULT_SAMPLE_RATE_HZ = 16000;
    private static final AtomicLong NEXT_SESSION_ID = new AtomicLong(0L);
    private static final CaptureOwnership ANY_CAPTURE_RUNNING = new CaptureOwnership();

    public enum TerminalOutcome { ACTIVE, COMPLETED, FAILED, CANCELLED, ROUTE_FAILED }

    static final class TerminalState {
        private final AtomicReference<TerminalOutcome> outcome =
                new AtomicReference<>(TerminalOutcome.ACTIVE);

        TerminalOutcome get() { return outcome.get(); }

        boolean tryComplete(TerminalOutcome terminalOutcome) {
            if (terminalOutcome == TerminalOutcome.ACTIVE) {
                throw new IllegalArgumentException("ACTIVE is not a terminal outcome.");
            }
            return outcome.compareAndSet(TerminalOutcome.ACTIVE, terminalOutcome);
        }
    }

    static final class CaptureSession {
        final long id;
        final Listener listener;
        final TerminalState terminalState = new TerminalState();
        final AtomicBoolean stopRequested = new AtomicBoolean(false);
        final AtomicBoolean releaseRequested = new AtomicBoolean(false);
        final AtomicBoolean routeFailureReported = new AtomicBoolean(false);
        final Integer preferredExternalDeviceId;
        final boolean externalRouteRequired;
        volatile boolean externalRouteVerified;
        volatile String selectedInputName;
        volatile String actualInputName;
        volatile String actualInputType;
        final ResourceHandoff<AudioRecord> recorder = new ResourceHandoff<>();
        final ResourceHandoff<ExecutorService> worker = new ResourceHandoff<>();
        final ResourceHandoff<android.media.AudioRouting.OnRoutingChangedListener> routingListener =
                new ResourceHandoff<>();

        CaptureSession(long id, Listener listener, Integer preferredExternalDeviceId,
                       boolean externalRouteRequired) {
            this.id = id;
            this.listener = listener;
            this.preferredExternalDeviceId = preferredExternalDeviceId;
            this.externalRouteRequired = externalRouteRequired;
            this.selectedInputName = externalRouteRequired
                    ? "Selected external input" : "Android default input";
            this.actualInputName = "Route pending";
            this.actualInputType = "UNKNOWN";
        }
    }

    static final class CaptureOwnership {
        private CaptureSession owner;

        synchronized boolean acquire(CaptureSession session) {
            if (owner != null) return false;
            owner = session;
            return true;
        }

        synchronized boolean release(CaptureSession session) {
            if (owner != session) return false;
            owner = null;
            return true;
        }

        synchronized boolean owns(CaptureSession session) {
            return owner == session;
        }
    }

    static final class ResourceHandoff<T> {
        private T resource;

        synchronized T get() { return resource; }

        synchronized void set(T value) { resource = value; }

        synchronized T take() {
            T value = resource;
            resource = null;
            return value;
        }
    }

    public interface Listener {
        void onStarted(long sessionId, AudioConfiguration configuration);
        void onSamples(long sessionId, short[] samples, int count);
        void onStopped(long sessionId, AudioCaptureResult result);
        void onError(long sessionId, String reason, Throwable cause);
    }

    public static final class AudioConfiguration {
        public final int sampleRateHz;
        public final int bufferSizeBytes;
        public final String selectedInputName;
        public final String actualInputName;
        public final String actualInputType;
        public final boolean externalRouteRequired;
        public final boolean externalRouteVerified;

        AudioConfiguration(int sampleRateHz, int bufferSizeBytes, String selectedInputName,
                           String actualInputName, String actualInputType, boolean externalRouteRequired,
                           boolean externalRouteVerified) {
            this.sampleRateHz = sampleRateHz;
            this.bufferSizeBytes = bufferSizeBytes;
            this.selectedInputName = selectedInputName;
            this.actualInputName = actualInputName;
            this.actualInputType = actualInputType;
            this.externalRouteRequired = externalRouteRequired;
            this.externalRouteVerified = externalRouteVerified;
        }
    }

    public static final class AudioCaptureResult {
        public final long samplesRead;
        public final long durationMs;
        public final int readErrors;
        public final boolean externalRouteRequired;
        public final boolean externalRouteVerified;
        public final String selectedInputName;
        public final String actualInputName;
        public final TerminalOutcome outcome;

        AudioCaptureResult(long samplesRead, long durationMs, int readErrors,
                           boolean externalRouteRequired, boolean externalRouteVerified,
                           String selectedInputName, String actualInputName,
                           TerminalOutcome outcome) {
            this.samplesRead = samplesRead;
            this.durationMs = durationMs;
            this.readErrors = readErrors;
            this.externalRouteRequired = externalRouteRequired;
            this.externalRouteVerified = externalRouteVerified;
            this.selectedInputName = selectedInputName;
            this.actualInputName = actualInputName;
            this.outcome = outcome;
        }
    }

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object lock = new Object();
    private volatile CaptureSession activeSession;

    public AudioCaptureManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean isRunning() {
        CaptureSession session = activeSession;
        ExecutorService worker = session == null ? null : session.worker.get();
        return session != null && worker != null && !worker.isShutdown();
    }

    public boolean start(int requestedSampleRateHz, Listener listener) {
        return start(requestedSampleRateHz, listener, null, false);
    }

    public boolean start(int requestedSampleRateHz, Listener listener,
                         Integer preferredExternalDeviceId, boolean requireExternalRoute) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            notifyError(0L, listener, "Microphone permission is not granted.", null);
            return false;
        }

        CaptureSession session = new CaptureSession(NEXT_SESSION_ID.incrementAndGet(), listener,
                preferredExternalDeviceId, requireExternalRoute);
        if (!ANY_CAPTURE_RUNNING.acquire(session)) {
            notifyError(session.id, listener,
                    "Another audio capture session is already using the microphone.", null);
            return false;
        }

        synchronized (lock) {
            if (activeSession != null) {
                ANY_CAPTURE_RUNNING.release(session);
                notifyError(session.id, listener,
                        "This audio capture session is already running.", null);
                return false;
            }
            activeSession = session;
            try {
                AudioConfiguration configuration = createConfiguration(requestedSampleRateHz);
                session.recorder.set(new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        configuration.sampleRateHz, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, configuration.bufferSizeBytes));
                if (session.recorder.get().getState() != AudioRecord.STATE_INITIALIZED) {
                    throw new IllegalStateException("AudioRecord could not be initialized.");
                }
                if (preferredExternalDeviceId != null) {
                    AudioDeviceInfo preferred = findExternalInput(preferredExternalDeviceId);
                    if (preferred == null || !session.recorder.get().setPreferredDevice(preferred)) {
                        throw new IllegalStateException("The selected external microphone is no longer available.");
                    }
                    session.selectedInputName = String.valueOf(preferred.getProductName());
                }
                session.worker.set(Executors.newSingleThreadExecutor());
                session.worker.get().execute(() -> captureLoop(session, configuration));
                return true;
            } catch (Throwable failure) {
                session.terminalState.tryComplete(TerminalOutcome.FAILED);
                activeSession = null;
                cleanupSessionResources(session);
                ANY_CAPTURE_RUNNING.release(session);
                notifyError(session.id, listener,
                        "The microphone configuration is unavailable.", failure);
                return false;
            }
        }
    }

    public void stop() {
        CaptureSession session;
        synchronized (lock) { session = activeSession; }
        requestStop(session);
    }

    public void release() {
        CaptureSession session;
        synchronized (lock) {
            session = activeSession;
            activeSession = null;
        }
        if (session == null) return;
        session.releaseRequested.set(true);
        session.terminalState.tryComplete(TerminalOutcome.CANCELLED);
        requestStop(session);
        ANY_CAPTURE_RUNNING.release(session);
        cleanupSessionResources(session);
    }

    private void requestStop(CaptureSession session) {
        if (session == null) return;
        session.stopRequested.set(true);
        AudioRecord localRecorder = session.recorder.get();
        if (localRecorder != null) {
            try { localRecorder.stop(); } catch (IllegalStateException ignored) { }
        }
    }

    private AudioConfiguration createConfiguration(int requestedSampleRateHz) {
        int sampleRate = requestedSampleRateHz > 0 ? requestedSampleRateHz : DEFAULT_SAMPLE_RATE_HZ;
        int minBytes = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBytes <= 0) throw new IllegalArgumentException("Requested sample rate is unsupported.");
        return new AudioConfiguration(sampleRate, Math.max(minBytes, sampleRate / 5 * 2),
                "Android default input", "Route pending", "UNKNOWN", false, false);
    }

    private void captureLoop(CaptureSession session, AudioConfiguration configuration) {
        AudioRecord localRecorder = session.recorder.get();
        if (localRecorder == null) {
            session.terminalState.tryComplete(TerminalOutcome.CANCELLED);
        }
        short[] buffer = new short[configuration.bufferSizeBytes / 2];
        long samplesRead = 0;
        int readErrors = 0;
        long startedAt = System.nanoTime();
        try {
            localRecorder.startRecording();
            AudioDeviceInfo routed = awaitRoutedDevice(session, localRecorder,
                    session.preferredExternalDeviceId != null);
            updateRouteState(session, routed);
            boolean routeVerified = AudioInputDeviceManager.isRouteVerified(
                    session.externalRouteRequired, session.preferredExternalDeviceId,
                    routed == null ? null : routed.getId(),
                    routed == null ? null : routed.getType(), android.os.Build.VERSION.SDK_INT);
            session.externalRouteVerified = routeVerified;
            AudioConfiguration actualConfiguration = new AudioConfiguration(configuration.sampleRateHz,
                    configuration.bufferSizeBytes, session.selectedInputName, session.actualInputName,
                    session.actualInputType,
                    session.externalRouteRequired, routeVerified);
            postStarted(session, actualConfiguration);
            if (session.externalRouteRequired && !routeVerified) {
                reportTerminalError(session, TerminalOutcome.ROUTE_FAILED,
                        "Android did not route recording to the selected external microphone. No external-mic measurement was recorded.", null);
                session.stopRequested.set(true);
                return;
            }
            registerRouteListener(session, localRecorder);
            while (!session.stopRequested.get()) {
                int count = localRecorder.read(buffer, 0, buffer.length, AudioRecord.READ_BLOCKING);
                if (count > 0) {
                    samplesRead += count;
                    short[] copy = new short[count];
                    System.arraycopy(buffer, 0, copy, 0, count);
                    session.listener.onSamples(session.id, copy, count);
                } else if (count < 0) {
                    readErrors++;
                    if (readErrors >= 3) {
                        reportTerminalError(session, TerminalOutcome.FAILED,
                                "The microphone returned repeated read errors.", null);
                        break;
                    }
                }
            }
        } catch (Throwable failure) {
            reportTerminalError(session, TerminalOutcome.FAILED,
                    "Audio capture stopped unexpectedly.", failure);
        } finally {
            if (session.terminalState.get() == TerminalOutcome.ACTIVE) {
                session.terminalState.tryComplete(session.releaseRequested.get()
                        ? TerminalOutcome.CANCELLED : TerminalOutcome.COMPLETED);
            }
            long durationMs = (System.nanoTime() - startedAt) / 1_000_000L;
            if (localRecorder != null) {
                try { localRecorder.stop(); } catch (IllegalStateException ignored) { }
            }
            postStopped(session, new AudioCaptureResult(samplesRead, durationMs, readErrors,
                    session.externalRouteRequired, session.externalRouteVerified,
                    session.selectedInputName, session.actualInputName,
                    session.terminalState.get()));
            cleanupSessionResources(session);
            synchronized (lock) {
                if (activeSession == session) activeSession = null;
            }
            ANY_CAPTURE_RUNNING.release(session);
        }
    }

    private AudioDeviceInfo findExternalInput(int id) {
        AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (manager == null) return null;
        for (AudioDeviceInfo device : manager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            if (device.getId() == id && device.isSource()
                    && AudioInputDeviceManager.isExternalType(device.getType(), android.os.Build.VERSION.SDK_INT)) {
                return device;
            }
        }
        return null;
    }

    private AudioDeviceInfo awaitRoutedDevice(CaptureSession session, AudioRecord localRecorder,
                                              boolean waitForExternal) {
        long deadline = android.os.SystemClock.elapsedRealtime() + (waitForExternal ? 2000L : 0L);
        AudioDeviceInfo routed;
        do {
            routed = localRecorder.getRoutedDevice();
            if (routed != null && (!waitForExternal || routed.getId() == session.preferredExternalDeviceId)) return routed;
            if (android.os.SystemClock.elapsedRealtime() >= deadline) break;
            try { Thread.sleep(50L); } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
        } while (!session.stopRequested.get());
        return localRecorder.getRoutedDevice();
    }

    private void updateRouteState(CaptureSession session, AudioDeviceInfo routed) {
        session.actualInputName = routed == null ? "Route unavailable" : String.valueOf(routed.getProductName());
        session.actualInputType = routed == null ? "UNKNOWN" : String.valueOf(routed.getType());
    }

    private void registerRouteListener(CaptureSession session, AudioRecord localRecorder) {
        if (!session.externalRouteRequired) return;
        android.media.AudioRouting.OnRoutingChangedListener listener = router -> {
            AudioDeviceInfo routed = localRecorder.getRoutedDevice();
            updateRouteState(session, routed);
            boolean stillVerified = AudioInputDeviceManager.isRouteVerified(true,
                    session.preferredExternalDeviceId,
                    routed == null ? null : routed.getId(),
                    routed == null ? null : routed.getType(), android.os.Build.VERSION.SDK_INT);
            session.externalRouteVerified = stillVerified;
            if (!stillVerified && session.routeFailureReported.compareAndSet(false, true)) {
                reportTerminalError(session, TerminalOutcome.ROUTE_FAILED,
                        "The selected external microphone was disconnected or Android changed the recording route.", null);
                session.stopRequested.set(true);
                try { localRecorder.stop(); } catch (IllegalStateException ignored) { }
            }
        };
        session.routingListener.set(listener);
        localRecorder.addOnRoutingChangedListener(listener, mainHandler);
    }

    private void cleanupSessionResources(CaptureSession session) {
        AudioRecord localRecorder = session.recorder.take();
        android.media.AudioRouting.OnRoutingChangedListener listener = session.routingListener.take();
        if (localRecorder != null && listener != null) {
            try { localRecorder.removeOnRoutingChangedListener(listener); }
            catch (RuntimeException ignored) { }
        }
        if (localRecorder != null) {
            try { localRecorder.release(); } catch (RuntimeException ignored) { }
        }
        ExecutorService localWorker = session.worker.take();
        if (localWorker != null) {
            localWorker.shutdownNow();
        }
    }

    private void postStarted(CaptureSession session, AudioConfiguration configuration) {
        mainHandler.post(() -> session.listener.onStarted(session.id, configuration));
    }

    private void postStopped(CaptureSession session, AudioCaptureResult result) {
        mainHandler.post(() -> session.listener.onStopped(session.id, result));
    }

    private void notifyError(long sessionId, Listener listener, String reason, Throwable cause) {
        mainHandler.post(() -> listener.onError(sessionId, reason, cause));
    }

    private void reportTerminalError(CaptureSession session, TerminalOutcome outcome,
                                     String reason, Throwable cause) {
        if (session.terminalState.tryComplete(outcome)) {
            notifyError(session.id, session.listener, reason, cause);
        }
    }
}
