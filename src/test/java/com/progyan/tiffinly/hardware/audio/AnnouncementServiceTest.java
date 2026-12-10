package com.progyan.tiffinly.hardware.audio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The bounded announcement queue, the wording, repeat and failure state. */
class AnnouncementServiceTest {

    private final List<String> spoken = new ArrayList<>();
    private boolean fail;

    private final AnnouncementGateway gateway = text -> {
        if (fail) {
            throw new AudioException("no speaker");
        }
        spoken.add(text);
    };

    @Test
    void speaksTheTokenWithSeparateDigits() {
        AnnouncementServiceImpl service = new AnnouncementServiceImpl(gateway);
        service.announce(7);

        assertThat(service.processOne()).isTrue();
        assertThat(spoken).containsExactly("Token number 0 0 7 is ready.");
        assertThat(service.hasFailure()).isFalse();
    }

    @Test
    void theQueueDropsTheOldestSentenceAtTwenty() {
        AnnouncementServiceImpl service = new AnnouncementServiceImpl(gateway);
        for (int token = 1; token <= 21; token++) {
            service.announce(token);
        }

        assertThat(service.queued()).isEqualTo(AnnouncementServiceImpl.CAPACITY);
        assertThat(service.processOne()).isTrue();
        assertThat(spoken).containsExactly("Token number 0 0 2 is ready.");
    }

    @Test
    void aFailedSendIsKeptUntilALaterSendWorks() {
        AnnouncementServiceImpl service = new AnnouncementServiceImpl(gateway);
        fail = true;
        service.announce(3);
        assertThat(service.processOne()).isTrue();
        assertThat(service.hasFailure()).isTrue();

        fail = false;
        service.announce(4);
        assertThat(service.processOne()).isTrue();
        assertThat(service.hasFailure()).isFalse();
    }

    @Test
    void repeatQueuesTheLastTokenAgainAndAnEmptyQueueDoesNothing() {
        AnnouncementServiceImpl service = new AnnouncementServiceImpl(gateway);
        assertThat(service.processOne()).isFalse();

        service.repeat();
        assertThat(service.queued()).isZero();

        service.announce(12);
        service.processOne();
        service.repeat();
        assertThat(service.queued()).isOne();
        service.processOne();
        assertThat(spoken).containsExactly(
                "Token number 0 1 2 is ready.",
                "Token number 0 1 2 is ready.");
    }

    @Test
    void theWorkerThreadSpeaksAQueuedSentenceAfterStart() throws Exception {
        AnnouncementServiceImpl service = new AnnouncementServiceImpl(gateway);
        service.start();
        try {
            service.announce(5);
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline && spoken.isEmpty()) {
                Thread.sleep(20);
            }
            assertThat(spoken).containsExactly("Token number 0 0 5 is ready.");
        } finally {
            service.stop();
        }
    }
}
