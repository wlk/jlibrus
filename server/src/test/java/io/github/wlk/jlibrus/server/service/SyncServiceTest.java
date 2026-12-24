package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.messages.Mailbox;
import io.github.wlk.jlibrus.client.messages.MessagePage;
import io.github.wlk.jlibrus.client.model.Announcement;
import io.github.wlk.jlibrus.client.model.Grade;
import io.github.wlk.jlibrus.client.model.GradeCategory;
import io.github.wlk.jlibrus.client.model.GradeKind;
import io.github.wlk.jlibrus.server.config.AppContext;
import io.github.wlk.jlibrus.server.domain.EnabledModules;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.TestStudent;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.student.Directory;
import io.github.wlk.jlibrus.server.domain.student.StudentRecords;
import io.github.wlk.jlibrus.server.librus.Children;
import io.github.wlk.jlibrus.server.librus.LibrusData;
import io.github.wlk.jlibrus.server.librus.OfflineSettings;
import io.github.wlk.jlibrus.server.persistence.TimelineRepository;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static io.github.wlk.jlibrus.server.domain.TestStudent.TODAY;
import static org.assertj.core.api.Assertions.assertThat;

/** When a sync loads a child's reference data again. Librus and the database are replaced by fields of this test. */
class SyncServiceTest {

    private static final long NOT_LISTED = 77;
    private static final GradeCategory PROJECT = new GradeCategory(5, "Projekt", 1, true, 1);

    private Instant now = Instant.parse("2026-11-23T12:00:00Z");
    private Directory librusHas = TestStudent.directory();
    private StudentRecords records;
    private Directory cached;
    private int loads;
    private int throttledLoad;
    private final List<TimelineEntry> stored = new ArrayList<>();
    private SyncService sync;

    @BeforeEach
    void setUp() {
        records = records(List.of());
        Children children = new Children(new SmallRyeConfigBuilder().withSources(new PropertiesConfigSource(Map.of(
                "LIBRUS_ACCOUNT_1_LOGIN", TestStudent.CHILD, "LIBRUS_ACCOUNT_1_PASSWORD", "secret"), "test", 100))
                .build(), new OfflineSettings());
        AppContext context = new AppContext(((InstantSource) () -> now).withZone(ZoneOffset.UTC),
                ZoneId.of("Europe/Warsaw"), Locale.ROOT, null, EnabledModules.all());
        LibrusData data = librus(children);
        TimelineRepository timeline = timeline();
        ChildService withoutAgenda = new ChildService(children, data, timeline, context) {
            @Override
            public List<AgendaItem> agenda(String id, LocalDate from, LocalDate to) {
                return List.of();
            }
        };
        sync = new SyncService(children, data, withoutAgenda, timeline, context, noRejections());
    }

    /** An entry is written once: whoever Librus does not list must not cost a new grade its category. */
    @Test
    void newCategoryIsLoadedAlsoRightAfterAReloadThatDidNotHelp() {
        sync.syncAll();
        librusHas = with(PROJECT);
        records = records(List.of(new Grade(9, "5", PROJECT.id(), 100, 11L, 1, null, GradeKind.REGULAR, List.of(), null)));
        now = now.plus(Duration.ofMinutes(15));

        sync.syncAll();

        assertThat(stored).filteredOn(e -> e.type() == EntryType.GRADE).extracting(TimelineEntry::detail)
                .containsExactly("Projekt");
    }

    @Test
    void someoneLibrusDoesNotListCostsOneReloadAnHour() {
        List<Integer> loadsAfterEachSync = new ArrayList<>();
        for (int quarter = 0; quarter <= 5; quarter++) {
            sync.syncAll();
            loadsAfterEachSync.add(loads);
            now = now.plus(Duration.ofMinutes(15));
        }

        // the first sync loads the directory and once more for the gap; 13:00 is exactly an hour later, 13:15 is over
        assertThat(loadsAfterEachSync).containsExactly(2, 2, 2, 2, 2, 3);
    }

    /** The next sync loads the directory anyway, because the old one is gone; twice would only add to the throttling. */
    @Test
    void reloadThatFailedIsNotFollowedByTwoLoads() {
        throttledLoad = 2;
        sync.syncAll();
        now = now.plus(Duration.ofMinutes(15));

        sync.syncAll();

        assertThat(loads).isEqualTo(3);
        assertThat(stored).extracting(TimelineEntry::type).containsExactly(EntryType.ANNOUNCEMENT);
    }

    private static StudentRecords records(List<Grade> grades) {
        return new StudentRecords(grades, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(new Announcement("nb", "x", "x", TODAY, TODAY, NOT_LISTED, null, false)), List.of(),
                Optional.empty(), List.of(), List.of(), List.of());
    }

    private static Directory with(GradeCategory category) {
        Directory d = TestStudent.directory();
        return new Directory(d.me(), d.schoolClass(), d.school(), d.subjects(), d.people(), d.lessons(), d.classrooms(),
                Map.of(category.id(), category), d.gradeComments(), d.attendanceTypes(), d.eventCategories(),
                d.noteCategories());
    }

    private LibrusData librus(Children children) {
        return new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public Directory directory(String childId) {
                if (cached == null) {
                    loads++;
                    if (loads == throttledLoad) {
                        throw new LibrusException.ServiceUnavailable("HTTP 429");
                    }
                    cached = librusHas;
                }
                return cached;
            }

            @Override
            public void forgetDirectoryOf(String childId) {
                cached = null;
            }

            @Override
            public StudentRecords records(String childId) {
                return records;
            }

            @Override
            public MessagePage messages(String childId, Mailbox mailbox, int page) {
                return new MessagePage(List.of(), 0, page, 50);
            }
        };
    }

    private TimelineRepository timeline() {
        return new TimelineRepository(null) {
            @Override
            public Set<String> knownKeys(String childId) {
                return Set.of("GRADE:old");
            }

            @Override
            public int insertNew(List<TimelineEntry> entries) {
                stored.addAll(entries);
                return entries.size();
            }
        };
    }

    private static LoginRejections noRejections() {
        return new LoginRejections(null, Duration.ofMinutes(15)) {
            @Override
            void record(String childId, boolean rejected, Instant at) {
                assertThat(rejected).isFalse();
            }
        };
    }
}
