package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.server.domain.summary.Frequency;
import io.github.wlk.jlibrus.server.domain.summary.SummaryRun;
import io.github.wlk.jlibrus.server.domain.summary.SummaryWindow;
import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SummaryRunStoreTest {

    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final Instant FIRED = Instant.parse("2026-11-23T17:00:00Z");

    private final Map<String, String> stored = new HashMap<>();
    private final SummaryRunStore runs = new SummaryRunStore(new SettingRepository(null) {
        @Override
        public Optional<String> get(String key) {
            return Optional.ofNullable(stored.get(key));
        }

        @Override
        public void put(String key, String value) {
            stored.put(key, value);
        }

        @Override
        public void remove(String key) {
            stored.remove(key);
        }
    });

    @Test
    void storedRunIsPendingUntilItIsFinished() {
        SummaryRun run = SummaryRun.scheduled(Frequency.WEEKLY, FIRED, WARSAW, null);

        runs.store(run);

        assertThat(stored).containsOnlyKeys("summary.weekly.run");
        assertThat(runs.pending(Frequency.WEEKLY)).contains(run);
        assertThat(runs.pending(Frequency.DAILY)).isEmpty();

        runs.finish(Frequency.WEEKLY);

        assertThat(runs.pending(Frequency.WEEKLY)).isEmpty();
        assertThat(stored).isEmpty();
    }

    @Test
    void endOfNewMovesToTheEndOfTheWindowServed() {
        SummaryWindow window = SummaryWindow.of(Frequency.DAILY, FIRED.atZone(WARSAW));
        assertThat(runs.until(Frequency.DAILY)).isEmpty();

        runs.advanceUntil(Frequency.DAILY, window);

        assertThat(stored).containsOnlyKeys("summary.daily.until");
        assertThat(runs.until(Frequency.DAILY)).contains(window.advance(null));
    }

    @Test
    void storedValueThatCannotBeReadIsDroppedAndReadsAsAbsent() {
        stored.put("summary.monthly.run", "garbage");
        stored.put("summary.monthly.until", "not an instant");

        assertThat(runs.pending(Frequency.MONTHLY)).isEmpty();
        assertThat(runs.until(Frequency.MONTHLY)).isEmpty();
        assertThat(stored).isEmpty();
    }
}
