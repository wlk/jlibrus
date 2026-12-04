package io.github.wlk.jlibrus.server.domain.view;

import io.github.wlk.jlibrus.client.model.LessonStatus;
import io.github.wlk.jlibrus.client.model.LuckyNumber;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.view.FamilyDashboard.ChildAgenda;
import io.github.wlk.jlibrus.server.domain.view.FamilyDashboard.ChildDay;
import io.github.wlk.jlibrus.server.domain.view.FamilyDashboard.Failed;
import io.github.wlk.jlibrus.server.domain.view.FamilyDashboard.Read;
import io.github.wlk.jlibrus.server.domain.view.RecordViews.AgendaView;
import io.github.wlk.jlibrus.server.domain.view.RecordViews.LessonView;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class FamilyDashboardTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
    private static final ChildView OLA = new ChildView("ola", "Ola", "4b", "SP 7");
    private static final ChildView JANEK = new ChildView("janek", "Janek", "1a", "SP 7");
    private static final ChildView ZOSIA = ChildView.unreadable("zosia", Optional.of("Zosia"));
    private static final LessonView MATHS = new LessonView(TODAY, 1, LocalTime.of(8, 0), LocalTime.of(8, 45),
            "Matematyka", "Nowak", "12", LessonStatus.NORMAL, null, null);

    @Test
    void eachChildKeepsItsOwnDayInTheGivenOrderAndAFailedOneSaysWhy() {
        Dashboard ola = dashboard(OLA, List.of(), List.of());
        Dashboard janek = new Dashboard(JANEK, TODAY, TODAY.plusDays(3), List.of(), List.of(), null, null, List.of());

        FamilyDashboard family = FamilyDashboard.combine(TODAY,
                List.of(new Failed(ZOSIA, "Login rejected"), new Read(ola), new Read(janek)), 15);

        assertThat(family.today()).isEqualTo(TODAY);
        assertThat(family.children()).containsExactly(
                new ChildDay(ZOSIA, null, List.of(), null, null, "Login rejected"),
                new ChildDay(OLA, TODAY, List.of(MATHS), new LuckyNumber(7, TODAY), 2, null),
                new ChildDay(JANEK, TODAY.plusDays(3), List.of(), null, null, null));
    }

    @Test
    void upcomingOfEveryChildIsOneListByStartWholeDaysFirstEachItemNamingItsChild() {
        AgendaView olaTrip = timed("trip", TODAY.plusDays(1), LocalTime.of(9, 0));
        AgendaView olaTest = timed("test", TODAY.plusDays(2), LocalTime.of(8, 0));
        AgendaView janekMeeting = timed("meeting", TODAY.plusDays(1), LocalTime.of(17, 0));
        AgendaView janekFreeDay = allDay("free", TODAY.plusDays(1));
        AgendaView janekHomework = timed("homework", TODAY.plusDays(2), LocalTime.of(8, 0));

        FamilyDashboard family = FamilyDashboard.combine(TODAY, List.of(
                new Read(dashboard(OLA, List.of(olaTrip, olaTest), List.of())),
                new Failed(ZOSIA, "down"),
                new Read(dashboard(JANEK, List.of(janekFreeDay, janekMeeting, janekHomework), List.of()))), 15);

        assertThat(family.upcoming()).containsExactly(
                new ChildAgenda("janek", janekFreeDay),
                new ChildAgenda("ola", olaTrip),
                new ChildAgenda("janek", janekMeeting),
                new ChildAgenda("ola", olaTest),
                new ChildAgenda("janek", janekHomework));
    }

    @Test
    void recentChangesOfEveryChildAreOneListNewestFirstCutAtTheLimit() {
        TimelineEntry olaOld = entry("ola", "GRADE:1", 10);
        TimelineEntry olaNew = entry("ola", "GRADE:2", 40);
        TimelineEntry janekMiddle = entry("janek", "NOTE:1", 30);
        TimelineEntry janekOldest = entry("janek", "NOTE:2", 5);
        TimelineEntry janekSameAsOla = entry("janek", "NOTE:3", 40);

        FamilyDashboard family = FamilyDashboard.combine(TODAY, List.of(
                new Read(dashboard(OLA, List.of(), List.of(olaNew, olaOld))),
                new Read(dashboard(JANEK, List.of(), List.of(janekSameAsOla, janekMiddle, janekOldest)))), 4);

        assertThat(family.recent()).containsExactly(olaNew, janekSameAsOla, janekMiddle, olaOld);
    }

    @Test
    void noChildrenOrOnlyFailedOnesShowNothingComingUpOrChanged() {
        FamilyDashboard none = FamilyDashboard.combine(TODAY, List.of(), 15);
        FamilyDashboard failed = FamilyDashboard.combine(TODAY, List.of(new Failed(ZOSIA, "down")), 15);

        assertThat(none.children()).isEmpty();
        assertThat(failed.upcoming()).isEmpty();
        assertThat(failed.recent()).isEmpty();
    }

    @Test
    void listsCannotBeChangedFromOutside() {
        FamilyDashboard family = FamilyDashboard.combine(TODAY, List.of(new Read(dashboard(OLA, List.of(), List.of()))),
                15);

        assertThat(family.children()).isUnmodifiable();
        assertThat(family.upcoming()).isUnmodifiable();
        assertThat(family.recent()).isUnmodifiable();
    }

    private static Dashboard dashboard(ChildView child, List<AgendaView> upcoming, List<TimelineEntry> recent) {
        return new Dashboard(child, TODAY, TODAY, List.of(MATHS), upcoming, new LuckyNumber(7, TODAY), 2, recent);
    }

    private static AgendaView timed(String uid, LocalDate day, LocalTime start) {
        return new AgendaView(uid, EntryType.EVENT, uid, null, null, null, day, day, start, start.plusHours(1), false);
    }

    private static AgendaView allDay(String uid, LocalDate day) {
        return new AgendaView(uid, EntryType.FREE_DAY, uid, null, null, null, day, day, null, null, true);
    }

    private static TimelineEntry entry(String childId, String key, int minute) {
        return new TimelineEntry(childId, key, EntryType.GRADE, key, null, null, null, null, null,
                Instant.parse("2026-12-03T10:00:00Z").plusSeconds(60L * minute));
    }
}
