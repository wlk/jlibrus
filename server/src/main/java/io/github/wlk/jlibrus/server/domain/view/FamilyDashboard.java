package io.github.wlk.jlibrus.server.domain.view;

import io.github.wlk.jlibrus.client.model.LuckyNumber;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.view.RecordViews.AgendaView;
import io.github.wlk.jlibrus.server.domain.view.RecordViews.LessonView;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;

/**
 * The dashboard of every child on one screen, so nobody has to switch children to see what is happening: each
 * child's own day, then what is coming up and what changed for any of them, as one list each.
 *
 * @param children each child's own part, in the order given
 * @param upcoming every child's coming items by start (whole days first, then by time), each naming its child
 * @param recent   every child's recent changes, newest first
 */
public record FamilyDashboard(LocalDate today, List<ChildDay> children, List<ChildAgenda> upcoming,
                              List<TimelineEntry> recent) {

    private static final Comparator<ChildAgenda> BY_START = Comparator
            .comparing((ChildAgenda agenda) -> agenda.item().start())
            .thenComparing(agenda -> agenda.item().startTime(), Comparator.nullsFirst(Comparator.<LocalTime>naturalOrder()));

    public FamilyDashboard {
        children = List.copyOf(children);
        upcoming = List.copyOf(upcoming);
        recent = List.copyOf(recent);
    }

    /** One child's dashboard, or why it could not be read. */
    public sealed interface Source permits Read, Failed {
    }

    /** A child whose dashboard was read. */
    public record Read(Dashboard dashboard) implements Source {
    }

    /** A child whose dashboard could not be read, and why; it is still shown, so it is not missed. */
    public record Failed(ChildView child, String reason) implements Source {
    }

    /**
     * One child's part: its day of lessons, lucky number and unread messages as in {@link Dashboard}, or only
     * {@code error} when it could not be read.
     */
    public record ChildDay(ChildView child, LocalDate lessonsDay, List<LessonView> lessons, LuckyNumber luckyNumber,
                           Integer unreadMessages, String error) {
        public ChildDay {
            lessons = List.copyOf(lessons);
        }

        static ChildDay of(Source source) {
            return switch (source) {
                case Read(Dashboard d) -> new ChildDay(d.child(), d.lessonsDay(), d.lessons(), d.luckyNumber(),
                        d.unreadMessages(), null);
                case Failed(ChildView child, String reason) -> new ChildDay(child, null, List.of(), null, null, reason);
            };
        }
    }

    /** A coming item of one child. */
    public record ChildAgenda(String childId, AgendaView item) {
    }

    /** The children's dashboards as one; {@code recentLimit} counts the recent changes of all of them together. */
    public static FamilyDashboard combine(LocalDate today, List<Source> sources, int recentLimit) {
        List<Dashboard> read = sources.stream()
                .<Dashboard>mapMulti((source, keep) -> {
                    if (source instanceof Read(Dashboard dashboard)) {
                        keep.accept(dashboard);
                    }
                }).toList();
        List<ChildAgenda> upcoming = read.stream()
                .flatMap(d -> d.upcoming().stream().map(item -> new ChildAgenda(d.child().id(), item)))
                .sorted(BY_START).toList();
        List<TimelineEntry> recent = read.stream().flatMap(d -> d.recent().stream())
                .sorted(Comparator.comparing(TimelineEntry::noticedAt).reversed()).limit(recentLimit).toList();
        return new FamilyDashboard(today, sources.stream().map(ChildDay::of).toList(), upcoming, recent);
    }
}
