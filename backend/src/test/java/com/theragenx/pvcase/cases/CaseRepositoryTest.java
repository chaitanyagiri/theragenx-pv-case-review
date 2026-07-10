package com.theragenx.pvcase.cases;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.theragenx.pvcase.cases.model.CaseRecord;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class CaseRepositoryTest {

    private CaseRecord version(int v) {
        return new CaseRecord("C-1", v, null, null, null, List.of(), Map.of());
    }

    @Test
    void concurrentAppendsNeverLoseAVersion() throws InterruptedException {
        CaseRepository repository = new CaseRepository();
        repository.appendVersion("C-1", current -> version(1));

        int writers = 64;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(writers);
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            for (int i = 0; i < writers; i++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        // read-modify-write: exactly the shape that loses updates
                        // if appendVersion is not atomic per key
                        repository.appendVersion("C-1", current -> version(current.version() + 1));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertTrue(done.await(10, TimeUnit.SECONDS), "writers must finish");
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1 + writers, repository.findCurrent("C-1").orElseThrow().version(),
                "every concurrent append must be reflected — a lower number means lost updates");
    }
}
