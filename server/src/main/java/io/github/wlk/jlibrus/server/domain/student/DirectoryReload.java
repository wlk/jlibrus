package io.github.wlk.jlibrus.server.domain.student;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/**
 * The last time a child's {@link Directory} was loaded again because of gaps.
 *
 * @param leftOpen the gaps that were still there afterwards: Librus does not list these ids, or refused the list
 */
public record DirectoryReload(Instant at, Set<DirectoryGap> leftOpen) {

    /** A refused list may answer later, so gaps left open are tried again, but Librus must not be asked at every sync. */
    static final Duration RETRY = Duration.ofHours(1);
    public static final DirectoryReload NONE = new DirectoryReload(Instant.EPOCH, Set.of());

    public DirectoryReload {
        leftOpen = Set.copyOf(leftOpen);
    }

    /** Whether loading again may close one of {@code gaps}: at once for a new gap, after a while for one left open. */
    public boolean anotherMayHelp(Set<DirectoryGap> gaps, Instant now) {
        return !leftOpen.containsAll(gaps) || (!gaps.isEmpty() && at.plus(RETRY).isBefore(now));
    }
}
