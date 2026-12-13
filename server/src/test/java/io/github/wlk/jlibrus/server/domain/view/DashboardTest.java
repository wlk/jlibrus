package io.github.wlk.jlibrus.server.domain.view;

import io.github.wlk.jlibrus.client.model.LuckyNumber;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.ical.When;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
    private static final ChildView OLA = new ChildView("ola", "Ola", "4b", "SP 7");

    @Test
    void upcomingItemsReachAWeekAhead() {
        assertThat(Dashboard.upcomingUntil(TODAY)).isEqualTo(TODAY.plusDays(7));
    }

    @Test
    void upcomingItemsLeaveOutLessonsWhichTheDayOfLessonsShows() {
        AgendaItem test = item("test", EntryType.EVENT);
        AgendaItem lesson = item("lesson", EntryType.LESSON);
        AgendaItem homework = item("homework", EntryType.HOMEWORK);

        Dashboard dashboard = dashboard(List.of(test, lesson, homework), Optional.empty());

        assertThat(dashboard.upcoming()).containsExactly(RecordViews.agenda(test), RecordViews.agenda(homework));
    }

    @Test
    void luckyNumberIsShownUntilItsDayHasPassed() {
        assertThat(dashboard(List.of(), Optional.of(new LuckyNumber(7, TODAY))).luckyNumber())
                .isEqualTo(new LuckyNumber(7, TODAY));
        assertThat(dashboard(List.of(), Optional.of(new LuckyNumber(8, TODAY.plusDays(3)))).luckyNumber())
                .as("published for the next school day").isEqualTo(new LuckyNumber(8, TODAY.plusDays(3)));
        assertThat(dashboard(List.of(), Optional.of(new LuckyNumber(9, TODAY.minusDays(1)))).luckyNumber()).isNull();
        assertThat(dashboard(List.of(), Optional.empty()).luckyNumber()).isNull();
    }

    @Test
    void dataTheDashboardDoesNotDecideIsKeptAsGiven() {
        Dashboard dashboard = dashboard(List.of(), Optional.empty());

        assertThat(dashboard.child()).isEqualTo(OLA);
        assertThat(dashboard.today()).isEqualTo(TODAY);
        assertThat(dashboard.lessonsDay()).isEqualTo(TODAY.plusDays(3));
        assertThat(dashboard.unreadMessages()).isEqualTo(2);
    }

    @Test
    void listsCannotBeChangedLaterByWhoeverMadeThemOrByWhoeverReadsThem() {
        List<RecordViews.LessonView> lessons = new ArrayList<>();
        List<RecordViews.AgendaView> upcoming = new ArrayList<>();
        List<TimelineEntry> recent = new ArrayList<>();
        Dashboard dashboard = new Dashboard(OLA, TODAY, TODAY, lessons, upcoming, null, null, recent);
        lessons.add(new RecordViews.LessonView(TODAY, 1, null, null, "Matematyka", null, null, null, null, null));
        upcoming.add(RecordViews.agenda(item("test", EntryType.EVENT)));
        recent.add(new TimelineEntry("ola", "k", EntryType.GRADE, "5", null, null, null, TODAY, null, Instant.EPOCH));

        assertThat(dashboard.lessons()).isEmpty();
        assertThat(dashboard.upcoming()).isEmpty();
        assertThat(dashboard.recent()).isEmpty();
        assertThat(dashboard.lessons()).isUnmodifiable();
        assertThat(dashboard.upcoming()).isUnmodifiable();
        assertThat(dashboard.recent()).isUnmodifiable();
    }

    private static Dashboard dashboard(List<AgendaItem> agenda, Optional<LuckyNumber> luckyNumber) {
        return Dashboard.of(OLA, TODAY, TODAY.plusDays(3), List.of(), agenda, luckyNumber, 2, List.of());
    }

    private static AgendaItem item(String uid, EntryType type) {
        return new AgendaItem(uid, "ola", type, uid, null, null, null, When.AllDay.single(TODAY.plusDays(1)));
    }
}
