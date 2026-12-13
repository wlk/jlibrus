package io.github.wlk.jlibrus.server.domain.view;

import io.github.wlk.jlibrus.client.model.LuckyNumber;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * The home screen of one child.
 *
 * @param lessonsDay     the day {@code lessons} are of: today while it has lessons ahead, else the next school day
 * @param luckyNumber    today's or the next one; null when none is published
 * @param unreadMessages null when unknown or when the messages module is switched off
 */
public record Dashboard(ChildView child, LocalDate today, LocalDate lessonsDay, List<RecordViews.LessonView> lessons,
                        List<RecordViews.AgendaView> upcoming, LuckyNumber luckyNumber, Integer unreadMessages,
                        List<TimelineEntry> recent) {

    /** Recent changes a dashboard shows: of one child, or of every child together. */
    public static final int RECENT_LIMIT = 15;
    /** Items coming up are shown for a week ahead. */
    static final int UPCOMING_DAYS = 7;

    public Dashboard {
        lessons = List.copyOf(lessons);
        upcoming = List.copyOf(upcoming);
        recent = List.copyOf(recent);
    }

    /** The last day whose items the dashboard shows as coming up. */
    public static LocalDate upcomingUntil(LocalDate today) {
        return today.plusDays(UPCOMING_DAYS);
    }

    /**
     * The dashboard from a child's data: of its {@code agenda}, what is coming up other than lessons (the day of
     * lessons shows those), and the lucky number until its day has passed.
     */
    public static Dashboard of(ChildView child, LocalDate today, LocalDate lessonsDay,
                               List<RecordViews.LessonView> lessons, List<AgendaItem> agenda,
                               Optional<LuckyNumber> luckyNumber, Integer unreadMessages, List<TimelineEntry> recent) {
        List<RecordViews.AgendaView> upcoming = agenda.stream().filter(item -> item.type() != EntryType.LESSON)
                .map(RecordViews::agenda).toList();
        return new Dashboard(child, today, lessonsDay, lessons, upcoming,
                luckyNumber.filter(lucky -> !lucky.day().isBefore(today)).orElse(null), unreadMessages, recent);
    }
}
