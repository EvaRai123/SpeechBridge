package com.example.speechpractice;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AudioCaptureTerminalStateTest {
    private static final class FakeResource {
        int cleanupCount;
        void cleanup() { cleanupCount++; }
    }

    private static final class BlockingTranscriber implements PcmPracticePipeline.TranscriberOperations {
        final CountDownLatch acceptEntered = new CountDownLatch(1);
        final CountDownLatch allowAccept = new CountDownLatch(1);
        volatile int closeCount;
        volatile boolean closeOverlappedAccept;
        private volatile boolean accepting;

        @Override public String accept(short[] samples, int count) {
            accepting = true;
            acceptEntered.countDown();
            try { allowAccept.await(); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            accepting = false;
            return "";
        }

        @Override public String finish() { return ""; }

        @Override public void close() {
            if (accepting) closeOverlappedAccept = true;
            closeCount++;
        }
    }

    private static AudioCaptureManager.CaptureSession session(long id) {
        return new AudioCaptureManager.CaptureSession(id, null, null, false);
    }

    private static AudioCaptureManager.AudioCaptureResult result(
            long samplesRead, int readErrors, AudioCaptureManager.TerminalOutcome outcome) {
        return new AudioCaptureManager.AudioCaptureResult(samplesRead, 100L, readErrors,
                false, false, "Android default input", "Built-in microphone", outcome);
    }

    @Test
    public void bufferedPcmAfterFailureIsNotEligibleForAnalysis() {
        assertFalse(PcmPracticePipeline.isSuccessfulCapture(
                result(1600L, 0, AudioCaptureManager.TerminalOutcome.FAILED)));
    }

    @Test
    public void emptyCaptureAfterFailureIsNotEligibleForAnalysis() {
        assertFalse(PcmPracticePipeline.isSuccessfulCapture(
                result(0L, 3, AudioCaptureManager.TerminalOutcome.FAILED)));
    }

    @Test
    public void repeatedReadErrorsAreNotEligibleForAnalysis() {
        assertFalse(PcmPracticePipeline.isSuccessfulCapture(
                result(1600L, 3, AudioCaptureManager.TerminalOutcome.FAILED)));
    }

    @Test
    public void externalRouteFailureIsNotEligibleForAnalysis() {
        assertFalse(PcmPracticePipeline.isSuccessfulCapture(
                result(1600L, 0, AudioCaptureManager.TerminalOutcome.ROUTE_FAILED)));
    }

    @Test
    public void normalSuccessfulStopIsEligibleForAnalysis() {
        assertTrue(PcmPracticePipeline.isSuccessfulCapture(
                result(1600L, 0, AudioCaptureManager.TerminalOutcome.COMPLETED)));
    }

    @Test
    public void failedCaptureRemainsAuthoritativeWhenStoppedArrives() {
        AudioCaptureManager.TerminalState state = new AudioCaptureManager.TerminalState();

        assertTrue(state.tryComplete(AudioCaptureManager.TerminalOutcome.FAILED));
        assertFalse(state.tryComplete(AudioCaptureManager.TerminalOutcome.COMPLETED));
        assertEquals(AudioCaptureManager.TerminalOutcome.FAILED, state.get());
    }

    @Test
    public void routeFailureRemainsAuthoritativeAgainstLateCallbacks() {
        AudioCaptureManager.TerminalState state = new AudioCaptureManager.TerminalState();

        assertTrue(state.tryComplete(AudioCaptureManager.TerminalOutcome.ROUTE_FAILED));
        assertFalse(state.tryComplete(AudioCaptureManager.TerminalOutcome.CANCELLED));
        assertFalse(state.tryComplete(AudioCaptureManager.TerminalOutcome.ROUTE_FAILED));
        assertEquals(AudioCaptureManager.TerminalOutcome.ROUTE_FAILED, state.get());
    }

    @Test
    public void normalStopCanCompleteExactlyOnce() {
        AudioCaptureManager.TerminalState state = new AudioCaptureManager.TerminalState();

        assertTrue(state.tryComplete(AudioCaptureManager.TerminalOutcome.COMPLETED));
        assertFalse(state.tryComplete(AudioCaptureManager.TerminalOutcome.COMPLETED));
        assertEquals(AudioCaptureManager.TerminalOutcome.COMPLETED, state.get());
    }

    @Test
    public void releaseDuringCaptureCannotBecomeSuccessful() {
        AudioCaptureManager.TerminalState state = new AudioCaptureManager.TerminalState();

        assertTrue(state.tryComplete(AudioCaptureManager.TerminalOutcome.CANCELLED));
        assertFalse(state.tryComplete(AudioCaptureManager.TerminalOutcome.COMPLETED));
        assertEquals(AudioCaptureManager.TerminalOutcome.CANCELLED, state.get());
    }

    @Test
    public void delayedReleaseOfSessionACannotReleaseSessionBOwnership() {
        AudioCaptureManager.CaptureOwnership ownership = new AudioCaptureManager.CaptureOwnership();
        AudioCaptureManager.CaptureSession sessionA = session(1L);
        AudioCaptureManager.CaptureSession sessionB = session(2L);

        assertTrue(ownership.acquire(sessionA));
        assertTrue(ownership.release(sessionA));
        assertTrue(ownership.acquire(sessionB));
        assertFalse(ownership.release(sessionA));
        assertTrue(ownership.owns(sessionB));
    }

    @Test
    public void oldSessionTerminalStateCannotCompleteNewSession() {
        AudioCaptureManager.CaptureSession sessionA = session(1L);
        AudioCaptureManager.CaptureSession sessionB = session(2L);

        assertTrue(sessionA.terminalState.tryComplete(AudioCaptureManager.TerminalOutcome.CANCELLED));
        assertEquals(AudioCaptureManager.TerminalOutcome.ACTIVE, sessionB.terminalState.get());
        assertTrue(sessionB.terminalState.tryComplete(AudioCaptureManager.TerminalOutcome.COMPLETED));
    }

    @Test
    public void staleSessionContextCannotAcceptSamplesAfterReplacement() {
        PcmPracticePipeline.CaptureContext contextA =
                new PcmPracticePipeline.CaptureContext(1L, null,
                        (PcmPracticePipeline.TranscriberOperations) null);
        PcmPracticePipeline.CaptureContext contextB =
                new PcmPracticePipeline.CaptureContext(2L, null,
                        (PcmPracticePipeline.TranscriberOperations) null);

        assertTrue(contextA.canAccept(101L));
        contextA.active = false;
        assertTrue(contextB.canAccept(202L));
        assertFalse(contextA.canAccept(101L));
        assertEquals(0, contextB.pcm.size());
    }

    @Test
    public void duplicateAndLateSessionCallbacksCannotClaimCurrentGate() {
        PcmPracticePipeline.CaptureContext context =
                new PcmPracticePipeline.CaptureContext(1L, null,
                        (PcmPracticePipeline.TranscriberOperations) null);

        assertTrue(context.canAccept(101L));
        assertTrue(context.terminalCallbackDelivered.compareAndSet(false, true));
        assertFalse(context.canAccept(101L));
        assertFalse(context.terminalCallbackDelivered.compareAndSet(false, true));
    }

    @Test
    public void concurrentResourceCleanupHasExactlyOneOwner() throws Exception {
        AudioCaptureManager.ResourceHandoff<FakeResource> handoff =
                new AudioCaptureManager.ResourceHandoff<>();
        FakeResource resource = new FakeResource();
        handoff.set(resource);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<FakeResource> first = executor.submit(() -> { start.await(); return handoff.take(); });
        Future<FakeResource> second = executor.submit(() -> { start.await(); return handoff.take(); });
        start.countDown();
        FakeResource firstOwner = first.get();
        FakeResource secondOwner = second.get();
        executor.shutdownNow();

        assertTrue((firstOwner == resource) ^ (secondOwner == resource));
        resource.cleanup();
        assertEquals(1, resource.cleanupCount);
    }

    @Test
    public void releaseBeforeWorkerStartRemainsCancelled() {
        AudioCaptureManager.CaptureSession session = session(3L);

        session.releaseRequested.set(true);
        session.terminalState.tryComplete(AudioCaptureManager.TerminalOutcome.CANCELLED);
        assertEquals(AudioCaptureManager.TerminalOutcome.CANCELLED, session.terminalState.get());
        assertFalse(PcmPracticePipeline.isSuccessfulCapture(
                result(0L, 0, session.terminalState.get())));
    }

    @Test
    public void transcriberAcceptAndCloseAreSerialized() throws Exception {
        BlockingTranscriber transcriber = new BlockingTranscriber();
        PcmPracticePipeline.CaptureContext context =
                new PcmPracticePipeline.CaptureContext(4L, null, transcriber);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<?> accept = executor.submit(() -> context.acceptTranscription(new short[] { 1 }, 1));
        transcriber.acceptEntered.await();
        Future<?> close = executor.submit(context::closeTranscription);
        transcriber.allowAccept.countDown();
        accept.get();
        close.get();
        executor.shutdownNow();

        assertFalse(transcriber.closeOverlappedAccept);
        assertEquals(1, transcriber.closeCount);
    }
}
