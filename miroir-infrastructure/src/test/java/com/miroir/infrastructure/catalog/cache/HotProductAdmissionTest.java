package com.miroir.infrastructure.catalog.cache;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class HotProductAdmissionTest {
    @Test
    void thresholdIsPerProductAndReadsDoNotExtendTheWindow() {
        var clock = new AtomicLong();
        var admission = new HotProductAdmission(3, Duration.ofSeconds(60), 100, clock::get);
        admission.record("a");
        admission.record("b");
        admission.record("a");
        assertFalse(admission.isHot("a"));
        clock.set(Duration.ofSeconds(50).toNanos());
        admission.record("a");
        assertTrue(admission.isHot("a"));
        assertFalse(admission.isHot("b"));
        clock.set(Duration.ofSeconds(61).toNanos());
        assertFalse(admission.isHot("a"));
        admission.record("a");
        assertFalse(admission.isHot("a"));
    }

    @Test
    void manyDistinctIdsCannotGrowTheTrackingTableIndefinitely() {
        var admission = new HotProductAdmission(3, Duration.ofMinutes(1), 16);
        for (int i = 0; i < 10_000; i++) admission.record("p-" + i);
        assertTrue(admission.trackedProducts() <= 16);
    }

    @Test
    void concurrentReadsDoNotLoseTheAdmissionCount() throws Exception {
        var admission = new HotProductAdmission(100, Duration.ofMinutes(1), 100);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 100; i++) futures.add(executor.submit(() -> admission.record("p")));
            for (var future : futures) future.get();
            assertTrue(admission.isHot("p"));
            assertEquals(1, admission.trackedProducts());
        }
    }
}
