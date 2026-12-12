package io.github.wlk.jlibrus.client.session;

import io.github.wlk.jlibrus.client.LibrusException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The pure login backoff policy: what blocks, for how long, and what does not count. */
class LoginBackoffTest {

    private static final Instant NOW = Instant.parse("2026-11-23T08:00:00Z");
    private static final LibrusException WRONG_PASSWORD = new LibrusException.InvalidCredentials("wrong password");

    @Test
    void noRejectionBlocksNothing() {
        assertThat(LoginBackoff.NONE.blocks(NOW)).isFalse();
        assertThat(LoginBackoff.NONE.blocks(Instant.MIN)).isFalse();
    }

    @Test
    void aRejectionBlocksForTheFirstBackoffAndRemembersWhy() {
        LoginBackoff rejected = LoginBackoff.NONE.after(WRONG_PASSWORD, NOW);

        assertThat(rejected.blocks(NOW)).isTrue();
        assertThat(rejected.blocks(NOW.plus(LoginBackoff.FIRST).minusSeconds(1))).isTrue();
        assertThat(rejected.blocks(NOW.plus(LoginBackoff.FIRST))).isFalse();
        assertThat(rejected.failure()).isSameAs(WRONG_PASSWORD);
    }

    @Test
    void aCaptchaBlocksLikeAWrongPassword() {
        LibrusException captcha = new LibrusException.CaptchaRequired("captcha");

        assertThat(LoginBackoff.NONE.after(captcha, NOW).blocks(NOW)).isTrue();
    }

    @Test
    void eachFurtherRejectionBlocksTwiceAsLongUpToTwoHours() {
        LoginBackoff backoff = LoginBackoff.NONE;
        Instant at = NOW;
        List<Duration> blocked = new ArrayList<>();
        for (int attempt = 0; attempt < 7; attempt++) {
            backoff = backoff.after(WRONG_PASSWORD, at);
            blocked.add(Duration.between(at, backoff.blockedUntil()));
            at = backoff.blockedUntil();
        }

        assertThat(blocked).extracting(Duration::toMinutes).containsExactly(5L, 10L, 20L, 40L, 80L, 120L, 120L);
        assertThat(LoginBackoff.MAX).isEqualTo(Duration.ofHours(2));
    }

    @Test
    void outagesAndProtocolErrorsDoNotBackOff() {
        LoginBackoff rejected = LoginBackoff.NONE.after(WRONG_PASSWORD, NOW);

        assertThat(LoginBackoff.NONE.after(new LibrusException.ServiceUnavailable("down"), NOW))
                .isEqualTo(LoginBackoff.NONE);
        assertThat(rejected.after(new LibrusException.ProtocolError("odd answer"), NOW.plusSeconds(60)))
                .isEqualTo(rejected);
    }
}
