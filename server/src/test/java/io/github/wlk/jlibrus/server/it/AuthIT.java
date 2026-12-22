package io.github.wlk.jlibrus.server.it;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

@QuarkusTest
@QuarkusTestResource(MockLibrusResource.class)
class AuthIT {

    @Test
    void apiRequiresLogin() {
        RestAssured.get("/api/children").then().statusCode(401);
        RestAssured.get("/api/dashboard").then().statusCode(401);
        RestAssured.get("/api/auth/me").then().statusCode(401);
    }

    @Test
    void wrongPasswordIsRejected() {
        RestAssured.given().contentType("application/x-www-form-urlencoded")
                .formParam("j_username", "parent").formParam("j_password", "nope")
                .post("/j_security_check").then().statusCode(401).header("Set-Cookie", not(containsString(Session.COOKIE)));
    }

    @Test
    void loginSessionAndLogout() {
        String cookie = Session.login();

        Session.as(cookie).get("/api/auth/me").then().statusCode(200).body("username", equalTo("parent"));
        String otherDevice = Session.login();
        Session.as(cookie).post("/api/auth/logout").then().statusCode(204)
                .header("Set-Cookie", containsString(Session.COOKIE + "=;"));

        Session.as(cookie).get("/api/auth/me").then().statusCode(401);
        Session.as(otherDevice).get("/api/auth/me").then().statusCode(401);
        String fresh = Session.login();
        Session.as(fresh).get("/api/auth/me").then().statusCode(200).body("username", equalTo("parent"));
    }

    @Test
    void publicResourcesNeedNoLogin() {
        RestAssured.get("/q/health/ready").then().statusCode(200);
        RestAssured.get("/").then().statusCode(200).body(containsString("<html"));
        RestAssured.get("/manifest.webmanifest").then().statusCode(200).contentType(containsString("manifest+json"));
        RestAssured.get("/ical/not-a-token.ics").then().statusCode(404);
        RestAssured.get("/ical/" + "a".repeat(43) + ".ics").then().statusCode(404);
    }

    /**
     * The service worker refreshes its copy of the app shell with plain fetches. A shell file the browser may keep
     * without asking (the static default is a day) would hide a deploy from them for that long.
     */
    @ParameterizedTest
    @ValueSource(strings = {"/", "/index.html", "/sw.js", "/js/app.js", "/js/views/dashboard.js", "/css/app.css",
            "/manifest.webmanifest"})
    void theBrowserAsksForEveryShellFileAgainSoADeployShowsOnTheNextStart(String path) {
        assertThat(RestAssured.get(path).then().statusCode(200).extract().headers().getValues("Cache-Control"))
                .containsExactly("no-cache");
    }

    @Test
    void anUnchangedShellFileIsNotSentAgain() {
        String lastModified = RestAssured.get("/js/app.js").header("Last-Modified");

        RestAssured.given().header("If-Modified-Since", lastModified).get("/js/app.js").then().statusCode(304);
    }

    @Test
    void securityHeadersAreSet() {
        RestAssured.get("/").then()
                .header("X-Content-Type-Options", "nosniff")
                .header("X-Frame-Options", "DENY")
                .header("Content-Security-Policy", containsString("default-src 'self'"));
    }
}
