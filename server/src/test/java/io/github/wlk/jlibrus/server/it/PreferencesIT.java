package io.github.wlk.jlibrus.server.it;

import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.Matchers.equalTo;

@QuarkusTest
@QuarkusTestResource(MockLibrusResource.class)
class PreferencesIT {

    private static final String LANGUAGE_KEY = "ui.language";
    private static final String DASHBOARD_KEY = "ui.dashboard";

    @Inject
    SettingRepository settings;

    private String cookie;

    @BeforeEach
    void setUp() {
        settings.remove(LANGUAGE_KEY);
        settings.remove(DASHBOARD_KEY);
        cookie = Session.login();
    }

    @AfterEach
    void tearDown() {
        settings.remove(LANGUAGE_KEY);
        settings.remove(DASHBOARD_KEY);
    }

    @Test
    void preferencesRequireLogin() {
        RestAssured.get("/api/preferences").then().statusCode(401);
        RestAssured.given().contentType("application/json").body(Map.of("language", "en"))
                .put("/api/preferences").then().statusCode(401);
    }

    @Test
    void languageIsPolishUntilChosen() {
        Session.as(cookie).get("/api/preferences").then().statusCode(200).body("language", equalTo("pl"));
    }

    @Test
    void aChosenLanguageIsWhatEveryDeviceGets() {
        Session.as(cookie).contentType("application/json").body(Map.of("language", "EN"))
                .put("/api/preferences").then().statusCode(200).body("language", equalTo("en"));

        String otherDevice = Session.login();
        Session.as(otherDevice).get("/api/preferences").then().statusCode(200).body("language", equalTo("en"));

        Session.as(otherDevice).contentType("application/json").body(Map.of("language", "pl"))
                .put("/api/preferences").then().statusCode(200).body("language", equalTo("pl"));
        Session.as(cookie).get("/api/preferences").then().statusCode(200).body("language", equalTo("pl"));
    }

    @Test
    void anUnknownLanguageIsRefusedAndNothingChanges() {
        Session.as(cookie).contentType("application/json").body(Map.of("language", "de"))
                .put("/api/preferences").then().statusCode(400).body("error", equalTo("invalid_request"));
        Session.as(cookie).contentType("application/json").body("{}")
                .put("/api/preferences").then().statusCode(400).body("error", equalTo("invalid_request"));
        Session.as(cookie).contentType("application/json").body("null")
                .put("/api/preferences").then().statusCode(400).body("error", equalTo("invalid_request"));

        Session.as(cookie).get("/api/preferences").then().statusCode(200).body("language", equalTo("pl"));
    }

    @Test
    void anUnreadableStoredLanguageReadsAsTheDefault() {
        settings.put(LANGUAGE_KEY, "klingon");

        Session.as(cookie).get("/api/preferences").then().statusCode(200).body("language", equalTo("pl"));
    }

    @Test
    void dashboardShowsEveryChildTogetherUntilChosen() {
        Session.as(cookie).get("/api/preferences").then().statusCode(200).body("dashboard", equalTo("combined"));
    }

    @Test
    void aChosenDashboardLayoutIsWhatEveryDeviceGetsAndLeavesTheLanguageAlone() {
        Session.as(cookie).contentType("application/json").body(Map.of("language", "en"))
                .put("/api/preferences").then().statusCode(200);

        Session.as(cookie).contentType("application/json").body(Map.of("dashboard", "PER_CHILD"))
                .put("/api/preferences").then().statusCode(200)
                .body("dashboard", equalTo("per_child")).body("language", equalTo("en"));

        String otherDevice = Session.login();
        Session.as(otherDevice).get("/api/preferences").then().statusCode(200)
                .body("dashboard", equalTo("per_child")).body("language", equalTo("en"));
    }

    @Test
    void choosingALanguageLeavesTheDashboardLayoutAlone() {
        Session.as(cookie).contentType("application/json").body(Map.of("dashboard", "per_child"))
                .put("/api/preferences").then().statusCode(200);

        Session.as(cookie).contentType("application/json").body(Map.of("language", "en"))
                .put("/api/preferences").then().statusCode(200)
                .body("language", equalTo("en")).body("dashboard", equalTo("per_child"));
    }

    @Test
    void anUnknownLayoutIsRefusedAndNothingChangesNotEvenAValidLanguageSentWithIt() {
        Session.as(cookie).contentType("application/json").body(Map.of("language", "en", "dashboard", "split"))
                .put("/api/preferences").then().statusCode(400).body("error", equalTo("invalid_request"));

        Session.as(cookie).get("/api/preferences").then().statusCode(200)
                .body("language", equalTo("pl")).body("dashboard", equalTo("combined"));
    }

    @Test
    void anUnreadableStoredLayoutReadsAsTheDefault() {
        settings.put(DASHBOARD_KEY, "sideways");

        Session.as(cookie).get("/api/preferences").then().statusCode(200).body("dashboard", equalTo("combined"));
    }
}
