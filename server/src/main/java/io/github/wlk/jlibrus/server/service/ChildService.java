package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.client.model.LuckyNumber;
import io.github.wlk.jlibrus.client.model.TimetableEntry;
import io.github.wlk.jlibrus.server.config.AppContext;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.LibrusModule;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaBuilder;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.student.StudentRecords;
import io.github.wlk.jlibrus.server.domain.view.ChildView;
import io.github.wlk.jlibrus.server.domain.view.Dashboard;
import io.github.wlk.jlibrus.server.domain.view.FamilyDashboard;
import io.github.wlk.jlibrus.server.domain.view.GradeViews;
import io.github.wlk.jlibrus.server.domain.view.RecordViews;
import io.github.wlk.jlibrus.server.librus.Children;
import io.github.wlk.jlibrus.server.librus.LibrusData;
import io.github.wlk.jlibrus.server.persistence.TimelineRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/** Read side for the UI: combines cached Librus data into display models. */
@ApplicationScoped
public class ChildService {

    private static final Logger LOG = Logger.getLogger(ChildService.class);
    /** Timetable weeks are fetched only near today to bound Librus calls. */
    private static final int TIMETABLE_DAYS_BACK = 7;
    private static final int TIMETABLE_DAYS_AHEAD = 21;
    /** Recent changes a dashboard shows: of one child, or of every child together. */
    private static final int RECENT_LIMIT = 15;
    /** The reason shown for a child the server could not build, instead of the error's own message. */
    static final String UNEXPECTED = "Unexpected error";

    private final Children children;
    private final LibrusData data;
    private final TimelineRepository timeline;
    private final AppContext context;

    @Inject
    public ChildService(Children children, LibrusData data, TimelineRepository timeline, AppContext context) {
        this.children = children;
        this.data = data;
        this.timeline = timeline;
        this.context = context;
    }

    /**
     * Every configured child in configuration order. A child whose Librus account fails is still listed, named by
     * its configured label or login, so one broken account never hides the others.
     */
    public List<ChildView> list() {
        return children.ids().stream().map(this::childOrFallback).toList();
    }

    /** Every configured child, in configuration order. */
    public List<String> ids() {
        return children.ids();
    }

    /** Child id to display name, in configuration order, with the same fallback as {@link #list()}. */
    public Map<String, String> names() {
        Map<String, String> names = new LinkedHashMap<>();
        list().forEach(child -> names.put(child.id(), child.name()));
        return names;
    }

    private ChildView childOrFallback(String id) {
        return readOr(id, "details", this::child, reason -> unreadable(id));
    }

    /** The child named by its label or login, read without asking Librus (which just failed for it). */
    private ChildView unreadable(String id) {
        return ChildView.unreadable(id, children.label(id));
    }

    /**
     * What {@code read} gives for the child, else what {@code failed} makes of the reason: the Librus failure's
     * message, or {@link #UNEXPECTED} for an error the server did not expect (its message may quote Librus data).
     */
    private <T> T readOr(String id, String what, Function<String, T> read, Function<String, T> failed) {
        return LibrusFallback.read(LOG, "Cannot read " + what + " of " + id, () -> read.apply(id),
                e -> failed.apply(e.getMessage()), e -> failed.apply(UNEXPECTED));
    }

    public ChildView child(String id) {
        return ChildView.of(id, children.label(id), data.directory(id));
    }

    public Dashboard dashboard(String id) {
        return dashboard(id, context.now());
    }

    /**
     * Every child's dashboard on one screen, in configuration order. A child whose dashboard cannot be read is
     * shown with the reason, so one broken account never hides the others.
     */
    public FamilyDashboard family() {
        ZonedDateTime now = context.now();
        return FamilyDashboard.combine(now.toLocalDate(), ids().stream().map(id -> source(id, now)).toList(),
                RECENT_LIMIT);
    }

    /** A child whose dashboard fails is not asked again for its details: during an outage each try waits. */
    private FamilyDashboard.Source source(String id, ZonedDateTime now) {
        return readOr(id, "dashboard", child -> new FamilyDashboard.Read(dashboard(child, now)),
                reason -> new FamilyDashboard.Failed(unreadable(id), reason));
    }

    /** Today and its day of lessons come from one reading of the clock, so they cannot fall on two dates. */
    private Dashboard dashboard(String id, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate lessonsDay = nextSchoolDay(id, now);
        List<RecordViews.LessonView> lessons = RecordViews.lessons(data.directory(id),
                week(id, lessonsDay).stream().filter(l -> l.date().equals(lessonsDay)).toList());
        List<RecordViews.AgendaView> upcoming = agenda(id, today, today.plusDays(7)).stream()
                .filter(i -> i.type() != EntryType.LESSON).map(RecordViews::agenda).toList();
        LuckyNumber lucky = data.records(id).luckyNumber().filter(l -> !l.day().isBefore(today)).orElse(null);
        return new Dashboard(child(id), today, lessonsDay, lessons, upcoming, lucky, unread(id),
                timeline.findRecent(id, context.modules().types(), RECENT_LIMIT));
    }

    /**
     * Unread inbox messages; null when unknown or when the messages module is switched off. A count that cannot be
     * read is unknown, whatever failed: it never takes the rest of the dashboard with it.
     */
    private Integer unread(String id) {
        if (!context.modules().has(LibrusModule.MESSAGES)) {
            return null;
        }
        return LibrusFallback.read(LOG, "Cannot read unread messages of " + id,
                () -> data.unreadCounts(id).getOrDefault("inbox", 0), e -> null, e -> null);
    }

    /** Today when it still has lessons ahead, otherwise the next day with lessons (within two weeks). */
    LocalDate nextSchoolDay(String id, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        boolean afterSchool = now.getHour() >= 16;
        LocalDate day = afterSchool ? today.plusDays(1) : today;
        for (int i = 0; i < 14; i++, day = day.plusDays(1)) {
            LocalDate candidate = day;
            if (week(id, candidate).stream().anyMatch(l -> l.date().equals(candidate))) {
                return candidate;
            }
        }
        return today;
    }

    public List<TimetableEntry> week(String id, LocalDate day) {
        return data.timetable(id, day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
    }

    /**
     * Whether {@link #agenda} of {@code [from, to]} may miss items because Librus refused one of the reads it is
     * built from (a calendar module, or one of its timetable weeks) although that module answered recently.
     */
    public boolean calendarIncomplete(String id, LocalDate from, LocalDate to) {
        return data.calendarIncomplete(id, timetableWeeks(from, to));
    }

    /** Agenda items overlapping {@code [from, to]}; lessons only near today. */
    public List<AgendaItem> agenda(String id, LocalDate from, LocalDate to) {
        List<TimetableEntry> lessons = timetableWeeks(from, to).stream()
                .flatMap(week -> data.timetable(id, week).stream()).toList();
        return new AgendaBuilder(id, data.directory(id), context.locale()).build(data.records(id), lessons).stream()
                .filter(i -> i.when().overlaps(from, to))
                .toList();
    }

    public List<GradeViews.SubjectGrades> grades(String id) {
        return GradeViews.bySubject(data.directory(id), data.records(id).grades(), context.scale());
    }

    public RecordViews.AttendanceReport attendance(String id) {
        StudentRecords records = data.records(id);
        return RecordViews.attendance(data.directory(id), records.attendances(), records.justifications());
    }

    public List<GradeViews.DescriptiveSubject> descriptiveGrades(String id) {
        return GradeViews.descriptive(data.directory(id), data.records(id).descriptiveGrades());
    }

    public List<RecordViews.TripView> trips(String id) {
        return RecordViews.trips(data.records(id).trips());
    }

    /** Lessons of the week containing {@code day} (today when null). */
    public List<RecordViews.LessonView> timetable(String id, LocalDate day) {
        return RecordViews.lessons(data.directory(id), week(id, day == null ? context.today() : day));
    }

    public List<RecordViews.HomeworkView> homework(String id) {
        return RecordViews.homework(data.directory(id), data.records(id).homework());
    }

    public List<RecordViews.NoteView> notes(String id) {
        return RecordViews.notes(data.directory(id), data.records(id).notes());
    }

    public List<RecordViews.BehaviourView> behaviour(String id) {
        return RecordViews.behaviour(data.directory(id), data.records(id).behaviour());
    }

    public List<RecordViews.AnnouncementView> announcements(String id) {
        return RecordViews.announcements(data.directory(id), data.records(id).announcements());
    }

    public void markAnnouncementRead(String id, String announcementId) {
        children.account(id).markAnnouncementRead(announcementId);
        data.forgetRecords();
    }

    public List<TimelineEntry> timeline(String id, int limit) {
        return timeline.findRecent(id, context.modules().types(), Math.clamp(limit, 1, 500));
    }

    /** The Mondays of the timetable weeks an agenda of {@code [from, to]} is built from: only those near today. */
    private List<LocalDate> timetableWeeks(LocalDate from, LocalDate to) {
        LocalDate today = context.today();
        LocalDate first = max(from, today.minusDays(TIMETABLE_DAYS_BACK));
        LocalDate last = min(to, today.plusDays(TIMETABLE_DAYS_AHEAD));
        return Stream.iterate(monday(first), week -> !week.isAfter(last), week -> week.plusWeeks(1)).toList();
    }

    private static LocalDate monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
