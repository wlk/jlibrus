package io.github.wlk.jlibrus.server.domain.account;

import io.github.wlk.jlibrus.client.LibrusException;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Optional;

/**
 * A run of syncs that all found a child's Librus login rejected. Any other outcome of a sync ends the run (a login
 * that worked, an outage, any other failure), and so does a gap between two syncs longer than allowed (the server
 * was down), so the run's length is time actually seen rejected: a wrong password, not two short lockouts.
 *
 * @param since the first sync of the run
 * @param last  the latest sync of the run
 */
public record RejectedLogin(Instant since, Instant last) {

    public RejectedLogin {
        Objects.requireNonNull(since, "since");
        Objects.requireNonNull(last, "last");
        if (last.isBefore(since)) {
            throw new IllegalArgumentException("A run cannot end before it starts");
        }
    }

    /**
     * Whether Librus refused the login itself (wrong password, too many attempts, a locked account, a captcha),
     * rather than failing to answer. The client cannot tell a wrong password from a temporary refusal.
     */
    public static boolean isRejection(LibrusException failure) {
        return failure instanceof LibrusException.InvalidCredentials
                || failure instanceof LibrusException.CaptchaRequired;
    }

    /** The run after a sync at {@code now} that found the login {@code rejected} or not. */
    public static Optional<RejectedLogin> after(Optional<RejectedLogin> run, boolean rejected, Instant now,
                                                Duration maxGap) {
        if (!rejected) {
            return Optional.empty();
        }
        RejectedLogin continued = run.filter(r -> r.isCurrentAt(now, maxGap)).orElse(new RejectedLogin(now, now));
        return Optional.of(new RejectedLogin(continued.since, now));
    }

    /** How long the login has been seen rejected. */
    public Duration length() {
        return Duration.between(since, last);
    }

    /**
     * How long the login has been seen rejected, as far as that still says something at {@code now}: nothing once
     * syncs stopped seeing it for longer than {@code maxGap} (the server was down, or sync fails for another
     * reason), or when {@code now} is before the last sync.
     */
    public Duration lengthAsOf(Instant now, Duration maxGap) {
        return isCurrentAt(now, maxGap) ? length() : Duration.ZERO;
    }

    private boolean isCurrentAt(Instant now, Duration maxGap) {
        return !now.isBefore(last) && !now.isAfter(last.plus(maxGap));
    }

    /** The stored form: {@code <since> <last>}. */
    public String encode() {
        return since + " " + last;
    }

    /** Reads a stored run back; a value that is not one reads as none. */
    public static Optional<RejectedLogin> decode(String stored) {
        String[] parts = stored.strip().split(" ", -1);
        if (parts.length != 2) {
            return Optional.empty();
        }
        try {
            return Optional.of(new RejectedLogin(Instant.parse(parts[0]), Instant.parse(parts[1])));
        } catch (DateTimeParseException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
