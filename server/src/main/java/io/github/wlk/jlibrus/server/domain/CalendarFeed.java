package io.github.wlk.jlibrus.server.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * A read-only iCalendar feed reachable without login via its secret token.
 *
 * @param childIds       children included; empty means all children
 * @param types    entry types exported (only calendar types make sense)
 */
public record CalendarFeed(String id, String name, String token, Set<String> childIds, Set<EntryType> types,
                           Instant createdAt) implements ChildScoped {

    public static final int MAX_NAME_LENGTH = 200;

    public CalendarFeed {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(createdAt, "createdAt");
        if (name == null || name.isBlank() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Feed name must be 1-" + MAX_NAME_LENGTH + " characters");
        }
        if (!SecretTokens.looksValid(token)) {
            throw new IllegalArgumentException("Invalid feed token");
        }
        childIds = Set.copyOf(childIds);
        types = Set.copyOf(types);
    }

    /** Whether a calendar drawn for {@code other} is also this feed's calendar: same name, children and types. */
    public boolean drawsLike(CalendarFeed other) {
        return name.equals(other.name) && childIds.equals(other.childIds) && types.equals(other.types);
    }

    public CalendarFeed withToken(String newToken) {
        return new CalendarFeed(id, name, newToken, childIds, types, createdAt);
    }
}
