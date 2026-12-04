package io.github.wlk.jlibrus.server.it;

import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.model.TimetableEntry;
import io.github.wlk.jlibrus.server.config.AppContext;
import io.github.wlk.jlibrus.server.domain.CalendarFeed;
import io.github.wlk.jlibrus.server.domain.EnabledModules;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.SecretTokens;
import io.github.wlk.jlibrus.server.domain.Subscription;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.summary.Frequency;
import io.github.wlk.jlibrus.server.domain.summary.SummaryRun;
import io.github.wlk.jlibrus.server.domain.student.Directory;
import io.github.wlk.jlibrus.server.domain.student.StudentRecords;
import io.github.wlk.jlibrus.server.librus.Children;
import io.github.wlk.jlibrus.server.librus.LibrusData;
import io.github.wlk.jlibrus.server.persistence.CalendarFeedRepository;
import io.github.wlk.jlibrus.server.persistence.DispatchRepository;
import io.github.wlk.jlibrus.server.persistence.Jdbc;
import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import io.github.wlk.jlibrus.server.persistence.SubscriptionRepository;
import io.github.wlk.jlibrus.server.persistence.TimelineRepository;
import io.github.wlk.jlibrus.server.service.ChildService;
import io.github.wlk.jlibrus.server.service.FeedService;
import io.github.wlk.jlibrus.server.service.LoginRejections;
import io.github.wlk.jlibrus.server.service.SummaryService;
import io.github.wlk.jlibrus.server.service.SyncService;
import io.quarkus.mailer.Mail;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/**
 * One part failing must not take the rest down: a child whose Librus login no longer works, or one subscriber whose
 * mail server refuses a summary. Runs in its own application so the failing account's login backoff stays here.
 * Each summary test uses its own frequency, because where the last run ended is kept per frequency.
 */
@QuarkusTest
@QuarkusTestResource(MockLibrusResource.class)
@TestProfile(PartialFailureIT.Profile.class)
class PartialFailureIT {

    /** A third child whose configured password is no longer valid, and a mail server that can refuse recipients. */
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("LIBRUS_ACCOUNT_3_LOGIN", "1111111u",
                    "LIBRUS_ACCOUNT_3_PASSWORD", "stale",
                    "LIBRUS_ACCOUNT_3_NAME", "Zosia");
        }

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(FlakyMailer.class);
        }
    }

    @Inject
    SummaryService summaries;

    @Inject
    FlakyMailer mailer;

    @Inject
    TimelineRepository timeline;

    @Inject
    SubscriptionRepository subscriptionRepository;

    @Inject
    DispatchRepository dispatches;

    @Inject
    SettingRepository settings;

    @Inject
    ChildService childService;

    @Inject
    SyncService sync;

    @Inject
    AppContext context;

    @Inject
    LibrusData data;

    @Inject
    Children children;

    @Inject
    LoginRejections rejections;

    @Inject
    Jdbc jdbc;

    @Inject
    CalendarFeedRepository feedRepository;

    private String cookie;

    @BeforeEach
    void setUp() {
        cookie = Session.login();
    }

    /** Tests that move a clock store rejections dated in the future; no other test may find them. */
    @AfterEach
    void forgetRecordedRejections() {
        children.ids().forEach(id -> settings.remove("login." + id + ".rejected"));
    }

    @Test
    void childWithFailingLoginDoesNotHideTheOtherChildren() {
        Session.as(cookie).get("/api/children").then().statusCode(200)
                .body("id", contains("1234567u", "7654321u", "1111111u"))
                .body("[0].className", notNullValue())
                .body("[2].name", equalTo("Zosia"))
                .body("[2].className", nullValue());
    }

    @Test
    void childWithFailingLoginIsShownWithTheReasonOnTheFamilyDashboardBesideTheOthers() {
        Session.as(cookie).get("/api/dashboard").then().statusCode(200)
                .body("children.child.id", contains("1234567u", "7654321u", "1111111u"))
                .body("children[0].error", nullValue())
                .body("children[0].lessonsDay", notNullValue())
                .body("children[2].child.name", equalTo("Zosia"))
                .body("children[2].error", notNullValue())
                .body("upcoming.childId", not(hasItem("1111111u")));
    }

    @Test
    void childIsLeftOutOfFeedsOnceSyncsSawItsLoginRejectedForADayEvenAcrossARestart() {
        MovableClock clock = new MovableClock(Instant.now());
        AppContext moved = new AppContext(clock, context.zone(), context.locale(), context.scale(), context.modules());
        // syncs a day apart, so that two of them make a run of rejected logins a day long
        LoginRejections rejections = new LoginRejections(settings, Duration.ofHours(25));
        SyncService syncs = new SyncService(children, data, childService, timeline, moved, rejections);
        String token = feedRepository.findAll().stream().filter(feed -> feed.childIds().isEmpty()).findFirst()
                .orElseThrow().token();

        syncs.syncAll();
        assertThatThrownBy(() -> new FeedService(feedRepository, childService, moved, rejections, Duration.ofHours(24))
                .render(token)).isInstanceOf(LibrusException.ServiceUnavailable.class);

        clock.advance(Duration.ofHours(25));
        syncs.syncAll();
        FeedService restarted = new FeedService(feedRepository, childService, moved,
                new LoginRejections(settings, Duration.ofMinutes(15)), Duration.ofHours(24));
        assertThat(restarted.render(token)).get(InstanceOfAssertFactories.STRING)
                .contains("BEGIN:VEVENT").doesNotContain("Zosia:");
    }

    @Test
    void rejectionThatSyncsStoppedSeeingNoLongerLeavesTheChildOut() {
        MovableClock clock = new MovableClock(Instant.now());
        AppContext moved = new AppContext(clock, context.zone(), context.locale(), context.scale(), context.modules());
        LoginRejections daily = new LoginRejections(settings, Duration.ofHours(25));
        SyncService syncs = new SyncService(children, data, childService, timeline, moved, daily);
        String token = feedRepository.findAll().stream().filter(feed -> feed.childIds().isEmpty()).findFirst()
                .orElseThrow().token();
        syncs.syncAll();
        clock.advance(Duration.ofHours(25));
        syncs.syncAll();

        // the server was down for three days: nothing says the login is still rejected
        clock.advance(Duration.ofDays(3));
        FeedService restarted = new FeedService(feedRepository, childService, moved,
                new LoginRejections(settings, Duration.ofMinutes(15)), Duration.ofHours(24));

        assertThatThrownBy(() -> restarted.render(token)).isInstanceOf(LibrusException.ServiceUnavailable.class);
    }

    @Test
    void failingRejectionStoreNeitherStopsTheOtherChildrenNorBreaksFeeds() {
        LoginRejections broken = new LoginRejections(new SettingRepository(jdbc) {
            @Override
            public Optional<String> get(String key) {
                throw new IllegalStateException("database refused the read");
            }
        }, Duration.ofMinutes(15));
        String token = feedRepository.findAll().stream().filter(feed -> feed.childIds().isEmpty()).findFirst()
                .orElseThrow().token();

        assertThat(new SyncService(children, data, childService, timeline, context, broken).syncAll())
                .extracting(SyncService.Result::childId).containsExactly("1234567u", "7654321u", "1111111u");
        assertThatThrownBy(() -> new FeedService(feedRepository, childService, context, broken, Duration.ofHours(24))
                .render(token)).isInstanceOf(LibrusException.ServiceUnavailable.class);
    }

    @Test
    void childWhoseNameCannotBeReadIsNeverShownByItsLoginInAFeed() {
        AtomicInteger directoryReads = new AtomicInteger();
        ChildService flaky = new ChildService(children, new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public Directory directory(String childId) {
                if ("7654321u".equals(childId) && directoryReads.getAndIncrement() == 0) {
                    throw new LibrusException.ServiceUnavailable("Librus is unavailable (HTTP 503)");
                }
                return data.directory(childId);
            }

            @Override
            public StudentRecords records(String childId) {
                return data.records(childId);
            }

            @Override
            public List<TimetableEntry> timetable(String childId, LocalDate monday) {
                return data.timetable(childId, monday);
            }
        }, timeline, context);
        CalendarFeed both = feedRepository.save(new CalendarFeed(UUID.randomUUID().toString(), "Oboje bez nazw",
                SecretTokens.newToken(), Set.of("1234567u", "7654321u"), Set.of(EntryType.EVENT), Instant.now()));
        FeedService feeds = new FeedService(feedRepository, flaky, context, rejections, Duration.ofHours(24));

        assertThatThrownBy(() -> feeds.render(both.token())).isInstanceOf(LibrusException.ServiceUnavailable.class);
        assertThat(feeds.render(both.token())).get(InstanceOfAssertFactories.STRING)
                .contains("BEGIN:VEVENT").doesNotContain("7654321u:");
    }

    @Test
    void calendarReadWhileLibrusRefusedOneOfItsModulesIsNotDrawn() {
        ChildService refused = new ChildService(children, new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public boolean calendarIncomplete(String childId, Collection<LocalDate> timetableWeeks) {
                return "7654321u".equals(childId);
            }

            @Override
            public Directory directory(String childId) {
                return data.directory(childId);
            }

            @Override
            public StudentRecords records(String childId) {
                return data.records(childId);
            }

            @Override
            public List<TimetableEntry> timetable(String childId, LocalDate monday) {
                return data.timetable(childId, monday);
            }
        }, timeline, context);
        CalendarFeed both = feedRepository.save(new CalendarFeed(UUID.randomUUID().toString(), "Oboje, jeden niepelny",
                SecretTokens.newToken(), Set.of("1234567u", "7654321u"), Set.of(EntryType.EVENT), Instant.now()));
        CalendarFeed other = feedRepository.save(new CalendarFeed(UUID.randomUUID().toString(), "Tylko pelny",
                SecretTokens.newToken(), Set.of("1234567u"), Set.of(EntryType.EVENT), Instant.now()));
        FeedService feeds = new FeedService(feedRepository, refused, context, rejections, Duration.ofHours(24));

        assertThatThrownBy(() -> feeds.render(both.token())).isInstanceOf(LibrusException.ServiceUnavailable.class)
                .hasMessage("Calendar temporarily unavailable");
        assertThat(feeds.render(other.token())).get(InstanceOfAssertFactories.STRING).contains("BEGIN:VEVENT");
    }

    @Test
    void savingAFeedDropsItsLastGoodCalendarEvenWhenTheSelectionComesBack() {
        FeedService feeds = new FeedService(feedRepository, childService, context, rejections, Duration.ofHours(24));
        CalendarFeed feed = feeds.create("Tam i z powrotem", Set.of("1234567u"), Set.of(EntryType.EVENT));
        assertThat(feeds.render(feed.token())).isPresent();
        feeds.update(feed.id(), feed.name(), feed.childIds(), Set.of(EntryType.HOMEWORK));
        feeds.update(feed.id(), feed.name(), feed.childIds(), Set.of(EntryType.EVENT));

        librusOutage(true);
        try {
            assertThatThrownBy(() -> feeds.render(feed.token())).isInstanceOf(LibrusException.ServiceUnavailable.class);
        } finally {
            librusOutage(false);
        }
    }

    @Test
    void lastGoodCalendarDrawnForAnotherSelectionIsNotServed() {
        CalendarFeed feed = feedRepository.save(new CalendarFeed(UUID.randomUUID().toString(), "Zmieniany",
                SecretTokens.newToken(), Set.of("1234567u"), Set.of(EntryType.EVENT), Instant.now()));
        FeedService feeds = new FeedService(feedRepository, childService, context, rejections, Duration.ofHours(24));
        assertThat(feeds.render(feed.token())).isPresent();
        // a render that started before the feed was saved again leaves its copy behind
        feedRepository.save(new CalendarFeed(feed.id(), feed.name(), feed.token(), feed.childIds(),
                Set.of(EntryType.HOMEWORK), feed.createdAt()));

        librusOutage(true);
        try {
            assertThatThrownBy(() -> feeds.render(feed.token())).isInstanceOf(LibrusException.ServiceUnavailable.class);
        } finally {
            librusOutage(false);
        }
    }

    /** A clock the test moves by hand. */
    static final class MovableClock extends Clock {
        private volatile Instant now;

        MovableClock(Instant start) {
            now = start;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void childWhoseDataBreaksTheServerNeitherBreaksNorLeaksThroughFeedsAndSummaries() {
        ChildService unparsable = new ChildService(children, new LibrusData(children, null, EnabledModules.all()) {
            @Override
            public List<TimetableEntry> timetable(String childId, LocalDate monday) {
                if ("7654321u".equals(childId)) {
                    throw new NumberFormatException("For input string: \"7654321u-lesson\"");
                }
                return data.timetable(childId, monday);
            }
        }, timeline, context);
        CalendarFeed both = feedRepository.save(new CalendarFeed(UUID.randomUUID().toString(), "Oboje",
                SecretTokens.newToken(), Set.of("1234567u", "7654321u"), Set.of(EntryType.EVENT), Instant.now()));
        FeedService feeds = new FeedService(feedRepository, unparsable, context, rejections, Duration.ofHours(24));
        SummaryService summaries = new SummaryService(subscriptionRepository, dispatches, timeline, settings,
                unparsable, sync, mailer, context);

        assertThatThrownBy(() -> feeds.render(both.token())).isInstanceOf(LibrusException.ServiceUnavailable.class)
                .hasMessage("Calendar temporarily unavailable");
        try {
            assertThat(summaries.sendDue(Frequency.WEEKLY, Instant.now(), false)).as("postponed").isZero();
            assertThat(settings.get("summary.weekly.run")).as("kept for a retry").isPresent();
        } finally {
            settings.remove("summary.weekly.run");
        }
    }

    @Test
    void calendarOfOnlyBrokenChildrenIsNeverServedEmpty() {
        String path = Session.as(cookie).contentType("application/json")
                .body(Map.of("name", "Tylko Zosia", "types", List.of("EVENT", "HOMEWORK"), "childIds", List.of("1111111u")))
                .post("/api/feeds").then().statusCode(200).extract().path("path");

        RestAssured.get(path).then().statusCode(503).header("Retry-After", equalTo("300"))
                .body("message", equalTo("Calendar temporarily unavailable"))
                .body(not(containsString("1111111u")));
    }

    @Test
    void attemptThatThrowsNeitherBlocksOtherFrequenciesNorRetriesForever() {
        BreakableTimeline broken = new BreakableTimeline(jdbc);
        SummaryService service = new SummaryService(subscriptionRepository, dispatches, broken, settings,
                childService, sync, mailer, context);
        subscribe("loop-weekly@example.pl", "weekly");
        mailer.refuse("loop-weekly@example.pl");
        service.sendDue(Frequency.WEEKLY, Instant.now(), false);
        broken.broken = true;
        try {
            assertThatThrownBy(() -> service.sendDue(Frequency.DAILY, Instant.now(), false))
                    .isInstanceOf(IllegalStateException.class);
            mailer.accept("loop-weekly@example.pl");

            service.retryPending();
            assertThat(mailer.sentTo("loop-weekly@example.pl")).hasSize(1);

            for (int retry = 2; retry < SummaryRun.MAX_ATTEMPTS; retry++) {
                service.retryPending();
            }
            assertThat(settings.get("summary.daily.run")).isEmpty();

            assertThatThrownBy(() -> service.sendDue(Frequency.DAILY)).isInstanceOf(IllegalStateException.class);
            assertThat(settings.get("summary.daily.run")).isEmpty();
        } finally {
            broken.broken = false;
        }
    }

    /** Timeline whose summary query fails while {@link #broken}, like a database that refuses reads. */
    static final class BreakableTimeline extends TimelineRepository {
        volatile boolean broken;

        BreakableTimeline(Jdbc jdbc) {
            super(jdbc);
        }

        @Override
        public List<TimelineEntry> findNoticed(Instant from, Instant to) {
            if (broken) {
                throw new IllegalStateException("database refused the read");
            }
            return super.findNoticed(from, to);
        }
    }

    @Test
    void refusedSummaryIsRetriedWithTheSameContentWithoutRepeatingTheOthers() {
        subscribe("retry-ok@example.pl", "weekly");
        subscribe("retry-refused@example.pl", "weekly");
        mailer.refuse("retry-refused@example.pl");

        assertThat(summaries.sendDue(Frequency.WEEKLY, Instant.now(), false)).isEqualTo(1);
        assertThat(mailer.sentTo("retry-refused@example.pl")).isEmpty();

        mailer.accept("retry-refused@example.pl");
        librusOutage(true);
        try {
            summaries.retryPending();
            assertThat(mailer.sentTo("retry-refused@example.pl")).hasSize(1);
        } finally {
            librusOutage(false);
        }
        summaries.retryPending();

        List<Mail> delivered = mailer.sentTo("retry-ok@example.pl");
        List<Mail> retried = mailer.sentTo("retry-refused@example.pl");
        assertThat(delivered).hasSize(1);
        assertThat(retried).hasSize(1);
        assertThat(retried.getFirst().getHtml()).isEqualTo(delivered.getFirst().getHtml());
    }

    @Test
    void nextRunAfterARefusedOneStartsWhereThatOneEnded() {
        subscribe("daily-ok@example.pl", "daily");
        subscribe("daily-refused@example.pl", "daily");
        Instant first = Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES);
        summaries.sendDue(Frequency.DAILY, first, false);

        notice("Daily one", first.plus(1, ChronoUnit.HOURS));
        mailer.refuse("daily-refused@example.pl");
        summaries.sendDue(Frequency.DAILY, first.plus(1, ChronoUnit.DAYS), false);
        notice("Daily two", first.plus(25, ChronoUnit.HOURS));
        mailer.accept("daily-refused@example.pl");
        summaries.sendDue(Frequency.DAILY, first.plus(2, ChronoUnit.DAYS), false);
        summaries.retryPending();

        assertThat(mentions("daily-ok@example.pl", "Daily one")).isEqualTo(1);
        assertThat(mentions("daily-ok@example.pl", "Daily two")).isEqualTo(1);
        assertThat(mentions("daily-refused@example.pl", "Daily two")).isEqualTo(1);
    }

    @Test
    void postponedRunPicksUpWhatTheOutageHeldBack() {
        subscribe("postponed@example.pl", "daily");
        settings.remove("summary.daily.until");
        Instant firedAt = aMinuteAgoToday();
        librusOutage(true);
        try {
            assertThat(summaries.sendDue(Frequency.DAILY, firedAt, false)).isZero();
        } finally {
            librusOutage(false);
        }
        notice("Held back by the outage", firedAt.plusSeconds(30));

        summaries.retryPending();

        assertThat(mentions("postponed@example.pl", "Held back by the outage")).isEqualTo(1);
    }

    @Test
    void unreadableEndOfThePreviousRunDoesNotStopTheSummaries() {
        subscribe("unreadable-until@example.pl", "daily");
        settings.put("summary.daily.until", "not an instant");
        Instant firedAt = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        notice("After the unreadable end", firedAt.minus(1, ChronoUnit.HOURS));

        summaries.sendDue(Frequency.DAILY, firedAt, false);

        assertThat(mentions("unreadable-until@example.pl", "After the unreadable end")).isEqualTo(1);
        assertThat(settings.get("summary.daily.until")).hasValue(firedAt.toString());
    }

    @Test
    void retryIncludesWhatItsOwnSyncNotices() {
        subscribe("own-sync@example.pl", "daily");
        settings.remove("summary.daily.until");
        AtomicBoolean recovered = new AtomicBoolean();
        SyncService noticing = new SyncService(children, data, childService, timeline, context, rejections) {
            @Override
            public List<Result> syncAll() {
                if (recovered.get()) {
                    notice("Noticed by the sync of the retry", Instant.now());
                }
                return super.syncAll();
            }
        };
        SummaryService service = new SummaryService(subscriptionRepository, dispatches, timeline, settings,
                childService, noticing, mailer, context);
        Instant firedAt = aMinuteAgoToday();
        librusOutage(true);
        try {
            assertThat(service.sendDue(Frequency.DAILY, firedAt, false)).isZero();
        } finally {
            librusOutage(false);
        }
        recovered.set(true);

        service.retryPending();

        assertThat(mentions("own-sync@example.pl", "Noticed by the sync of the retry")).isEqualTo(1);
    }

    @Test
    void runThatMailsNobodyLeavesItsEntriesToTheNextRun() {
        subscribe("twice-a-day@example.pl", "daily");
        settings.remove("summary.daily.until");
        Instant morning = LocalDate.now(context.zone()).minusDays(10).atTime(10, 0).atZone(context.zone()).toInstant();
        summaries.sendDue(Frequency.DAILY, morning, false);
        notice("Between two runs of one day", morning.plus(1, ChronoUnit.HOURS));

        // same day: every subscriber was already served for it, so nobody is mailed
        summaries.sendDue(Frequency.DAILY, morning.plus(8, ChronoUnit.HOURS), false);
        summaries.sendDue(Frequency.DAILY, morning.plus(32, ChronoUnit.HOURS), false);

        assertThat(mentions("twice-a-day@example.pl", "Between two runs of one day")).isEqualTo(1);
    }

    @Test
    void claimIsGivenBackWhenTheEndOfTheRunCannotBeStored() {
        AtomicBoolean refusing = new AtomicBoolean(true);
        SummaryService service = new SummaryService(subscriptionRepository, dispatches, timeline,
                new SettingRepository(jdbc) {
                    @Override
                    public void put(String key, String value) {
                        if (refusing.get() && key.endsWith(".until")) {
                            throw new IllegalStateException("database refused the write");
                        }
                        super.put(key, value);
                    }
                }, childService, sync, mailer, context);
        subscribe("until-refused@example.pl", "weekly");
        Instant at = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        String period = SummaryRun.scheduled(Frequency.WEEKLY, at, context.zone(), null).window(context.zone())
                .periodKey();
        String first = subscriptionRepository.findWanting(Frequency.WEEKLY).stream()
                .filter(s -> dispatches.claim(s.id(), Frequency.WEEKLY, period, at)).findFirst().orElseThrow().id();
        dispatches.release(first, Frequency.WEEKLY, period);
        try {
            assertThatThrownBy(() -> service.sendDue(Frequency.WEEKLY, at, false))
                    .isInstanceOf(IllegalStateException.class);

            assertThat(dispatches.claim(first, Frequency.WEEKLY, period, at)).as("free for the retry").isTrue();
        } finally {
            dispatches.release(first, Frequency.WEEKLY, period);
            settings.remove("summary.weekly.run");
            // other tests count the weekly mails of one run
            subscriptionRepository.findAll().stream().filter(s -> "until-refused@example.pl".equals(s.email().value()))
                    .forEach(s -> subscriptionRepository.delete(s.id()));
        }
    }

    @Test
    void failedWriteOfTheEndOfTheRunIsReportedEvenWhenTheClaimCannotBeGivenBack() {
        SummaryService service = new SummaryService(subscriptionRepository, new DispatchRepository(jdbc) {
            @Override
            public void release(String subscriptionId, Frequency frequency, String periodKey) {
                throw new IllegalStateException("database refused the delete");
            }
        }, timeline, new SettingRepository(jdbc) {
            @Override
            public void put(String key, String value) {
                if (key.endsWith(".until")) {
                    throw new IllegalStateException("database refused the write");
                }
                super.put(key, value);
            }
        }, childService, sync, mailer, context);
        subscribe("release-refused@example.pl", "weekly");
        Instant at = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        String period = SummaryRun.scheduled(Frequency.WEEKLY, at, context.zone(), null).window(context.zone())
                .periodKey();
        try {
            assertThatThrownBy(() -> service.sendDue(Frequency.WEEKLY, at, false))
                    .hasMessage("database refused the write")
                    .satisfies(e -> assertThat(e.getSuppressed()).singleElement()
                            .satisfies(s -> assertThat(s).hasMessage("database refused the delete")));
        } finally {
            subscriptionRepository.findWanting(Frequency.WEEKLY)
                    .forEach(s -> dispatches.release(s.id(), Frequency.WEEKLY, period));
            settings.remove("summary.weekly.run");
            subscriptionRepository.findAll().stream()
                    .filter(s -> "release-refused@example.pl".equals(s.email().value()))
                    .forEach(s -> subscriptionRepository.delete(s.id()));
        }
    }

    @Test
    void syncThatCannotRunCountsAsAnAttemptWithIncompleteData() {
        syncThatThrowsCountsAsAnAttempt(new LibrusException.ServiceUnavailable("Another sync is still running"));
    }

    @Test
    void brokenSyncCountsAsAnAttemptTooSoItsRunStillEnds() {
        syncThatThrowsCountsAsAnAttempt(new IllegalStateException("sync is broken"));
    }

    private void syncThatThrowsCountsAsAnAttempt(RuntimeException failure) {
        SyncService busy = new SyncService(children, data, childService, timeline, context, rejections) {
            @Override
            public List<Result> syncAll() {
                throw failure;
            }
        };
        SummaryService service = new SummaryService(subscriptionRepository, dispatches, timeline, settings,
                childService, busy, mailer, context);
        try {
            assertThat(service.sendDue(Frequency.MONTHLY, Instant.now(), false)).as("postponed").isZero();
            service.retryPending();

            assertThat(settings.get("summary.monthly.run").flatMap(run -> SummaryRun.decode(Frequency.MONTHLY, run)))
                    .get().extracting(SummaryRun::attempt).isEqualTo(2);
        } finally {
            settings.remove("summary.monthly.run");
        }
    }

    @Test
    void frequencyNobodyWantsStillMovesOnSoALaterSubscriberStartsFresh() {
        SummaryService service = new SummaryService(new SubscriptionRepository(jdbc) {
            @Override
            public List<Subscription> findWanting(Frequency frequency) {
                return List.of();
            }
        }, dispatches, timeline, settings, childService, sync, mailer, context);
        settings.remove("summary.weekly.until");
        Instant at = Instant.now().truncatedTo(ChronoUnit.MINUTES);

        service.sendDue(Frequency.WEEKLY, at, false);

        assertThat(settings.get("summary.weekly.until")).hasValue(at.toString());
    }

    @Test
    void pendingRunSurvivesARestartAndStopsAfterItsLastAttempt() {
        subscribe("monthly-refused@example.pl", "monthly");
        notice("Monthly one", Instant.now().minus(1, ChronoUnit.HOURS));
        mailer.refuse("monthly-refused@example.pl");
        summaries.sendDue(Frequency.MONTHLY, Instant.now(), false);

        SummaryService restarted = new SummaryService(subscriptionRepository, dispatches, timeline, settings,
                childService, sync, mailer, context);
        for (int retry = 1; retry < SummaryRun.MAX_ATTEMPTS; retry++) {
            restarted.retryPending();
        }
        mailer.accept("monthly-refused@example.pl");
        restarted.retryPending();

        assertThat(mailer.refusals("monthly-refused@example.pl")).isEqualTo(SummaryRun.MAX_ATTEMPTS);
        assertThat(mailer.sentTo("monthly-refused@example.pl")).isEmpty();
    }

    /**
     * The minute before this one. A postponed run only moves within its period, so these tests cannot run in the
     * first minute of a day, when a minute ago was yesterday.
     */
    private Instant aMinuteAgoToday() {
        Instant minuteAgo = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(1, ChronoUnit.MINUTES);
        assumeTrue(minuteAgo.atZone(context.zone()).toLocalDate().equals(LocalDate.now(context.zone())),
                "a minute ago was yesterday, so a run then and its retry now do not share a day");
        return minuteAgo;
    }

    private void subscribe(String email, String frequency) {
        Session.as(cookie).contentType("application/json")
                .body(Map.of("email", email, "frequencies", List.of(frequency),
                        "types", List.of("GRADE", "EVENT", "HOMEWORK", "LESSON", "TIMETABLE_CHANGE"), "childIds", List.of()))
                .post("/api/subscriptions").then().statusCode(200);
    }

    private void notice(String title, Instant noticedAt) {
        timeline.insertNew(List.of(new TimelineEntry("1234567u", "GRADE:it-" + title, EntryType.GRADE, title,
                null, null, null, null, null, noticedAt)));
    }

    private long mentions(String address, String title) {
        return mailer.sentTo(address).stream().filter(mail -> mail.getHtml().contains(title)).count();
    }

    private void librusOutage(boolean down) {
        MockLibrusResource.mock().state().setOutage(down);
        if (down) {
            MockLibrusResource.mock().state().expireSynergiaSessions();
            data.forgetEverything();
        }
    }
}
