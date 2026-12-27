package com.logisticfleet.simulationservice;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;

import static java.nio.file.StandardOpenOption.*;

// The simulation is single-writer. Separate the roaming clock from assignment commits.
@Component
@Profile("trip-workers")
final class SimulationStore {
    private final JsonMapper json;
    private final Path directory;
    private final FileChannel lock;

    SimulationStore(JsonMapper json, @Value("${simulation.state-directory}") String root) throws IOException {
        this.json = json;
        directory = Files.createDirectories(Path.of(root).toAbsolutePath().normalize());
        lock = FileChannel.open(directory.resolve("worker.lock"), CREATE, WRITE);
        try {
            if (lock.tryLock() == null) throw new IOException("Simulation already running in " + directory);
        } catch (IOException | RuntimeException e) {
            lock.close();
            throw e;
        }
    }

    <T> T read(String name, Class<T> type) {
        try {
            return json.readValue(Files.readAllBytes(directory.resolve(name)), type);
        } catch (NoSuchFileException missing) {
            return null;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    synchronized void save(String name, Object value) {
        Path temp = directory.resolve(name + ".tmp");
        try {
            var data = ByteBuffer.wrap(json.writeValueAsBytes(value));
            try (var file = FileChannel.open(temp, CREATE, TRUNCATE_EXISTING, WRITE)) {
                while (data.hasRemaining()) file.write(data);
                file.force(true);
            }
            Files.move(temp, directory.resolve(name), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to checkpoint " + name, e);
        }
    }

    @PreDestroy
    synchronized void close() throws IOException {
        lock.close();
    }
}
