package org.octri.omop_annotator.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
public class ThrottledMassIndexingMonitorTest {

    private static final String LABEL = "Indexer batch 1/2";

    private final AtomicLong clock = new AtomicLong(0);

    private ThrottledMassIndexingMonitor monitor() {
        return new ThrottledMassIndexingMonitor(LABEL, Duration.ofMinutes(5), clock::get);
    }

    private static long count(CapturedOutput output, String text) {
        return output.getAll().lines().filter(line -> line.contains(text)).count();
    }

    @Test
    void doesNotLogBeforeIntervalElapses(CapturedOutput output) {
        var monitor = monitor();
        clock.set(Duration.ofMinutes(4).toNanos());
        monitor.entitiesLoaded(10);
        monitor.documentsBuilt(10);
        monitor.documentsAdded(10);

        assertThat(count(output, LABEL)).isZero();
    }

    @Test
    void logsAtMostOncePerInterval(CapturedOutput output) {
        var monitor = monitor();
        clock.set(Duration.ofMinutes(5).toNanos());
        monitor.entitiesLoaded(25);
        monitor.documentsBuilt(25);
        monitor.documentsAdded(25);

        assertThat(count(output, LABEL + " progress")).isEqualTo(1);
        assertThat(output.getAll()).contains("25 entities loaded, 0 documents built, 0 documents added")
                .contains("elapsed 0h 05m 00s");
        
        // Verify that logging is throttled until interval has passed
        monitor.documentsAdded(25);
        assertThat(count(output, LABEL + " progress")).isEqualTo(1);
        assertThat(output.getAll()).contains("25 entities loaded, 0 documents built, 0 documents added")
                .contains("elapsed 0h 05m 00s");

        // Update the clock and verify new progress log
        clock.set(Duration.ofMinutes(10).toNanos());
        monitor.documentsAdded(25);
        assertThat(count(output, LABEL + " progress")).isEqualTo(2);
        assertThat(output.getAll()).contains("25 entities loaded, 25 documents built, 75 documents added");
    }

    @Test
    void logsSummaryOnCompletion(CapturedOutput output) {
        var monitor = monitor();
        monitor.documentsAdded(1_500);
        clock.set(Duration.ofSeconds(100).toNanos());
        monitor.indexingCompleted();

        assertThat(output.getAll()).contains(LABEL + " completed")
                .contains("1,500 documents added")
                .contains("15.00 documents/s");
    }

    @Test
    void rejectsNonPositiveInterval() {
        assertThrows(IllegalArgumentException.class,
                () -> new ThrottledMassIndexingMonitor(LABEL, Duration.ZERO, clock::get));
    }
}
