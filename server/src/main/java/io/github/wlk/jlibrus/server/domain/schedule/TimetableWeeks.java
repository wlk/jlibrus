package io.github.wlk.jlibrus.server.domain.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.stream.Stream;

/** Which weeks of the timetable are read: Librus serves it a week at a time, and only weeks near today are read. */
public final class TimetableWeeks {

    /** Lessons are read from a week back to three weeks ahead, which bounds the calls to Librus. */
    static final int DAYS_BACK = 7;
    static final int DAYS_AHEAD = 21;

    private TimetableWeeks() {
    }

    /** The Monday of the week containing {@code day}: the week a timetable of that day is read by. */
    public static LocalDate mondayOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** The Mondays of the weeks an agenda of {@code [from, to]} reads lessons from: only those near {@code today}. */
    public static List<LocalDate> near(LocalDate today, LocalDate from, LocalDate to) {
        LocalDate first = later(from, today.minusDays(DAYS_BACK));
        LocalDate last = earlier(to, today.plusDays(DAYS_AHEAD));
        return Stream.iterate(mondayOf(first), week -> !week.isAfter(last), week -> week.plusWeeks(1)).toList();
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
