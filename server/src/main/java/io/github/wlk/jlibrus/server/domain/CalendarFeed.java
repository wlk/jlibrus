package io.github.wlk.jlibrus.server.domain;

import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources;
import io.github.wlk.jlibrus.server.domain.ical.CalendarItem;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A read-only iCalendar feed reachable without login via its secret token.
 *
 * @param childIds       children included; empty means all children
 * @param types    entry types exported (only calendar types make sense)
 */
public record CalendarFeed(String id, String name, String token, Set<String> childIds, Set<EntryType> types,
                           Instant createdAt) implements ChildScoped {

    public static final int MAX_NAME_LENGTH = 200;
    /** The name of the feed made on first start. */
    static final String INITIAL_NAME = "Librus";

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

    /** The feed made on first start: every child, every calendar type except daily lessons (too many events). */
    public static CalendarFeed initial(String id, String token, Instant createdAt) {
        Set<EntryType> types = EntryType.calendarTypes().stream().filter(type -> type != EntryType.LESSON)
                .collect(Collectors.toUnmodifiableSet());
        return new CalendarFeed(id, INITIAL_NAME, token, Set.of(), types, createdAt);
    }

    /** The types a feed exports out of {@code types}: those with a date worth a calendar; at least one. */
    public static Set<EntryType> calendarOnly(Set<EntryType> types) {
        Set<EntryType> calendar = types.stream().filter(EntryType::isCalendar).collect(Collectors.toUnmodifiableSet());
        if (calendar.isEmpty()) {
            throw new IllegalArgumentException("Choose at least one calendar entry type");
        }
        return calendar;
    }

    /** Whether a calendar drawn for {@code other} is also this feed's calendar: same name, children and types. */
    public boolean drawsLike(CalendarFeed other) {
        return name.equals(other.name) && childIds.equals(other.childIds) && types.equals(other.types);
    }

    public CalendarFeed withToken(String newToken) {
        return new CalendarFeed(id, name, newToken, childIds, types, createdAt);
    }

    /**
     * The events of this feed from the agendas read, in their order: the items of its types. In a feed of several
     * children ({@code severalChildren}) each event's title starts with its child's name.
     */
    public List<CalendarItem> events(List<FeedSources.Read> reads, boolean severalChildren) {
        return reads.stream().flatMap(read -> read.items().stream().filter(item -> types.contains(item.type()))
                .map(item -> event(item, severalChildren ? read.name() + ": " + item.title() : item.title())))
                .toList();
    }

    private static CalendarItem event(AgendaItem item, String summary) {
        return new CalendarItem(item.uid(), summary, item.detail(), item.location(), item.type().name(), item.when());
    }
}
