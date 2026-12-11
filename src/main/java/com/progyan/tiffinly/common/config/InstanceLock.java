package com.progyan.tiffinly.common.config;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * One operating-system lock per data directory.
 *
 * <p>Two copies of the app must not share the same data directory: they would
 * both write the SQLite file, both take the printer spool and both speak. The
 * lock is an exclusive {@link FileLock} on {@code tiffinly.lock} in that
 * directory. The operating system releases it when the process ends, including
 * after a crash or a power cut, so a stale file never blocks the next start.
 */
public final class InstanceLock implements AutoCloseable {

    /** Name of the lock file inside the data directory. */
    public static final String FILE_NAME = "tiffinly.lock";

    private final Path file;
    private final FileChannel channel;
    private final FileLock lock;

    private InstanceLock(Path file, FileChannel channel, FileLock lock) {
        this.file = file;
        this.channel = channel;
        this.lock = lock;
    }

    /**
     * Takes the lock for one data directory.
     *
     * @throws InstanceAlreadyRunningException when another process, or another
     *         copy in this process, already holds it
     * @throws IllegalStateException when the lock file cannot be opened or locked
     */
    public static InstanceLock acquire(Path dataDir) {
        Path directory = dataDir.toAbsolutePath().normalize();
        Path file = directory.resolve(FILE_NAME);
        FileChannel channel = null;
        try {
            Files.createDirectories(directory);
            channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock lock = channel.tryLock();
            if (lock == null) {
                closeQuietly(channel);
                throw new InstanceAlreadyRunningException(file);
            }
            return new InstanceLock(file, channel, lock);
        } catch (OverlappingFileLockException taken) {
            closeQuietly(channel);
            throw new InstanceAlreadyRunningException(file);
        } catch (IOException failure) {
            closeQuietly(channel);
            throw new IllegalStateException("Cannot lock " + file, failure);
        }
    }

    /** The lock file; it stays on disk after the app closes and holds no lock. */
    public Path file() {
        return file;
    }

    @Override
    public void close() {
        try {
            lock.release();
        } catch (IOException ignored) {
            // The channel close below also releases the lock.
        }
        closeQuietly(channel);
    }

    private static void closeQuietly(FileChannel channel) {
        if (channel == null) {
            return;
        }
        try {
            channel.close();
        } catch (IOException ignored) {
            // Nothing can be done and the lock goes with the process.
        }
    }
}
