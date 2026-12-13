package io.github.wlk.jlibrus.server.domain.schedule;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class TimetableWeeksTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);
    private static final LocalDate WEDNESDAY = MONDAY.plusDays(2);

    @Test
    void weekIsReadByItsMonday() {
        assertThat(TimetableWeeks.mondayOf(MONDAY)).isEqualTo(MONDAY);
        assertThat(TimetableWeeks.mondayOf(WEDNESDAY)).isEqualTo(MONDAY);
        assertThat(TimetableWeeks.mondayOf(MONDAY.plusDays(6))).as("Sunday").isEqualTo(MONDAY);
    }

    @Test
    void agendaReadsOnlyTheWeeksFromAWeekBackToThreeWeeksAhead() {
        assertThat(TimetableWeeks.near(WEDNESDAY, WEDNESDAY.minusDays(30), WEDNESDAY.plusDays(180))).containsExactly(
                LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 30),
                LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 14));
    }

    @Test
    void weekStartingOnTheLastDayNearTodayIsRead() {
        assertThat(TimetableWeeks.near(MONDAY, MONDAY.minusDays(30), MONDAY.plusDays(60))).containsExactly(
                LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 30),
                LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 14));
        assertThat(TimetableWeeks.near(MONDAY.plusDays(1), MONDAY.minusDays(30), MONDAY.plusDays(60)))
                .as("a day later the week back starts on Tuesday 17th, in the week of the 16th")
                .startsWith(LocalDate.of(2026, 11, 16)).endsWith(LocalDate.of(2026, 12, 14));
        assertThat(TimetableWeeks.near(MONDAY.minusDays(1), MONDAY.minusDays(30), MONDAY.plusDays(60)))
                .as("a day earlier the 14th is beyond three weeks").endsWith(LocalDate.of(2026, 12, 7));
    }

    @Test
    void agendaWithinTheWindowReadsOnlyItsOwnWeeks() {
        assertThat(TimetableWeeks.near(WEDNESDAY, WEDNESDAY, WEDNESDAY)).containsExactly(MONDAY);
        assertThat(TimetableWeeks.near(WEDNESDAY, WEDNESDAY, MONDAY.plusWeeks(1)))
                .as("a range ending on a Monday reads that week").containsExactly(MONDAY, MONDAY.plusWeeks(1));
        assertThat(TimetableWeeks.near(WEDNESDAY, MONDAY.minusDays(1), WEDNESDAY))
                .as("a range starting on a Sunday reads that week").containsExactly(MONDAY.minusWeeks(1), MONDAY);
    }

    @Test
    void agendaFarFromTodayReadsNoLessons() {
        assertThat(TimetableWeeks.near(WEDNESDAY, WEDNESDAY.plusDays(60), WEDNESDAY.plusDays(90))).isEmpty();
    }
}
