package io.github.wlk.jlibrus.server.domain;

import java.util.Locale;
import java.util.Map;

/** Server-generated wording (calendar titles, e-mails) in Polish (default) or English, and its text helpers. */
public final class Texts {

    private static final Map<String, String[]> DICTIONARY = Map.ofEntries(
            entry("homework", "Zadanie domowe", "Homework due"),
            entry("cancelled", "Odwołana lekcja", "Cancelled lesson"),
            entry("substitution", "Zastępstwo", "Substitution"),
            entry("movedIn", "Przeniesiona lekcja", "Moved lesson"),
            entry("movedOut", "Lekcja przeniesiona na inny termin", "Lesson moved elsewhere"),
            entry("teacherAbsent", "Nieobecność nauczyciela", "Teacher absent"),
            entry("lesson", "lekcja", "lesson"),
            entry("luckyNumber", "Szczęśliwy numerek", "Lucky number"),
            entry("note.POSITIVE", "Pochwała", "Praise"),
            entry("note.NEGATIVE", "Uwaga negatywna", "Negative note"),
            entry("note.NEUTRAL", "Uwaga", "Note"),
            entry("attendance.ABSENT", "Nieobecność", "Absence"),
            entry("attendance.EXCUSED", "Nieobecność usprawiedliwiona", "Excused absence"),
            entry("attendance.LATE", "Spóźnienie", "Late"),
            entry("attendance.RELEASED", "Zwolnienie", "Released"),
            entry("attendance.PRESENT", "Obecność", "Present"),
            entry("summary.DAILY", "Dzienne podsumowanie", "Daily summary"),
            entry("summary.WEEKLY", "Tygodniowe podsumowanie", "Weekly summary"),
            entry("summary.MONTHLY", "Miesięczne podsumowanie", "Monthly summary"),
            entry("summary.new", "Nowe wpisy", "What's new"),
            entry("summary.upcoming", "Nadchodzące", "Coming up"),
            entry("summary.nothing", "Brak nowych wpisów.", "Nothing new."),
            entry("summary.nothingUpcoming", "Brak zaplanowanych wydarzeń.", "Nothing scheduled."),
            entry("summary.footer", "Wiadomość wysłana automatycznie przez jlibrus.",
                    "Sent automatically by jlibrus."),
            entry("allDay", "cały dzień", "all day"),
            entry("trip", "Wycieczka", "School trip"),
            entry("justification.PENDING", "Usprawiedliwienie wysłane", "Justification sent"),
            entry("justification.ACCEPTED", "Usprawiedliwienie zaakceptowane", "Justification accepted"),
            entry("justification.REJECTED", "Usprawiedliwienie odrzucone", "Justification rejected"));

    private Texts() {
    }

    private static Map.Entry<String, String[]> entry(String key, String pl, String en) {
        return Map.entry(key, new String[]{pl, en});
    }

    public static String get(String key, Locale locale) {
        String[] values = DICTIONARY.get(key);
        if (values == null) {
            return key;
        }
        return pick(locale, values[0], values[1]);
    }

    /** English for an English locale, Polish for any other - the default of {@code app.language} and the web app. */
    public static String pick(Locale locale, String polish, String english) {
        return "en".equals(locale.getLanguage()) ? english : polish;
    }

    /** {@code null} for missing or blank text, so an optional field is either absent or has content. */
    public static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
