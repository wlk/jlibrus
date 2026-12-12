package io.github.wlk.jlibrus.server.domain.schedule;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

class SchoolDayTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);
    private static final Predicate<LocalDate> WEEKDAYS =
            day -> day.getDayOfWeek() != DayOfWeek.SATURDAY && day.getDayOfWeek() != DayOfWeek.SUNDAY;

    @Test
    void todayUntilSchoolIsOverAtFour() {
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(7, 0), WEEKDAYS)).isEqualTo(MONDAY);
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(15, 59, 59), WEEKDAYS)).isEqualTo(MONDAY);
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(16, 0), WEEKDAYS)).isEqualTo(MONDAY.plusDays(1));
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(LocalTime.MAX), WEEKDAYS)).isEqualTo(MONDAY.plusDays(1));
    }

    @Test
    void dayWithoutLessonsIsSkipped() {
        assertThat(SchoolDay.lessonsDay(FRIDAY.atTime(17, 0), WEEKDAYS)).isEqualTo(FRIDAY.plusDays(3));
        assertThat(SchoolDay.lessonsDay(FRIDAY.plusDays(1).atTime(9, 0), WEEKDAYS)).isEqualTo(FRIDAY.plusDays(3));
    }

    @Test
    void nextDayWithLessonsIsLookedForTwoWeeksAhead() {
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(9, 0), Set.of(MONDAY.plusDays(13))::contains))
                .isEqualTo(MONDAY.plusDays(13));
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(17, 0), Set.of(MONDAY.plusDays(14))::contains))
                .as("after school the two weeks start tomorrow").isEqualTo(MONDAY.plusDays(14));
    }

    @Test
    void withoutLessonsInTwoWeeksItIsToday() {
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(9, 0), Set.of(MONDAY.plusDays(14))::contains)).isEqualTo(MONDAY);
        assertThat(SchoolDay.lessonsDay(MONDAY.atTime(17, 0), day -> false)).isEqualTo(MONDAY);
    }
}
