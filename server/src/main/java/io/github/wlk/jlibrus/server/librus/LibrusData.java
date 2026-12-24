package io.github.wlk.jlibrus.server.librus;

import io.github.wlk.jlibrus.client.LibrusAccount;
import io.github.wlk.jlibrus.client.messages.Mailbox;
import io.github.wlk.jlibrus.client.messages.MessagePage;
import io.github.wlk.jlibrus.client.messages.Recipient;
import io.github.wlk.jlibrus.client.model.TimetableEntry;
import io.github.wlk.jlibrus.server.domain.EnabledModules;
import io.github.wlk.jlibrus.server.domain.LibrusModule;
import io.github.wlk.jlibrus.server.domain.student.Directory;
import io.github.wlk.jlibrus.server.domain.student.StudentRecords;
import io.quarkus.cache.CacheInvalidateAll;
import io.quarkus.cache.CacheKey;
import io.quarkus.cache.CacheManager;
import io.quarkus.cache.CacheResult;
import io.quarkus.cache.CompositeCacheKey;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static io.github.wlk.jlibrus.server.domain.LibrusModule.ANNOUNCEMENTS;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.ATTENDANCE;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.BEHAVIOUR;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.DESCRIPTIVE_GRADES;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.EVENTS;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.FREE_DAYS;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.GRADES;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.HOMEWORK;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.JUSTIFICATIONS;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.LUCKY_NUMBER;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.NOTES;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.PARENT_MEETINGS;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.SCHOOL_TRIPS;
import static io.github.wlk.jlibrus.server.domain.LibrusModule.TEACHER_ABSENCES;

/**
 * Cached reads from Librus. Reference data is kept for hours, records for minutes (see application.properties);
 * a failed fetch is never cached. Calls per child are sequential: Librus dislikes request bursts. A Librus module
 * switched off in {@link EnabledModules} is never read: its data is empty, as if the school had none.
 */
@ApplicationScoped
public class LibrusData {

    public static final String DIRECTORY = "librus-directory";
    public static final String RECORDS = "librus-records";
    public static final String TIMETABLE = "librus-timetable";
    public static final String MESSAGES = "librus-messages";
    public static final String RECIPIENTS = "librus-recipients";
    private static final int PAGE_SIZE = 20;

    private final Children children;
    private final CacheManager caches;
    private final EnabledModules modules;

    @Inject
    public LibrusData(Children children, CacheManager caches, EnabledModules modules) {
        this.children = children;
        this.caches = caches;
        this.modules = modules;
    }

    @CacheResult(cacheName = DIRECTORY)
    public Directory directory(@CacheKey String childId) {
        LibrusAccount a = children.account(childId);
        return new Directory(a.me(), a.schoolClass(), a.school(),
                index(a.subjects(), s -> s.id()), index(a.users(), p -> p.id()), index(read(ATTENDANCE, a::lessons), l -> l.id()),
                index(read(LibrusModule.TIMETABLE, a::classrooms), c -> c.id()),
                index(read(GRADES, a::gradeCategories), c -> c.id()), index(read(GRADES, a::gradeComments), c -> c.id()),
                index(read(ATTENDANCE, a::attendanceTypes), t -> t.id()),
                index(read(EVENTS, a::eventCategories), c -> c.id()),
                index(read(NOTES, a::noteCategories), c -> c.id()));
    }

    /**
     * Whether the child's calendar, with the timetable weeks containing {@code timetableWeeks}, was last read
     * while Librus refused part of it that answered recently (see {@link LibrusAccount#calendarIncomplete}). Never
     * cached: it describes the latest real read of each part, which is what the caches still hold.
     */
    public boolean calendarIncomplete(String childId, Collection<LocalDate> timetableWeeks) {
        return children.account(childId).calendarIncomplete(timetableWeeks);
    }

    @CacheResult(cacheName = RECORDS)
    public StudentRecords records(@CacheKey String childId) {
        LibrusAccount a = children.account(childId);
        return new StudentRecords(read(GRADES, a::grades), read(BEHAVIOUR, a::behaviour),
                read(ATTENDANCE, a::attendances), read(EVENTS, a::events), read(HOMEWORK, a::homework),
                read(PARENT_MEETINGS, a::parentMeetings), read(FREE_DAYS, a::schoolFreeDays),
                read(TEACHER_ABSENCES, a::teacherAbsences), read(ANNOUNCEMENTS, a::announcements),
                read(NOTES, a::notes), modules.has(LUCKY_NUMBER) ? a.luckyNumber() : Optional.empty(),
                read(DESCRIPTIVE_GRADES, a::descriptiveGrades), read(JUSTIFICATIONS, a::justifications),
                read(SCHOOL_TRIPS, a::schoolTrips));
    }

    /** Lessons of the week starting on {@code monday}. */
    @CacheResult(cacheName = TIMETABLE)
    public List<TimetableEntry> timetable(@CacheKey String childId, @CacheKey LocalDate monday) {
        return read(LibrusModule.TIMETABLE, () -> children.account(childId).timetable(monday));
    }

    @CacheResult(cacheName = MESSAGES)
    public MessagePage messages(@CacheKey String childId, @CacheKey Mailbox mailbox, @CacheKey int page) {
        return modules.has(LibrusModule.MESSAGES) ? children.account(childId).messages().list(mailbox, page, PAGE_SIZE)
                : new MessagePage(List.of(), 0, page, PAGE_SIZE);
    }

    @CacheResult(cacheName = MESSAGES)
    public Map<String, Integer> unreadCounts(@CacheKey String childId) {
        return modules.has(LibrusModule.MESSAGES) ? children.account(childId).messages().unreadCounts() : Map.of();
    }

    @CacheResult(cacheName = RECIPIENTS)
    public List<Recipient> recipients(@CacheKey String childId) {
        return read(LibrusModule.MESSAGES, () -> children.account(childId).messages().allRecipients());
    }

    @CacheInvalidateAll(cacheName = RECORDS)
    @CacheInvalidateAll(cacheName = TIMETABLE)
    @CacheInvalidateAll(cacheName = MESSAGES)
    public void forgetRecords() {
        // annotations do the work
    }

    /** One child's records only; the timetable, the messages and the other children stay cached. */
    public void forgetRecordsOf(String childId) {
        forget(RECORDS, childId);
    }

    public void forgetDirectoryOf(String childId) {
        forget(DIRECTORY, childId);
    }

    /** One child's message lists and unread counts; every child has a mailbox of its own. */
    public void forgetMessagesOf(String childId) {
        forget(MESSAGES, childId);
    }

    private void forget(String cacheName, String childId) {
        caches.getCache(cacheName).orElseThrow().invalidateIf(key -> childId.equals(childOf(key)))
                .await().indefinitely();
    }

    /** The child a cache key belongs to: every key here is the child's id, alone or as the first of several parts. */
    private static Object childOf(Object key) {
        return key instanceof CompositeCacheKey parts ? parts.getKeyElements()[0] : key;
    }

    @CacheInvalidateAll(cacheName = DIRECTORY)
    @CacheInvalidateAll(cacheName = RECORDS)
    @CacheInvalidateAll(cacheName = TIMETABLE)
    @CacheInvalidateAll(cacheName = MESSAGES)
    @CacheInvalidateAll(cacheName = RECIPIENTS)
    public void forgetEverything() {
        // annotations do the work
    }

    /** The module's data, or none without asking Librus when the module is switched off. */
    private <T> List<T> read(LibrusModule module, Supplier<List<T>> fetch) {
        return modules.has(module) ? fetch.get() : List.of();
    }

    private static <T> Map<Long, T> index(List<T> items, Function<T, Long> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity(), (a, b) -> a));
    }
}
