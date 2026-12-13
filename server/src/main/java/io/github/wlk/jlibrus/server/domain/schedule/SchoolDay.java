package io.github.wlk.jlibrus.server.domain.schedule;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** The school day a dashboard shows the lessons of. */
public final class SchoolDay {

    /** From this hour on, today's lessons are over and the next school day is shown. */
    static final int AFTER_SCHOOL_HOUR = 16;
    /** How many days are searched for the next one with lessons (a holiday break is shorter). */
    static final int LOOK_AHEAD_DAYS = 14;

    private SchoolDay() {
    }

    /**
     * Today until school is over, otherwise the next day; or the first day after that which {@code hasLessons},
     * within two weeks. Today when there is none (a long holiday), so the dashboard still shows a day.
     *
     * @param now the school's local time; the date and the hour come from this one reading of the clock
     */
    public static LocalDate lessonsDay(LocalDateTime now, Predicate<LocalDate> hasLessons) {
        LocalDate today = now.toLocalDate();
        LocalDate first = now.getHour() >= AFTER_SCHOOL_HOUR ? today.plusDays(1) : today;
        return Stream.iterate(first, day -> day.plusDays(1)).limit(LOOK_AHEAD_DAYS)
                .filter(hasLessons).findFirst().orElse(today);
    }
}
