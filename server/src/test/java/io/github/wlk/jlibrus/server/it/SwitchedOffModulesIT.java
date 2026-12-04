package io.github.wlk.jlibrus.server.it;

import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.persistence.TimelineRepository;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.in;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

/**
 * A school that does not use attendance or grades (Librus refuses those resources), configured with those modules,
 * the timetable, lucky number and messages switched off: the rest works and nothing of the switched-off modules is
 * read or shown.
 */
@QuarkusTest
@QuarkusTestResource(MockLibrusResource.class)
@TestProfile(SwitchedOffModulesIT.Profile.class)
class SwitchedOffModulesIT {

    private static final String OLA = "/api/children/1234567u";
    private static final List<String> HIDDEN_TYPES =
            List.of("GRADE", "ATTENDANCE", "LUCKY_NUMBER", "MESSAGE", "LESSON", "TIMETABLE_CHANGE");

    /** Switched off as in the environment; values are not case-sensitive. */
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("LIBRUS_MODULE_ATTENDANCE", "false",
                    "LIBRUS_MODULE_GRADES", "false",
                    "LIBRUS_MODULE_TIMETABLE", "FALSE",
                    "LIBRUS_MODULE_LUCKY_NUMBER", "false",
                    "LIBRUS_MODULE_MESSAGES", "false",
                    "LIBRUS_MODULE_HOMEWORK", "true");
        }
    }

    @Inject
    TimelineRepository timeline;

    private String cookie;

    @BeforeEach
    void schoolWithoutAttendanceAndGrades() {
        MockLibrusResource.mock().state()
                .switchOff("Attendances", "Attendances/Types", "Lessons", "Grades", "Grades/Categories");
        cookie = Session.login();
    }

    @AfterEach
    void switchBackOn() {
        MockLibrusResource.mock().state().switchOnEverything();
    }

    @Test
    void listsOnlyTheModulesThatAreOn() {
        Session.as(cookie).get("/api/modules").then().statusCode(200)
                .body("$", not(hasItem("ATTENDANCE"))).body("$", not(hasItem("MESSAGES")))
                .body("$", not(hasItem("TIMETABLE"))).body("$", not(hasItem("LUCKY_NUMBER")))
                .body("$", not(hasItem("GRADES")))
                .body("$", hasItem("JUSTIFICATIONS")).body("$", hasItem("HOMEWORK"));
    }

    @Test
    void childrenAreReadableAlthoughLibrusRefusesTheSwitchedOffModules() {
        Session.as(cookie).get("/api/children").then().statusCode(200)
                .body("name", containsInAnyOrder("Ola Kowalska", "Janek"));
    }

    @Test
    void screensOfSwitchedOffModulesAreNotFound() {
        for (String path : List.of("/grades", "/timetable", "/messages", "/messages/unread", "/messages/recipients")) {
            Session.as(cookie).get(OLA + path).then().statusCode(404).body("error", equalTo("module_switched_off"));
        }
        Session.as(cookie).contentType("application/json").body(Map.of("recipientIds", List.of("1"), "topic", "t",
                "text", "x")).post(OLA + "/messages").then().statusCode(404);
        Session.as(cookie).get(OLA + "/descriptive-grades").then().statusCode(200);
        Session.as(cookie).get(OLA + "/homework").then().statusCode(200);
    }

    @Test
    void attendanceScreenKeepsJustificationsWithoutReadingAbsences() {
        Session.as(cookie).get(OLA + "/attendance").then().statusCode(200)
                .body("stats.lessons", equalTo(0)).body("absences", empty())
                .body("justifications.status", hasItem("ACCEPTED"));
    }

    @Test
    void dashboardLeavesOutLessonsLuckyNumberAndMessages() {
        Session.as(cookie).get(OLA + "/dashboard").then().statusCode(200)
                .body("child.name", equalTo("Ola Kowalska"))
                .body("lessons", empty()).body("luckyNumber", nullValue()).body("unreadMessages", nullValue())
                .body("upcoming.type", everyItem(not(in(HIDDEN_TYPES))));
    }

    @Test
    void entryTypesAndAgendaLeaveOutSwitchedOffModules() {
        Session.as(cookie).get("/api/entry-types").then().statusCode(200)
                .body("id", everyItem(not(in(HIDDEN_TYPES)))).body("id", hasItem("EVENT"));
        LocalDate today = LocalDate.now();
        Session.as(cookie).get(OLA + "/agenda?from=" + today + "&to=" + today.plusDays(14)).then().statusCode(200)
                .body("type", hasItem("EVENT")).body("type", everyItem(not(in(HIDDEN_TYPES))));
    }

    @Test
    void savingASubscriptionKeepsTheTypesOfSwitchedOffModules() {
        String id = Session.as(cookie).contentType("application/json")
                .body(Map.of("email", "mama@example.pl", "frequencies", List.of("DAILY"),
                        "types", List.of("GRADE", "EVENT"), "childIds", List.of()))
                .post("/api/subscriptions").then().statusCode(200).extract().path("id");

        Session.as(cookie).contentType("application/json")
                .body(Map.of("email", "babcia@example.pl", "frequencies", List.of("WEEKLY"),
                        "types", List.of("HOMEWORK"), "childIds", List.of(), "enabled", true))
                .put("/api/subscriptions/" + id).then().statusCode(200)
                .body("email.value", equalTo("babcia@example.pl"))
                .body("types", containsInAnyOrder("GRADE", "HOMEWORK"));
    }

    @Test
    void aFeedOfOnlySwitchedOffTypesCanBeRenamedAndKeepsThem() {
        String id = Session.as(cookie).contentType("application/json")
                .body(Map.of("name", "Plan", "childIds", List.of(), "types", List.of("LESSON")))
                .post("/api/feeds").then().statusCode(200).extract().path("id");

        Session.as(cookie).contentType("application/json")
                .body(Map.of("name", "Plan lekcji", "childIds", List.of(), "types", List.of()))
                .put("/api/feeds/" + id).then().statusCode(200)
                .body("name", equalTo("Plan lekcji")).body("types", containsInAnyOrder("LESSON"));
    }

    @Test
    void timelineAndSummariesLeaveOutEntriesOfSwitchedOffModules() {
        Session.as(cookie).post("/api/refresh").then().statusCode(200);
        Instant now = Instant.now();
        timeline.insertNew(List.of(new TimelineEntry("1234567u", "G-before-switch-off", EntryType.GRADE,
                "Kept from before the switch-off", null, null, null, null, now, now)));

        Session.as(cookie).get(OLA + "/timeline").then().statusCode(200)
                .body("type", not(empty())).body("type", everyItem(not(in(HIDDEN_TYPES))));
        Session.as(cookie).get(OLA + "/dashboard").then().statusCode(200)
                .body("recent.type", everyItem(not(in(HIDDEN_TYPES))));
        String id = Session.as(cookie).contentType("application/json")
                .body(Map.of("email", "tata@example.pl", "frequencies", List.of("DAILY"),
                        "types", List.of("GRADE", "EVENT", "LESSON"), "childIds", List.of()))
                .post("/api/subscriptions").then().statusCode(200).extract().path("id");
        Session.as(cookie).get("/api/subscriptions/" + id + "/preview?frequency=daily").then().statusCode(200)
                .body("html", not(containsString("Kept from before the switch-off")));
    }
}
