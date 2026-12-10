package com.progyan.tiffinly.hardware.audio;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * One worker thread and a bounded sentence queue. New sentences never overlap,
 * because there is only one speaker thread.
 *
 * <p>Failures are kept for the screen as a small warning; they never reach an order.
 * The worker is started by the application, not by a context listener, so tests do
 * not speak unless they ask.
 */
@Service
public class AnnouncementServiceImpl implements AnnouncementService {

    private static final Logger LOG = LoggerFactory.getLogger(AnnouncementServiceImpl.class);

    /** Queue capacity from the specification; the oldest sentence is dropped. */
    static final int CAPACITY = 20;
    private static final long IDLE_WAIT_MILLIS = 500;

    private final AnnouncementGateway gateway;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "announcement-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();
    private final Object signal = new Object();
    private final Deque<Integer> queue = new ArrayDeque<>();

    private volatile Integer lastToken;
    private volatile boolean failed;

    AnnouncementServiceImpl(AnnouncementGateway gateway) {
        this.gateway = gateway;
    }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        worker.submit(this::loop);
    }

    @Override
    public void stop() {
        running.set(false);
        synchronized (signal) {
            signal.notifyAll();
        }
    }

    @Override
    public void announce(int tokenNo) {
        enqueue(tokenNo);
    }

    @Override
    public void repeat() {
        Integer token = lastToken;
        if (token != null) {
            enqueue(token);
        }
    }

    @Override
    public void testAnnouncement() throws AudioException {
        gateway.speak(AnnouncementText.ready(1));
    }

    @Override
    public boolean hasFailure() {
        return failed;
    }

    @Override
    public int queued() {
        synchronized (signal) {
            return queue.size();
        }
    }

    @Override
    public boolean processOne() {
        Integer token;
        synchronized (signal) {
            token = queue.pollFirst();
        }
        if (token == null) {
            return false;
        }
        try {
            gateway.speak(AnnouncementText.ready(token));
            failed = false;
        } catch (Exception failure) {
            failed = true;
            LOG.warn("Could not announce token {}: {}", token, failure.getMessage());
        }
        return true;
    }

    private void enqueue(int tokenNo) {
        lastToken = tokenNo;
        synchronized (signal) {
            if (queue.size() >= CAPACITY) {
                queue.removeFirst();
            }
            queue.addLast(tokenNo);
            signal.notifyAll();
        }
    }

    private void loop() {
        while (running.get()) {
            try {
                if (!processOne()) {
                    waitForSignal(IDLE_WAIT_MILLIS);
                }
            } catch (RuntimeException failure) {
                LOG.warn("Announcement worker step failed", failure);
                waitForSignal(IDLE_WAIT_MILLIS);
            }
        }
    }

    private void waitForSignal(long millis) {
        synchronized (signal) {
            try {
                signal.wait(millis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
