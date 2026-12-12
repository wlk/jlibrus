package io.github.wlk.jlibrus.server.domain;

import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources;
import io.github.wlk.jlibrus.server.domain.ical.CalendarItem;
import io.github.wlk.jlibrus.server.domain.ical.When;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CalendarFeedTest {

    private static final String TOKEN = SecretTokens.newToken();
    private static final Instant T0 = Instant.parse("2026-11-23T08:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    @Test
    void firstFeedHasEveryChildAndEveryCalendarTypeButDailyLessons() {
        CalendarFeed feed = CalendarFeed.initial("id", TOKEN, T0);

        assertThat(feed.name()).isEqualTo("Librus");
        assertThat(feed.childIds()).as("all children").isEmpty();
        assertThat(feed.types()).containsExactlyInAnyOrder(EntryType.EVENT, EntryType.SCHOOL_TRIP, EntryType.HOMEWORK,
                EntryType.FREE_DAY, EntryType.TEACHER_ABSENCE, EntryType.PARENT_MEETING, EntryType.TIMETABLE_CHANGE);
        assertThat(feed.token()).isEqualTo(TOKEN);
        assertThat(feed.createdAt()).isEqualTo(T0);
    }

    @Test
    void feedKeepsOnlyTypesThatBelongInACalendar() {
        assertThat(CalendarFeed.calendarOnly(Set.of(EntryType.EVENT, EntryType.GRADE, EntryType.LESSON)))
                .containsExactlyInAnyOrder(EntryType.EVENT, EntryType.LESSON);
    }

    @Test
    void feedWithoutACalendarTypeIsRefused() {
        assertThatThrownBy(() -> CalendarFeed.calendarOnly(Set.of(EntryType.GRADE, EntryType.MESSAGE)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Choose at least one calendar entry type");
        assertThatThrownBy(() -> CalendarFeed.calendarOnly(Set.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void eventsAreTheAgendaItemsOfTheFeedsTypes() {
        CalendarFeed feed = feed(Set.of(EntryType.EVENT, EntryType.HOMEWORK));
        AgendaItem test = item("t", EntryType.EVENT, "Sprawdzian");
        AgendaItem lesson = item("l", EntryType.LESSON, "Matematyka");
        AgendaItem homework = item("h", EntryType.HOMEWORK, "Karta pracy");

        assertThat(feed.events(List.of(read("ola", "Ola", test, lesson, homework)), false)).containsExactly(
                new CalendarItem("t", "Sprawdzian", "detail of t", "s. 12", "EVENT", When.AllDay.single(DAY)),
                new CalendarItem("h", "Karta pracy", "detail of h", "s. 12", "HOMEWORK", When.AllDay.single(DAY)));
    }

    @Test
    void feedOfSeveralChildrenNamesTheChildInEachEvent() {
        CalendarFeed feed = feed(Set.of(EntryType.EVENT));
        List<FeedSources.Read> reads = List.of(read("ola", "Ola", item("a", EntryType.EVENT, "Sprawdzian")),
                read("janek", "Janek", item("b", EntryType.EVENT, "Kartkówka")));

        assertThat(feed.events(reads, true)).extracting(CalendarItem::summary)
                .containsExactly("Ola: Sprawdzian", "Janek: Kartkówka");
        assertThat(feed.events(reads, false)).extracting(CalendarItem::summary)
                .containsExactly("Sprawdzian", "Kartkówka");
    }

    private static CalendarFeed feed(Set<EntryType> types) {
        return new CalendarFeed("id", "Feed", TOKEN, Set.of(), types, T0);
    }

    private static FeedSources.Read read(String childId, String name, AgendaItem... items) {
        return new FeedSources.Read(childId, name, List.of(items));
    }

    private static AgendaItem item(String uid, EntryType type, String title) {
        return new AgendaItem(uid, "ola", type, title, "detail of " + uid, "Matematyka", "s. 12",
                When.AllDay.single(DAY));
    }
}
