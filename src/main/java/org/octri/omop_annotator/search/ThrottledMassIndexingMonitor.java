package org.octri.omop_annotator.search;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.LongSupplier;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.hibernate.search.mapper.pojo.massindexing.MassIndexingMonitor;
import org.springframework.util.Assert;

/**
 * MassIndexingMonitor that logs progress at most once per configured interval
 *
 * Hibernate Search invokes the progress callbacks from several loader threads concurrently, so counters are kept in
 * {@link LongAdder}s and the decision to log is made with a compare-and-set so only one thread logs per interval.
 *
 * Note: Progress is only reported when Hibernate Search reports activity; a stalled indexer stops logging.
 */
public class ThrottledMassIndexingMonitor implements MassIndexingMonitor {

    private static final Log log = LogFactory.getLog(ThrottledMassIndexingMonitor.class);

    private final String label;
    private final long intervalNanos;
    private final LongSupplier nanoClock;
    private final long startNanos;
    private final AtomicLong nextLogNanos;

    private final LongAdder entitiesLoaded = new LongAdder();
    private final LongAdder documentsBuilt = new LongAdder();
    private final LongAdder documentsAdded = new LongAdder();

    /**
     * @param label
     *            - prefix identifying the indexer in log messages, e.g. "Indexer batch 2/10"
     * @param interval
     *            - minimum time between progress messages
     */
    public ThrottledMassIndexingMonitor(String label, Duration interval) {
        this(label, interval, System::nanoTime);
    }

    ThrottledMassIndexingMonitor(String label, Duration interval, LongSupplier nanoClock) {
        Assert.notNull(label, "label required");
        Assert.notNull(interval, "interval required");
        Assert.isTrue(interval.isPositive(), "interval must be positive");
        this.label = label;
        this.intervalNanos = interval.toNanos();
        this.nanoClock = nanoClock;
        this.startNanos = nanoClock.getAsLong();
        this.nextLogNanos = new AtomicLong(startNanos + intervalNanos);
    }

    @Override
    public void entitiesLoaded(long increment) {
        entitiesLoaded.add(increment);
        logIfDue();
    }

    @Override
    public void documentsBuilt(long increment) {
        documentsBuilt.add(increment);
        logIfDue();
    }

    @Override
    public void documentsAdded(long increment) {
        documentsAdded.add(increment);
        logIfDue();
    }

    @Override
    public void indexingCompleted() {
        log.info(summary("completed", nanoClock.getAsLong()));
    }

    private void logIfDue() {
        long now = nanoClock.getAsLong();
        long next = nextLogNanos.get();
        if (now - next >= 0 && nextLogNanos.compareAndSet(next, now + intervalNanos)) {
            log.info(summary("progress", now));
        }
    }

    private String summary(String event, long nowNanos) {
        long elapsedNanos = Math.max(nowNanos - startNanos, 0);
        long added = documentsAdded.sum();
        double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
        double rate = elapsedSeconds > 0 ? added / elapsedSeconds : 0;
        return String.format("%s %s: %,d entities loaded, %,d documents built, %,d documents added; "
                + "elapsed %s (%.2f documents/s)",
                label, event, entitiesLoaded.sum(), documentsBuilt.sum(), added, formatElapsed(elapsedNanos), rate);
    }

    private static String formatElapsed(long nanos) {
        long totalSeconds = TimeUnit.NANOSECONDS.toSeconds(nanos);
        return String.format("%dh %02dm %02ds", totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60);
    }
}
