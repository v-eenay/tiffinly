package com.progyan.tiffinly.hardware.audio;

/**
 * Token announcements: a bounded in-memory queue behind one worker thread.
 *
 * <p>The queue holds at most 20 sentences and drops the oldest when full, as
 * {@code wiki/hardware.md} requires. Nothing here touches an order; a speaker
 * failure is a small warning and never changes saved data. The queue is not
 * restored after a restart, because an old announcement is no longer useful.
 */
public interface AnnouncementService {

    /** Starts the single worker thread. Safe to call twice. */
    void start();

    /** Stops the worker; queued sentences are dropped. */
    void stop();

    /** Queues the ready announcement for a token; the oldest entry is dropped at 20. */
    void announce(int tokenNo);

    /** Queues the last announced token again, for the Repeat action. */
    void repeat();

    /**
     * Speaks one sample sentence on the calling thread, so Settings can report a pass
     * or fail. It does not enter the queue and does not change the last token.
     */
    void testAnnouncement() throws AudioException;

    /** True when the last send failed and no later send worked. */
    boolean hasFailure();

    /** Sentences waiting to be spoken. Test and status support. */
    int queued();

    /** One worker step: speak the oldest queued sentence. False when the queue is empty. */
    boolean processOne();
}
