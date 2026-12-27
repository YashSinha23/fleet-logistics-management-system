package com.logisticfleet.simulationservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SimulationStoreTest {
    @Test
    void oneWriterAndAnInterruptedReplacementPreserveTheLastCommit(@TempDir Path directory) throws Exception {
        var json = JsonMapper.builder().build();
        var store = new SimulationStore(json, directory.toString());
        try {
            assertThrows(OverlappingFileLockException.class, () -> new SimulationStore(json, directory.toString()));
            assertNull(store.read("sample.json", Point.class));
            store.save("sample.json", new Point(40.75, -73.98));
            Files.writeString(directory.resolve("sample.json.tmp"), "{");
            assertEquals(new Point(40.75, -73.98), store.read("sample.json", Point.class));
        } finally {
            store.close();
        }
    }
}
