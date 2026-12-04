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

    @Inject
    SettingRepository settings;

    private String cookie;

    @BeforeEach
    void setUp() {
        settings.remove(LANGUAGE_KEY);
        cookie = Session.login();
    }

    @AfterEach
    void tearDown() {
        settings.remove(LANGUAGE_KEY);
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
}
