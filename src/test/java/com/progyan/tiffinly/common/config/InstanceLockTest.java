package com.progyan.tiffinly.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** One lock per data directory: a second holder is refused, a stale file is not. */
class InstanceLockTest {

    @TempDir
    Path tempDir;

    @Test
    void secondLockOnTheSameDirectoryIsRejected() {
        try (InstanceLock held = InstanceLock.acquire(tempDir)) {
            assertThatThrownBy(() -> InstanceLock.acquire(tempDir))
                    .isInstanceOf(InstanceAlreadyRunningException.class)
                    .hasMessageContaining(InstanceLock.FILE_NAME);
        }
    }

    @Test
    void lockCanBeTakenAgainAfterTheFirstOneCloses() {
        InstanceLock.acquire(tempDir).close();

        try (InstanceLock second = InstanceLock.acquire(tempDir)) {
            assertThat(second.file()).exists();
        }
    }

    @Test
    void aStaleLockFileDoesNotBlockStartup() throws IOException {
        // A crash leaves the file behind; the operating system dropped the lock.
        Files.writeString(tempDir.resolve(InstanceLock.FILE_NAME), "left by an earlier run");

        try (InstanceLock lock = InstanceLock.acquire(tempDir)) {
            assertThat(lock.file()).exists();
        }
    }

    @Test
    void differentDirectoriesDoNotBlockEachOther() throws IOException {
        Path other = tempDir.resolve("other");
        Files.createDirectories(other);

        try (InstanceLock first = InstanceLock.acquire(tempDir);
             InstanceLock second = InstanceLock.acquire(other)) {
            assertThat(first.file()).isNotEqualTo(second.file());
        }
    }
}
