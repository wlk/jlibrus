package io.github.wlk.jlibrus.server.domain;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Kinds of things that happen in Librus. Users pick from these for e-mail summaries and calendar feeds.
 */
public enum EntryType {
    GRADE("Grades", "Oceny", false, LibrusModule.GRADES),
    DESCRIPTIVE_GRADE("Descriptive grades", "Oceny opisowe", false, LibrusModule.DESCRIPTIVE_GRADES),
    BEHAVIOUR_GRADE("Behaviour grades", "Oceny z zachowania", false, LibrusModule.BEHAVIOUR),
    ATTENDANCE("Absences and lateness", "Nieobecności i spóźnienia", false, LibrusModule.ATTENDANCE),
    JUSTIFICATION("Absence justifications", "Usprawiedliwienia", false, LibrusModule.JUSTIFICATIONS),
    NOTE("Behaviour notes", "Uwagi", false, LibrusModule.NOTES),
    EVENT("Tests and calendar events", "Sprawdziany i wydarzenia", true, LibrusModule.EVENTS),
    SCHOOL_TRIP("School trips", "Wycieczki szkolne", true, LibrusModule.SCHOOL_TRIPS),
    HOMEWORK("Homework", "Zadania domowe", true, LibrusModule.HOMEWORK),
    ANNOUNCEMENT("Announcements", "Ogłoszenia", false, LibrusModule.ANNOUNCEMENTS),
    MESSAGE("Messages", "Wiadomości", false, LibrusModule.MESSAGES),
    LUCKY_NUMBER("Lucky number", "Szczęśliwy numerek", false, LibrusModule.LUCKY_NUMBER),
    FREE_DAY("School free days", "Dni wolne", true, LibrusModule.FREE_DAYS),
    TEACHER_ABSENCE("Teacher absences", "Nieobecności nauczycieli", true, LibrusModule.TEACHER_ABSENCES),
    PARENT_MEETING("Parent-teacher meetings", "Zebrania z rodzicami", true, LibrusModule.PARENT_MEETINGS),
    TIMETABLE_CHANGE("Substitutions and cancellations", "Zastępstwa i odwołane lekcje", true,
            LibrusModule.TIMETABLE),
    LESSON("Lessons (timetable)", "Lekcje (plan)", true, LibrusModule.TIMETABLE);

    private final String labelEn;
    private final String labelPl;
    private final boolean calendar;
    private final LibrusModule module;

    EntryType(String labelEn, String labelPl, boolean calendar, LibrusModule module) {
        this.labelEn = labelEn;
        this.labelPl = labelPl;
        this.calendar = calendar;
        this.module = module;
    }

    /** The Librus module whose data produces entries of this type. */
    public LibrusModule module() {
        return module;
    }

    public String label(Locale locale) {
        return Texts.pick(locale, labelPl, labelEn);
    }

    /** Whether entries of this type have a date worth exporting to a calendar. */
    public boolean isCalendar() {
        return calendar;
    }

    public static Set<EntryType> calendarTypes() {
        return Arrays.stream(values()).filter(EntryType::isCalendar)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Parses a comma-separated list; blank means "all types". Unknown names are rejected. */
    public static Set<EntryType> parseSet(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.copyOf(EnumSet.allOf(EntryType.class));
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> valueOf(s.toUpperCase(Locale.ROOT)))
                .collect(Collectors.toUnmodifiableSet());
    }
}
