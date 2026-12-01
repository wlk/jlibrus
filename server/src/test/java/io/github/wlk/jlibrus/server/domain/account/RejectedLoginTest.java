package io.github.wlk.jlibrus.server.domain.account;

import io.github.wlk.jlibrus.client.LibrusException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RejectedLoginTest {

    private static final Instant T0 = Instant.parse("2026-11-23T08:00:00Z");
    private static final Duration SYNC = Duration.ofMinutes(15);
    private static final Duration MAX_GAP = Duration.ofHours(1);

    @Test
    void onlyARefusedLoginOrACaptchaIsARejection() {
        assertThat(RejectedLogin.isRejection(new LibrusException.InvalidCredentials("too many attempts"))).isTrue();
        assertThat(RejectedLogin.isRejection(new LibrusException.CaptchaRequired("captcha"))).isTrue();
        assertThat(RejectedLogin.isRejection(new LibrusException.ServiceUnavailable("down"))).isFalse();
        assertThat(RejectedLogin.isRejection(new LibrusException.ModuleUnavailable("403"))).isFalse();
    }

    @Test
    void rejectedSyncsAddUpToOneRun() {
        Optional<RejectedLogin> run = Optional.empty();
        for (int sync = 0; sync <= 96; sync++) {
            run = RejectedLogin.after(run, true, T0.plus(SYNC.multipliedBy(sync)), MAX_GAP);
        }

        assertThat(run).contains(new RejectedLogin(T0, T0.plus(Duration.ofHours(24))));
        assertThat(run.orElseThrow().length()).isEqualTo(Duration.ofHours(24));
    }

    @Test
    void firstRejectionStartsARunOfNoLength() {
        assertThat(RejectedLogin.after(Optional.empty(), true, T0, MAX_GAP)).contains(new RejectedLogin(T0, T0));
        assertThat(new RejectedLogin(T0, T0).length()).isZero();
    }

    @Test
    void syncThatIsNotRejectedEndsTheRun() {
        RejectedLogin run = new RejectedLogin(T0, T0.plus(Duration.ofHours(30)));

        assertThat(RejectedLogin.after(Optional.of(run), false, T0.plus(Duration.ofHours(31)), MAX_GAP)).isEmpty();
        assertThat(RejectedLogin.after(Optional.empty(), false, T0, MAX_GAP)).isEmpty();
    }

    @Test
    void gapBetweenSyncsLongerThanAllowedStartsANewRun() {
        RejectedLogin run = new RejectedLogin(T0, T0.plus(Duration.ofHours(2)));
        Instant afterDowntime = run.last().plus(MAX_GAP).plusSeconds(1);

        assertThat(RejectedLogin.after(Optional.of(run), true, afterDowntime, MAX_GAP))
                .contains(new RejectedLogin(afterDowntime, afterDowntime));
        assertThat(RejectedLogin.after(Optional.of(run), true, run.last().plus(MAX_GAP), MAX_GAP))
                .contains(new RejectedLogin(T0, run.last().plus(MAX_GAP)));
    }

    @Test
    void runCountsOnlyWhileSyncsKeepSeeingIt() {
        RejectedLogin run = new RejectedLogin(T0, T0.plus(Duration.ofHours(30)));

        assertThat(run.lengthAsOf(run.last(), MAX_GAP)).isEqualTo(Duration.ofHours(30));
        assertThat(run.lengthAsOf(run.last().plus(MAX_GAP), MAX_GAP)).isEqualTo(Duration.ofHours(30));
        assertThat(run.lengthAsOf(run.last().plus(MAX_GAP).plusSeconds(1), MAX_GAP)).as("syncs stopped").isZero();
        assertThat(run.lengthAsOf(run.last().minusSeconds(1), MAX_GAP)).as("clock set back").isZero();
    }

    @Test
    void syncDatedBeforeTheRunsLastStartsANewRun() {
        RejectedLogin run = new RejectedLogin(T0, T0.plus(Duration.ofHours(2)));
        Instant clockSetBack = run.last().minusSeconds(1);

        assertThat(RejectedLogin.after(Optional.of(run), true, clockSetBack, MAX_GAP))
                .contains(new RejectedLogin(clockSetBack, clockSetBack));
        assertThat(RejectedLogin.after(Optional.of(run), true, run.last(), MAX_GAP))
                .contains(run);
    }

    @Test
    void storedRunReadsBackUnchanged() {
        RejectedLogin run = new RejectedLogin(T0, T0.plus(Duration.ofHours(3)));

        assertThat(RejectedLogin.decode(run.encode())).contains(run);
    }

    @Test
    void malformedStoredRunReadsAsNone() {
        assertThat(RejectedLogin.decode("")).isEmpty();
        assertThat(RejectedLogin.decode("garbage")).isEmpty();
        assertThat(RejectedLogin.decode(T0.toString())).isEmpty();
        assertThat(RejectedLogin.decode(T0 + " " + T0 + " " + T0)).isEmpty();
        assertThat(RejectedLogin.decode("yesterday " + T0)).isEmpty();
        assertThat(RejectedLogin.decode(T0 + " " + T0.minusSeconds(1))).isEmpty();
    }

    @Test
    void runCannotEndBeforeItStarts() {
        assertThatThrownBy(() -> new RejectedLogin(T0, T0.minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
