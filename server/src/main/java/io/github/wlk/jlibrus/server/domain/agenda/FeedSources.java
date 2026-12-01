package io.github.wlk.jlibrus.server.domain.agenda;

import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.server.domain.account.RejectedLogin;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Which children a calendar feed is drawn from when some of their Librus accounts fail. Calendar apps delete every
 * event a feed stops listing, so a feed is drawn only when that cannot delete events by mistake.
 */
public final class FeedSources {

    /** One included child's agenda, or why it could not be read. */
    public sealed interface Source permits Read, Failed {
    }

    /** A child whose agenda was read. */
    public record Read(String childId, String name, List<AgendaItem> items) implements Source {
        public Read {
            items = List.copyOf(items);
        }
    }

    /**
     * A child whose agenda could not be read.
     *
     * @param temporary whether Librus may answer again by itself, as opposed to a failure that lasts until someone
     *                  acts (see {@link #failed})
     */
    public record Failed(String childId, boolean temporary, String reason) implements Source {
    }

    private FeedSources() {
    }

    /**
     * The child whose agenda failed with {@code failure}, whose login syncs have seen rejected for
     * {@code rejectedFor} (see {@link RejectedLogin}). Leaving a child out deletes its events from every subscribed
     * calendar, so only a rejection seen for {@code leaveOutAfter} lasts; Librus also rejects logins for a while
     * (too many attempts, a temporarily locked account). Anything else counts as temporary, including a module
     * answering 401/403/404 (a proxy, a rate limiter or a Librus deploy can cause that).
     */
    public static Failed failed(String childId, LibrusException failure, Duration rejectedFor, Duration leaveOutAfter) {
        boolean lasting = RejectedLogin.isRejection(failure) && rejectedFor.compareTo(leaveOutAfter) >= 0;
        return new Failed(childId, !lasting, failure.getMessage());
    }

    /**
     * The child whose agenda was read while Librus refused a calendar module that answered recently: what was read
     * may miss events, and drawing it would delete them from every subscribed calendar. Temporary: the module
     * answers again, or stays away long enough to count as switched off.
     */
    public static Failed incomplete(String childId) {
        return new Failed(childId, true, "a calendar module that answered recently was refused");
    }

    /**
     * The child whose agenda failed with an error the server did not expect (a bug, an answer it cannot read).
     * Temporary: a fix or a change at Librus makes it readable again, and leaving it out would delete its events.
     * Only the kind of error is kept; its message may quote Librus data.
     */
    public static Failed unexpected(String childId, RuntimeException error) {
        return new Failed(childId, true, "unexpected " + error.getClass().getSimpleName());
    }

    /**
     * The agendas to draw the feed from, or empty when it must not be drawn now (the last good calendar or
     * "unavailable" is served instead):
     * <ul>
     *   <li>any temporary failure: Librus may answer soon, and leaving the child out would delete its events;</li>
     *   <li>every included child failing for good: an empty calendar would delete every event;</li>
     *   <li>otherwise the children that were read, leaving out those failing for good, so the others stay
     *   current.</li>
     * </ul>
     */
    public static Optional<List<Read>> usable(List<Source> sources) {
        boolean temporary = sources.stream().anyMatch(source -> source instanceof Failed failed && failed.temporary());
        List<Read> read = sources.stream().filter(Read.class::isInstance).map(Read.class::cast).toList();
        if (temporary || (read.isEmpty() && !sources.isEmpty())) {
            return Optional.empty();
        }
        return Optional.of(read);
    }
}
