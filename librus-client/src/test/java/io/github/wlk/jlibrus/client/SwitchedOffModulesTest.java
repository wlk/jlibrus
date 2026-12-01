package io.github.wlk.jlibrus.client;

import io.github.wlk.jlibrus.client.ScriptedServer.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Modules a school may switch off read as empty; core resources still fail loudly. A calendar module that
 * answered recently and is refused now also marks the calendar as incomplete.
 */
class SwitchedOffModulesTest {

    private final ScriptedServer server = new ScriptedServer();

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void switchedOffModulesReadAsEmptyButCoreResourcesFail() {
        // every gateway resource without a route answers 404
        server.happyLogin("DZIENNIKSID=d; Path=/", "oauth_token=t; Path=/")
                .on("/gateway/api/2.0/Notes", Reply.json(403, "{}"))
                .on("/gateway/api/2.0/LuckyNumbers", Reply.json(401, "{\"Message\":\"Insufficient scopes\"}"));
        LibrusAccount account = LibrusAccount.builder(new Credentials("1u", "p"))
                .endpoints(LibrusEndpoints.singleHost(server.base())).build();

        assertThat(account.classrooms()).isEmpty();
        assertThat(account.gradeComments()).isEmpty();
        assertThat(account.eventCategories()).isEmpty();
        assertThat(account.noteCategories()).isEmpty();
        assertThat(account.behaviour()).isEmpty();
        assertThat(account.notes()).isEmpty();
        assertThat(account.announcements()).isEmpty();
        assertThat(account.luckyNumber()).isEmpty();
        assertThat(account.timetable(LocalDate.of(2026, 11, 25))).isEmpty();
        assertThat(account.events()).isEmpty();
        assertThat(account.homework()).isEmpty();
        assertThat(account.parentMeetings()).isEmpty();
        assertThat(account.schoolFreeDays()).isEmpty();
        assertThat(account.teacherAbsences()).isEmpty();
        assertThat(account.justifications()).isEmpty();
        assertThat(account.schoolTrips()).isEmpty();
        assertThat(account.descriptiveGrades()).isEmpty();
        assertThatThrownBy(account::grades).isInstanceOf(LibrusException.ModuleUnavailable.class);
    }

    @Test
    void refusalOfACalendarModuleThatAnsweredRecentlyReadsAsEmptyButMarksTheCalendarIncomplete() {
        AtomicInteger status = new AtomicInteger(200);
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-25T08:00:00Z"));
        server.happyLogin("DZIENNIKSID=d; Path=/", "oauth_token=t; Path=/")
                .on("/gateway/api/2.0/HomeWorks", s -> Reply.json(status.get(), "{\"HomeWorks\":[]}"));
        LibrusAccount account = LibrusAccount.builder(new Credentials("1u", "p"))
                .endpoints(LibrusEndpoints.singleHost(server.base())).clock(new SettableClock(now)).build();
        assertThat(account.events()).isEmpty();
        assertThat(account.calendarIncomplete()).isFalse();

        status.set(404);
        now.set(now.get().plus(Duration.ofHours(23)));
        assertThat(account.events()).as("a refusal never fails the read").isEmpty();
        assertThat(account.calendarIncomplete()).as("answered a day ago at most: maybe a stray refusal").isTrue();

        now.set(now.get().plus(Duration.ofHours(1)));
        assertThat(account.calendarIncomplete()).as("away for a whole day: switched off").isFalse();

        now.set(now.get().minus(Duration.ofHours(1)));
        status.set(200);
        assertThat(account.events()).isEmpty();
        assertThat(account.calendarIncomplete()).as("it answers again").isFalse();
    }

    @Test
    void onlyCalendarModulesThatAnsweredBeforeMakeTheCalendarIncomplete() {
        AtomicInteger status = new AtomicInteger(200);
        server.happyLogin("DZIENNIKSID=d; Path=/", "oauth_token=t; Path=/")
                .on("/gateway/api/2.0/Notes", s -> Reply.json(status.get(), "{\"Notes\":[]}"))
                .on("/gateway/api/2.0/Timetables", s -> Reply.json(status.get(), "{\"Timetable\":{}}"));
        LibrusAccount account = LibrusAccount.builder(new Credentials("1u", "p"))
                .endpoints(LibrusEndpoints.singleHost(server.base())).build();
        assertThat(account.notes()).isEmpty();
        assertThat(account.events()).as("HomeWorks never answered: switched off").isEmpty();

        status.set(403);
        assertThat(account.notes()).isEmpty();
        assertThat(account.calendarIncomplete()).as("notes are not on the calendar").isFalse();

        status.set(200);
        assertThat(account.timetable(LocalDate.of(2026, 11, 25))).isEmpty();
        status.set(403);
        assertThat(account.timetable(LocalDate.of(2026, 12, 2))).as("another week, same module").isEmpty();
        assertThat(account.calendarIncomplete()).isTrue();
    }

    private static final class SettableClock extends Clock {
        private final AtomicReference<Instant> now;

        SettableClock(AtomicReference<Instant> now) {
            this.now = now;
        }

        @Override
        public Instant instant() {
            return now.get();
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
