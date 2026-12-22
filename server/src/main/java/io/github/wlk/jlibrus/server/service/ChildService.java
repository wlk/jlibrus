package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.model.SchoolTrip;
import io.github.wlk.jlibrus.client.model.TimetableEntry;
import io.github.wlk.jlibrus.server.config.AppContext;
import io.github.wlk.jlibrus.server.domain.LibrusModule;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaBuilder;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.schedule.SchoolDay;
import io.github.wlk.jlibrus.server.domain.schedule.TimetableWeeks;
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

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read side for the UI: combines cached Librus data into display models. */
@ApplicationScoped
public class ChildService {

    private static final Logger LOG = Logger.getLogger(ChildService.class);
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

    /** Child id to display name, in configuration order, with the same fallback as {@link #list()}; unmodifiable. */
    public Map<String, String> names() {
        return Collections.unmodifiableMap(list().stream()
                .collect(Collectors.toMap(ChildView::id, ChildView::name, (earlier, later) -> later, LinkedHashMap::new)));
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
        return dashboard(children.known(id), context.now());
    }

    /**
     * Every child's dashboard on one screen, in configuration order. A child whose dashboard cannot be read is
     * shown with the reason, so one broken account never hides the others.
     */
    public FamilyDashboard family() {
        ZonedDateTime now = context.now();
        return FamilyDashboard.combine(now.toLocalDate(), ids().stream().map(id -> source(id, now)).toList(),
                Dashboard.RECENT_LIMIT);
    }

    /** A child whose dashboard fails is not asked again for its details: during an outage each try waits. */
    private FamilyDashboard.Source source(String id, ZonedDateTime now) {
        return readOr(id, "dashboard", child -> new FamilyDashboard.Read(dashboard(child, now)),
                reason -> new FamilyDashboard.Failed(unreadable(id), reason));
    }

    /** Today and its day of lessons come from one reading of the clock, so they cannot fall on two dates. */
    private Dashboard dashboard(String id, ZonedDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate lessonsDay = SchoolDay.lessonsDay(now.toLocalDateTime(), day -> !lessonsOf(id, day).isEmpty());
        List<RecordViews.LessonView> lessons = RecordViews.lessons(data.directory(id), lessonsOf(id, lessonsDay));
        return Dashboard.of(child(id), today, lessonsDay, lessons,
                agenda(id, today, Dashboard.upcomingUntil(today), today), data.records(id).luckyNumber(), unread(id),
                timeline.findRecent(id, context.modules().types(), Dashboard.RECENT_LIMIT));
    }

    private List<TimetableEntry> lessonsOf(String id, LocalDate day) {
        return week(id, day).stream().filter(lesson -> lesson.date().equals(day)).toList();
    }

    /**
     * Unread inbox messages; null when unknown or when the messages module is switched off. A count that cannot be
     * read is unknown, whatever failed: it never takes the rest of the dashboard with it.
     */
    private Integer unread(String id) {
        if (!context.modules().has(LibrusModule.MESSAGES)) {
            return null;
        }
        return LibrusFallback.read(LOG, "Cannot read unread messages of " + id, () -> inboxUnread(id),
                e -> null, e -> null);
    }

    /** An account without the messages module has no count. That does not go away, so it is no warning (as in sync). */
    private Integer inboxUnread(String id) {
        try {
            return data.unreadCounts(id).getOrDefault("inbox", 0);
        } catch (LibrusException.ModuleUnavailable e) {
            LOG.debugf("Messages of %s unavailable: %s", id, e.getMessage());
            return null;
        }
    }

    /** Lessons of the week containing {@code day}. */
    private List<TimetableEntry> week(String id, LocalDate day) {
        return data.timetable(id, TimetableWeeks.mondayOf(day));
    }

    /**
     * Whether {@link #agenda} of {@code [from, to]} may miss items because Librus refused one of the reads it is
     * built from (a calendar module, or one of its timetable weeks) although that module answered recently.
     */
    public boolean calendarIncomplete(String id, LocalDate from, LocalDate to) {
        return data.calendarIncomplete(id, TimetableWeeks.near(context.today(), from, to));
    }

    /** Agenda items overlapping {@code [from, to]}; lessons only near today. */
    public List<AgendaItem> agenda(String id, LocalDate from, LocalDate to) {
        return agenda(id, from, to, context.today());
    }

    private List<AgendaItem> agenda(String id, LocalDate from, LocalDate to, LocalDate today) {
        List<TimetableEntry> lessons = TimetableWeeks.near(today, from, to).stream()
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

    public List<SchoolTrip> trips(String id) {
        return data.records(id).trips();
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
        data.forgetRecordsOf(id);
    }

    public List<TimelineEntry> timeline(String id, int limit) {
        return timeline.findRecent(children.known(id), context.modules().types(), Math.clamp(limit, 1, 500));
    }
}
