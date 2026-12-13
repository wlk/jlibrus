package io.github.wlk.jlibrus.client.session;

import io.github.wlk.jlibrus.client.LibrusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.function.BinaryOperator;

/**
 * How long password logins are held back after Librus rejected one, so a wrong password never hammers Librus. A
 * rejection (wrong password, captcha) blocks every login for {@link #FIRST}, each further one twice as long up to
 * {@link #MAX}; an outage or an odd answer does not count, so the next call may try again at once.
 *
 * @param blockedUntil no password login before this instant
 * @param next         how long the next rejection blocks
 * @param failure      the rejection repeated to callers while blocked; null in {@link #NONE}, which blocks nothing
 */
record LoginBackoff(Instant blockedUntil, Duration next, LibrusException failure) {

    static final Duration FIRST = Duration.ofMinutes(5);
    static final Duration MAX = Duration.ofHours(2);
    /** No rejection since the last successful login. */
    static final LoginBackoff NONE = new LoginBackoff(Instant.MIN, FIRST, null);

    private static final BinaryOperator<Duration> SHORTER = BinaryOperator.minBy(Comparator.naturalOrder());

    /** Whether a password login at {@code now} must not be tried; then {@link #failure} says why. */
    boolean blocks(Instant now) {
        return now.isBefore(blockedUntil);
    }

    /** The backoff after a login at {@code now} failed with {@code e}: longer for a rejection, unchanged otherwise. */
    LoginBackoff after(LibrusException e, Instant now) {
        if (!isRejection(e)) {
            return this;
        }
        return new LoginBackoff(now.plus(next), SHORTER.apply(next.multipliedBy(2), MAX), e);
    }

    private static boolean isRejection(LibrusException e) {
        return e instanceof LibrusException.InvalidCredentials || e instanceof LibrusException.CaptchaRequired;
    }
}
