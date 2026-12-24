package io.github.wlk.jlibrus.server.it;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

/** The read API end-to-end: server -> librus-client -> mock Librus. */
@QuarkusTest
@QuarkusTestResource(MockLibrusResource.class)
class ChildrenApiIT {

    private static final String OLA = "/api/children/1234567u";
    private String cookie;

    @BeforeEach
    void login() {
        cookie = Session.login();
    }

    @Test
    void listsConfiguredChildrenWithNamesAndLabels() {
        Session.as(cookie).get("/api/children").then().statusCode(200)
                .body("name", containsInAnyOrder("Ola Kowalska", "Janek"))
                .body("className", hasItem("4b"));
    }

    @Test
    void anUnknownMailboxIsABadRequestBeforeTheChildIsLookedUp() {
        Session.as(cookie).get("/api/children/nobody/messages/spam/1").then().statusCode(400)
                .body("error", equalTo("invalid_request"));
        Session.as(cookie).get("/api/children/nobody/messages?mailbox=spam").then().statusCode(400)
                .body("error", equalTo("invalid_request"));
    }

    @Test
    void unknownChildIs404() {
        Session.as(cookie).get("/api/children/nobody/grades").then().statusCode(404);
        Session.as(cookie).get("/api/children/nobody/dashboard").then().statusCode(404);
        Session.as(cookie).get("/api/children/nobody/timeline").then().statusCode(404);
    }

    @Test
    void dashboardShowsLessonsAgendaAndLuckyNumber() {
        Session.as(cookie).get(OLA + "/dashboard").then().statusCode(200)
                .body("child.name", equalTo("Ola Kowalska"))
                .body("upcoming", not(empty()))
                .body("unreadMessages", notNullValue());
    }

    @Test
    void familyDashboardShowsEveryChildTogether() {
        Session.as(cookie).get("/api/dashboard").then().statusCode(200)
                .body("today", notNullValue())
                .body("children.child.id", contains("1234567u", "7654321u"))
                .body("children.child.name", contains("Ola Kowalska", "Janek"))
                .body("children.error", everyItem(nullValue()))
                .body("children[0].luckyNumber", notNullValue())
                .body("upcoming.childId", hasItem("1234567u"))
                .body("upcoming[0].item.title", notNullValue());
    }

    @Test
    void gradesAttendanceTimetable() {
        Session.as(cookie).get(OLA + "/grades").then().statusCode(200).body("subject", hasItem("Matematyka"));
        Session.as(cookie).get(OLA + "/attendance").then().statusCode(200).body("stats.lessons", greaterThan(0));
        Session.as(cookie).get(OLA + "/timetable").then().statusCode(200).body("subject", hasItem("Matematyka"));
        Session.as(cookie).get(OLA + "/timetable?date=nope").then().statusCode(400).body("error", equalTo("invalid_request"));
    }

    @Test
    void agendaWithRangeValidation() {
        LocalDate today = LocalDate.now();
        Session.as(cookie).get(OLA + "/agenda?from=" + today + "&to=" + today.plusDays(14)).then().statusCode(200)
                .body("type", hasItem("EVENT"));
        Session.as(cookie).get(OLA + "/agenda?from=" + today + "&to=" + today.minusDays(1)).then().statusCode(400);
        Session.as(cookie).get(OLA + "/agenda?from=" + today).then().statusCode(400);
    }

    @Test
    void descriptiveGradesJustificationsAndTrips() {
        Session.as(cookie).get(OLA + "/descriptive-grades").then().statusCode(200)
                .body("subject", hasItem("Muzyka")).body("subject", hasItem("Język polski"));
        Session.as(cookie).get("/api/children/7654321u/descriptive-grades").then().statusCode(200).body("$", empty());
        Session.as(cookie).get(OLA + "/attendance").then().statusCode(200)
                .body("justifications.status", hasItem("ACCEPTED")).body("justifications.status", hasItem("PENDING"));
        Session.as(cookie).get(OLA + "/trips").then().statusCode(200).body("destination", hasItem("Teatr Lalek"));
        LocalDate today = LocalDate.now();
        Session.as(cookie).get(OLA + "/agenda?from=" + today + "&to=" + today.plusDays(60)).then().statusCode(200)
                .body("type", hasItem("SCHOOL_TRIP"));
    }

    @Test
    void homeworkBehaviourAnnouncements() {
        Session.as(cookie).get(OLA + "/homework").then().statusCode(200).body("topic", hasItem("Karta pracy"));
        Session.as(cookie).get(OLA + "/behaviour").then().statusCode(200).body("notes", not(empty()));
        Session.as(cookie).get(OLA + "/announcements").then().statusCode(200).body("title", hasItem("Dzień otwarty szkoły"));
        Session.as(cookie).post(OLA + "/announcements/nb-open-day/read").then().statusCode(204);
        Session.as(cookie).post(OLA + "/announcements/..%2Fx/read").then().statusCode(400);
    }

    @Test
    void messagesReadRecipientsAndSend() {
        Session.as(cookie).get(OLA + "/messages").then().statusCode(200).body("total", equalTo(3));
        Session.as(cookie).get(OLA + "/messages/unread").then().statusCode(200).body("counts.inbox", notNullValue());
        Session.as(cookie).get(OLA + "/messages/inbox/7003").then().statusCode(200).body("senderAccountId", equalTo("1001"));
        Session.as(cookie).get(OLA + "/messages/inbox/7003/attachments/55").then().statusCode(200)
                .body("url", notNullValue());
        Session.as(cookie).get(OLA + "/messages/spam/7003/attachments/55").then().statusCode(400);
        Session.as(cookie).get(OLA + "/messages/recipients").then().statusCode(200).body("accountId", hasItem("1001"));
        Session.as(cookie).contentType("application/json")
                .body(Map.of("recipientIds", List.of("1001"), "topic", "Pytanie", "text", "Czy jutro jest sprawdzian?"))
                .post(OLA + "/messages").then().statusCode(200).body("messageId", notNullValue());
        Session.as(cookie).contentType("application/json")
                .body(Map.of("recipientIds", List.of(), "topic", "x", "text", "y"))
                .post(OLA + "/messages").then().statusCode(400);
        Session.as(cookie).get(OLA + "/messages?mailbox=outbox").then().statusCode(200).body("total", greaterThan(0));
        Session.as(cookie).get(OLA + "/messages?mailbox=spam").then().statusCode(400)
                .body("message", equalTo("Unknown mailbox: spam"));
    }

    @Test
    void openingOrSendingAMessageRefreshesTheCachedMessages() {
        String janek = "/api/children/7654321u/messages";
        List<String> unread = Session.as(cookie).get(janek).then().statusCode(200)
                .extract().path("items.findAll { it.readAt == null }.id");
        assertThat(unread).as("the mock inbox has an unread message").isNotEmpty();
        int before = Session.as(cookie).get(janek + "/unread").then().statusCode(200).extract().path("counts.inbox");
        Session.as(cookie).get(janek + "/inbox/" + unread.getFirst()).then().statusCode(200);
        Session.as(cookie).get(janek + "/unread").then().statusCode(200).body("counts.inbox", equalTo(before - 1));

        int sent = Session.as(cookie).get(janek + "?mailbox=outbox").then().statusCode(200).extract().path("total");
        Session.as(cookie).contentType("application/json")
                .body(Map.of("recipientIds", List.of("1001"), "topic", "Pytanie", "text", "Czy jutro jest sprawdzian?"))
                .post(janek).then().statusCode(200);
        Session.as(cookie).get(janek + "?mailbox=outbox").then().statusCode(200).body("total", equalTo(sent + 1));
    }

    @Test
    void aSendThatEndsUnclearStillRefreshesTheOutboxTheUserIsToldToCheck() {
        String janek = "/api/children/7654321u/messages";
        int sent = Session.as(cookie).get(janek + "?mailbox=outbox").then().statusCode(200).extract().path("total");

        MockLibrusResource.mock().state().failSendsAfterStoring(true);
        try {
            Session.as(cookie).contentType("application/json")
                    .body(Map.of("recipientIds", List.of("1001"), "topic", "Wycieczka", "text", "Czy zgoda jest potrzebna?"))
                    .post(janek).then().statusCode(503);
        } finally {
            MockLibrusResource.mock().state().failSendsAfterStoring(false);
        }

        Session.as(cookie).get(janek + "?mailbox=outbox").then().statusCode(200).body("total", equalTo(sent + 1));
    }

    @Test
    void replyNamesTheMessageItAnswersAndABlankIdStartsAThread() {
        send("Re: zebranie (API)", "7003").then().statusCode(200);
        send("Nowy wątek (API)", " ").then().statusCode(200).body("messageId", notNullValue());
        send("Zła odpowiedź (API)", "abc").then().statusCode(400).body("error", equalTo("invalid_request"));
        send("Odpowiedź ze znakiem (API)", "+7003").then().statusCode(400).body("error", equalTo("invalid_request"));

        assertThat(MockLibrusResource.mock().state().sentMessages())
                .filteredOn(sent -> sent.topic().endsWith("(API)"))
                .extracting(sent -> sent.topic() + " -> " + sent.replyTo())
                .containsExactly("Re: zebranie (API) -> 7003", "Nowy wątek (API) -> null");
    }

    @Test
    void aNullRecipientIsABadRequest() {
        Session.as(cookie).contentType("application/json")
                .body("{\"recipientIds\":[null],\"topic\":\"Bez adresata\",\"text\":\"x\"}")
                .post(OLA + "/messages")
                .then().statusCode(400).body("error", equalTo("invalid_request"));
    }

    private Response send(String topic, String replyToId) {
        return Session.as(cookie).contentType("application/json")
                .body(Map.of("recipientIds", List.of("1001"), "topic", topic, "text", "Dziękuję", "replyToId", replyToId))
                .post(OLA + "/messages");
    }

    @Test
    void refreshFillsTheTimeline() {
        Session.as(cookie).post("/api/refresh").then().statusCode(200).body("error", hasItem((Object) null));

        Session.as(cookie).get(OLA + "/timeline?limit=500").then().statusCode(200)
                .body("type", hasItem("GRADE")).body("type", hasItem("MESSAGE"))
                .body("type", hasItem("DESCRIPTIVE_GRADE")).body("type", hasItem("JUSTIFICATION"))
                .body("type", hasItem("SCHOOL_TRIP"));
    }

    @Test
    void metadata() {
        Session.as(cookie).get("/api/entry-types").then().statusCode(200).body("id", hasItem("LESSON"))
                .body("labelPl", hasItem("Oceny"));
        Session.as(cookie).get("/api/schedule").then().statusCode(200).body("timezone", equalTo("Europe/Warsaw"));
    }
}
