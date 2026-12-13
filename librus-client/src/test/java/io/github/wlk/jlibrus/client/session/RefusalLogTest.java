package io.github.wlk.jlibrus.client.session;

import io.github.wlk.jlibrus.client.SettableClock;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Telling a stray refusal from a switched-off module, per resource and over time. */
class RefusalLogTest {

    private static final String WEEK_1 = "Timetables?weekStart=2026-11-23";
    private static final String WEEK_2 = "Timetables?weekStart=2026-11-30";
    private static final Duration WINDOW = RefusalLog.STRAY_REFUSAL_WINDOW;

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-25T08:00:00Z"));
    private final RefusalLog log = new RefusalLog(new SettableClock(now));

    private void later(Duration duration) {
        now.set(now.get().plus(duration));
    }

    @Test
    void refusalOfAModuleThatNeverAnsweredMeansSwitchedOff() {
        log.refused("Notes");

        assertThat(log.refusedAfterAnswering("Notes")).isFalse();
        assertThat(log.refusedAfterAnswering("Grades")).as("never read").isFalse();
    }

    @Test
    void refusalAfterAnAnswerIsStrayUntilTheResourceAnswersAgain() {
        log.answered("Notes");
        assertThat(log.refusedAfterAnswering("Notes")).as("answering is not a refusal").isFalse();

        log.refused("Notes");
        assertThat(log.refusedAfterAnswering("Notes")).isTrue();

        log.answered("Notes");
        assertThat(log.refusedAfterAnswering("Notes")).isFalse();
    }

    @Test
    void anAnswerOfAnotherModuleDoesNotCount() {
        log.answered("Grades");
        log.refused("Notes");

        assertThat(log.refusedAfterAnswering("Notes")).isFalse();
    }

    @Test
    void everyWeekOfATimetableIsOneModuleButKeepsItsOwnRefusal() {
        log.answered(WEEK_1);
        log.refused(WEEK_2);

        assertThat(log.refusedAfterAnswering(WEEK_2)).as("the module answered for another week").isTrue();
        assertThat(log.refusedAfterAnswering(WEEK_1)).isFalse();

        log.answered(WEEK_1);
        assertThat(log.refusedAfterAnswering(WEEK_2)).as("another week answering does not clear it").isTrue();
    }

    @Test
    void theModuleMustHaveAnsweredWithinTheWindow() {
        log.answered("Notes");
        later(WINDOW.dividedBy(2));
        log.refused("Notes");

        later(WINDOW.dividedBy(2).minusSeconds(1));
        assertThat(log.refusedAfterAnswering("Notes")).isTrue();
        later(Duration.ofSeconds(1));
        assertThat(log.refusedAfterAnswering("Notes")).as("last answer a full window ago").isFalse();
    }

    @Test
    void aRefusalThatLastsTheWholeWindowMeansSwitchedOff() {
        log.answered(WEEK_1);
        log.refused(WEEK_2);
        later(WINDOW.minusHours(1));
        log.answered(WEEK_1);
        log.refused(WEEK_2);

        later(Duration.ofHours(1).minusSeconds(1));
        assertThat(log.refusedAfterAnswering(WEEK_2)).isTrue();
        later(Duration.ofSeconds(1));
        assertThat(log.refusedAfterAnswering(WEEK_2)).as("refused since the first refusal, a window ago").isFalse();
    }
}
