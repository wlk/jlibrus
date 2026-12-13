package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.server.domain.summary.Frequency;
import io.github.wlk.jlibrus.server.domain.summary.SummaryRun;
import io.github.wlk.jlibrus.server.domain.summary.SummaryWindow;
import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * What summaries keep between ticks and restarts, in {@code app_setting}: per frequency, the run that is not finished
 * ({@code summary.<frequency>.run}) and where "new" of the last run ended ({@code summary.<frequency>.until}). A
 * stored value that cannot be read is dropped and reads as absent, so it cannot stop a frequency for good. When each
 * is written is decided by {@link SummaryService}.
 */
final class SummaryRunStore {

    private static final Logger LOG = Logger.getLogger(SummaryRunStore.class);

    private final SettingRepository settings;

    SummaryRunStore(SettingRepository settings) {
        this.settings = settings;
    }

    /** The run of {@code frequency} that is not finished, if one is stored. */
    Optional<SummaryRun> pending(Frequency frequency) {
        return readable(runKey(frequency), value -> SummaryRun.decode(frequency, value),
                "an unfinished run, if there was one, is not retried");
    }

    /** Stores {@code run} as the unfinished run of its frequency, replacing the one before. */
    void store(SummaryRun run) {
        settings.put(runKey(run.frequency()), run.encode());
    }

    /** The run of {@code frequency} is finished or given up: none is pending. */
    void finish(Frequency frequency) {
        settings.remove(runKey(frequency));
    }

    /** Where "new" of the last run of {@code frequency} ended; absent before the first. */
    Optional<Instant> until(Frequency frequency) {
        return readable(untilKey(frequency), SummaryRun::decodeInstant,
                "the next summary covers one period only, so entries noticed before it may never be mailed");
    }

    /** Moves the end of "new" of {@code frequency} to the end of {@code window} (never backwards). */
    void advanceUntil(Frequency frequency, SummaryWindow window) {
        settings.put(untilKey(frequency), window.advance(until(frequency).orElse(null)).toString());
    }

    private <T> Optional<T> readable(String key, Function<String, Optional<T>> decode, String consequence) {
        Optional<String> stored = settings.get(key);
        Optional<T> value = stored.flatMap(decode);
        if (stored.isPresent() && value.isEmpty()) {
            LOG.warnf("Dropping unreadable stored setting %s (%s): %s", key, consequence, stored.get());
            settings.remove(key);
        }
        return value;
    }

    private static String untilKey(Frequency frequency) {
        return settingKey(frequency, "until");
    }

    private static String runKey(Frequency frequency) {
        return settingKey(frequency, "run");
    }

    private static String settingKey(Frequency frequency, String name) {
        return "summary." + frequency.name().toLowerCase(Locale.ROOT) + "." + name;
    }
}
