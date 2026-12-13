package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.model.TimetableEntry;
import io.github.wlk.jlibrus.server.config.AppContext;
import io.github.wlk.jlibrus.server.domain.EnabledModules;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.TestStudent;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.student.Directory;
import io.github.wlk.jlibrus.server.domain.student.StudentRecords;
import io.github.wlk.jlibrus.server.domain.view.ChildView;
import io.github.wlk.jlibrus.server.domain.view.Dashboard;
import io.github.wlk.jlibrus.server.domain.view.FamilyDashboard;
import io.github.wlk.jlibrus.server.librus.Children;
import io.github.wlk.jlibrus.server.librus.LibrusData;
import io.github.wlk.jlibrus.server.librus.LibrusSettings;
import io.github.wlk.jlibrus.server.persistence.TimelineRepository;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class ChildServiceTest {

    private final Children children = new Children(new SmallRyeConfigBuilder()
            .withSources(new PropertiesConfigSource(Map.of(
                    "LIBRUS_ACCOUNT_1_LOGIN", "1111111u", "LIBRUS_ACCOUNT_1_PASSWORD", "secret",
                    "LIBRUS_ACCOUNT_1_NAME", "Ala",
                    "LIBRUS_ACCOUNT_2_LOGIN", "2222222u", "LIBRUS_ACCOUNT_2_PASSWORD", "secret"), "test", 100))
            .build(), new OfflineSettings());

    @Test
    void childWhoseDetailsCannotBeBuiltIsStillListed() {
        LibrusData unreadable = new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public Directory directory(String childId) {
                throw new IllegalStateException("Duplicate subject id in " + childId);
            }
        };
        ChildService service = new ChildService(children, unreadable, null,
                new AppContext(Clock.systemUTC(), ZoneId.of("Europe/Warsaw"), Locale.ROOT, null, EnabledModules.all()));

        assertThat(service.list()).containsExactly(
                new ChildView("1111111u", "Ala", null, null),
                new ChildView("2222222u", "2222222u", null, null));
    }

    @Test
    void namesFollowTheConfigurationAndCannotBeChangedByWhoeverReadsThem() {
        ChildService service = new ChildService(children, readable(new LibrusException.ServiceUnavailable("down")),
                noTimeline(), at("2026-11-23T08:00:00Z"));

        Map<String, String> names = service.names();

        assertThat(names).containsExactly(Map.entry("1111111u", "Ala"), Map.entry("2222222u", "Ola Kowalska"));
        assertThat(names).isUnmodifiable();
    }

    @Test
    void childWhoseLibrusFailsIsAskedOnceForTheFamilyDashboardAndShownWithTheReason() {
        List<String> asked = new ArrayList<>();
        LibrusData down = new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public Directory directory(String childId) {
                asked.add(childId);
                throw new LibrusException.ServiceUnavailable("Librus timed out");
            }

            @Override
            public List<TimetableEntry> timetable(String childId, LocalDate monday) {
                return List.of();
            }
        };
        ChildService service = new ChildService(children, down, null,
                new AppContext(Clock.systemUTC(), ZoneId.of("Europe/Warsaw"), Locale.ROOT, null, EnabledModules.all()));

        assertThat(service.family().children()).extracting(FamilyDashboard.ChildDay::child, FamilyDashboard.ChildDay::error)
                .containsExactly(
                        tuple(new ChildView("1111111u", "Ala", null, null), "Librus timed out"),
                        tuple(new ChildView("2222222u", "2222222u", null, null), "Librus timed out"));
        // every further try waits for Librus again (a timeout is 30 s by default)
        assertThat(asked).containsExactly("1111111u", "2222222u");
    }

    @Test
    void childWhoseDashboardCannotBeBuiltIsShownWithoutLeakingTheError() {
        LibrusData unreadable = new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public Directory directory(String childId) {
                throw new IllegalStateException("Duplicate subject id in " + childId);
            }

            @Override
            public List<TimetableEntry> timetable(String childId, LocalDate monday) {
                return List.of();
            }
        };
        ChildService service = new ChildService(children, unreadable, null,
                new AppContext(Clock.systemUTC(), ZoneId.of("Europe/Warsaw"), Locale.ROOT, null, EnabledModules.all()));

        assertThat(service.family().children()).extracting(FamilyDashboard.ChildDay::child, FamilyDashboard.ChildDay::error)
                .containsExactly(
                        tuple(new ChildView("1111111u", "Ala", null, null), "Unexpected error"),
                        tuple(new ChildView("2222222u", "2222222u", null, null), "Unexpected error"));
    }

    @Test
    void unreadCountThatCannotBeReadIsUnknownAndTheDashboardIsStillShown() {
        ChildService librusFails = new ChildService(children, readable(new LibrusException.ServiceUnavailable("down")),
                noTimeline(), at("2026-11-23T08:00:00Z"));
        ChildService serverFails = new ChildService(children, readable(new IllegalStateException("bad counts")),
                noTimeline(), at("2026-11-23T08:00:00Z"));

        assertThat(librusFails.dashboard("1111111u").unreadMessages()).isNull();
        Dashboard dashboard = serverFails.dashboard("1111111u");
        assertThat(dashboard.unreadMessages()).isNull();
        assertThat(dashboard.lessons()).isNotEmpty();
    }

    @Test
    void anAccountWithoutMessagesShowsNoUnreadCountAndDoesNotWarnOnEveryView() {
        ChildService service = new ChildService(children, readable(new LibrusException.ModuleUnavailable(
                "The messages module is not enabled for this account")), noTimeline(), at("2026-11-23T08:00:00Z"));
        List<LogRecord> warnings = new ArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord logRecord) {
                if (logRecord.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warnings.add(logRecord);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        java.util.logging.Logger log = java.util.logging.Logger.getLogger(ChildService.class.getName());
        log.addHandler(capture);
        try {
            assertThat(service.dashboard("1111111u").unreadMessages()).isNull();
            assertThat(service.dashboard("1111111u").unreadMessages()).isNull();
        } finally {
            log.removeHandler(capture);
        }

        assertThat(warnings).isEmpty();
    }

    @Test
    void dashboardReadsTheClockOnceSoItsDayOfLessonsIsNeverOneThatIsOver() {
        // Monday 23:59:59.999 in Warsaw (after school, so Tuesday's lessons); a later read of the clock is Tuesday
        Clock ticking = new TickingClock(Instant.parse("2026-11-23T22:59:59.999Z"), ZoneOffset.UTC);
        ChildService service = new ChildService(children, readable(new LibrusException.ServiceUnavailable("down")),
                noTimeline(), new AppContext(ticking, ZoneId.of("Europe/Warsaw"), Locale.ROOT, null,
                EnabledModules.all()));

        Dashboard dashboard = service.dashboard("1111111u");

        assertThat(dashboard.today()).isEqualTo(LocalDate.of(2026, 11, 23));
        assertThat(dashboard.lessonsDay()).isEqualTo(LocalDate.of(2026, 11, 24));
    }

    @Test
    void calendarIsAskedAboutExactlyTheTimetableWeeksAnAgendaReads() {
        // a Wednesday; an agenda reads lessons from the week of today - 7 to the week of today + 21
        LocalDate today = LocalDate.of(2026, 11, 25);
        List<Collection<LocalDate>> asked = new ArrayList<>();
        LibrusData recording = new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public boolean calendarIncomplete(String childId, Collection<LocalDate> timetableWeeks) {
                asked.add(timetableWeeks);
                return true;
            }
        };
        ChildService service = new ChildService(children, recording, null, new AppContext(
                Clock.fixed(Instant.parse("2026-11-25T09:00:00Z"), ZoneOffset.UTC), ZoneId.of("Europe/Warsaw"),
                Locale.ROOT, null, EnabledModules.all()));

        assertThat(service.calendarIncomplete("1111111u", today.minusDays(30), today.plusDays(180))).isTrue();
        assertThat(service.calendarIncomplete("1111111u", today, today)).isTrue();
        assertThat(service.calendarIncomplete("1111111u", today.plusDays(60), today.plusDays(90))).isTrue();

        assertThat(asked).containsExactly(
                List.of(LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 30),
                        LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 14)),
                List.of(LocalDate.of(2026, 11, 23)),
                List.of());
    }

    /** The test student's data for every child (lessons on Monday and Tuesday 2026-11-23/24); unread counts fail. */
    private LibrusData readable(RuntimeException unreadFailure) {
        return new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public Directory directory(String childId) {
                return TestStudent.directory();
            }

            @Override
            public StudentRecords records(String childId) {
                return TestStudent.records();
            }

            @Override
            public List<TimetableEntry> timetable(String childId, LocalDate monday) {
                return TestStudent.timetable().stream()
                        .filter(l -> !l.date().isBefore(monday) && l.date().isBefore(monday.plusWeeks(1))).toList();
            }

            @Override
            public Map<String, Integer> unreadCounts(String childId) {
                throw unreadFailure;
            }
        };
    }

    /** No recent changes, without a database. */
    private static TimelineRepository noTimeline() {
        return new TimelineRepository(null) {
            @Override
            public List<TimelineEntry> findRecent(String childId, Set<EntryType> types, int limit) {
                return List.of();
            }
        };
    }

    private static AppContext at(String instant) {
        return new AppContext(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC), ZoneId.of("Europe/Warsaw"),
                Locale.ROOT, null, EnabledModules.all());
    }

    /** A clock one millisecond later at every read, as when time passes between two reads. */
    private static final class TickingClock extends Clock {
        private final AtomicLong millis;
        private final ZoneId zone;

        TickingClock(Instant start, ZoneId zone) {
            this(new AtomicLong(start.toEpochMilli()), zone);
        }

        private TickingClock(AtomicLong millis, ZoneId zone) {
            this.millis = millis;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId other) {
            return new TickingClock(millis, other);
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis.getAndIncrement());
        }
    }

    /** Settings of accounts that are never contacted. */
    private static final class OfflineSettings implements LibrusSettings {
        @Override
        public Optional<String> endpointOverride() {
            return Optional.of("http://127.0.0.1:9");
        }

        @Override
        public Optional<String> userAgent() {
            return Optional.empty();
        }

        @Override
        public Duration requestTimeout() {
            return Duration.ofSeconds(1);
        }

        @Override
        public String timezone() {
            return "Europe/Warsaw";
        }

        @Override
        public double gradePlus() {
            return 0.5;
        }

        @Override
        public double gradeMinus() {
            return 0.25;
        }
    }
}
