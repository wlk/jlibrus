package io.github.wlk.jlibrus.server.domain;

import java.util.Arrays;
import java.util.List;

/**
 * A part of Librus Synergia a school may not use. Each is read from Librus separately and can be switched off with
 * {@code LIBRUS_MODULE_<NAME>=false}; a module that is off is never read and never shown.
 */
public enum LibrusModule {
    /** Oceny: grades with averages. */
    GRADES,
    /** Oceny opisowe: descriptive grades of both Librus systems. */
    DESCRIPTIVE_GRADES,
    /** Frekwencja: absences and lateness. */
    ATTENDANCE,
    /** Usprawiedliwienia: absence justifications and the school's decision. */
    JUSTIFICATIONS,
    /** Plan lekcji: the timetable with substitutions and cancellations. */
    TIMETABLE,
    /** Terminarz: tests, quizzes and other calendar events. */
    EVENTS,
    /** Zadania domowe: homework. */
    HOMEWORK,
    /** Zebrania z rodzicami: parent-teacher meetings. */
    PARENT_MEETINGS,
    /** Dni wolne: school days off. */
    FREE_DAYS,
    /** Nieobecności nauczycieli: teacher absences. */
    TEACHER_ABSENCES,
    /** Wycieczki: school trips. */
    SCHOOL_TRIPS,
    /** Ogłoszenia: announcements. */
    ANNOUNCEMENTS,
    /** Uwagi: behaviour notes. */
    NOTES,
    /** Zachowanie: behaviour points. */
    BEHAVIOUR,
    /** Szczęśliwy numerek: lucky number. */
    LUCKY_NUMBER,
    /** Wiadomości: messages. */
    MESSAGES;

    /** The modules whose entries have dates, shown in the calendar. */
    public static List<LibrusModule> calendarModules() {
        return Arrays.stream(values()).filter(m -> m.types().stream().anyMatch(EntryType::isCalendar)).toList();
    }

    /** The entry types this module's data produces, in {@link EntryType} order. */
    public List<EntryType> types() {
        return Arrays.stream(EntryType.values()).filter(type -> type.module() == this).toList();
    }
}
