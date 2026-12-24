package io.github.wlk.jlibrus.client.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.http.HttpResult;
import io.github.wlk.jlibrus.client.parse.Json;

import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Reads JSON resources from the Synergia gateway ({@code /gateway/api/2.0/...}), renewing the session when
 * Librus says it expired: first with a token refresh, then with a full password login.
 */
public final class Gateway {

    private final SynergiaSession session;
    private final ObjectMapper json;
    private final RefusalLog refusals;

    public Gateway(SynergiaSession session, ObjectMapper json) {
        this.session = session;
        this.json = json;
        this.refusals = new RefusalLog(session.clock());
    }

    /** GET {@code resource} (e.g. {@code "Grades"} or {@code "Timetables?weekStart=2026-11-23"}). */
    public JsonNode get(String resource) {
        return session.exclusive(() -> call(resource, () -> fetch(resource)));
    }

    /**
     * Like {@link #get}, for modules a school may switch off: then (401/403/404) it reads as a missing node.
     * A refusal never fails the read; whether it may be a stray one is answered by {@link #refusedAfterAnswering}.
     */
    public JsonNode getOrMissing(String resource) {
        try {
            JsonNode answer = get(resource);
            refusals.answered(resource);
            return answer;
        } catch (LibrusException.ModuleUnavailable e) {
            refusals.refused(resource);
            return MissingNode.getInstance();
        }
    }

    /**
     * Whether the latest read of {@code resource} was refused although its module answered within the last 24 hours:
     * it may not be switched off at all (a proxy, a rate limiter or a Librus deploy can refuse one request), so
     * what was read as "nothing there" may be incomplete. The refusal is kept per
     * resource, so a timetable week that was refused stays reported while other weeks answer. A module that never
     * answered, or a resource refused for the whole window, counts as switched off (for one week of a module that
     * still answers: as having nothing).
     */
    public boolean refusedAfterAnswering(String resource) {
        return refusals.refusedAfterAnswering(resource);
    }

    /** POST with an empty JSON object to a read-only resource that requires POST, returning its JSON. */
    public JsonNode postForJson(String resource) {
        return session.exclusive(() -> call(resource, () ->
                session.http().postJson(session.endpoints().gateway(resource), "{}")));
    }

    /**
     * POST without body to an idempotent action such as {@code SchoolNotices/MarkAsRead/{id}}. A success without
     * JSON counts, because Librus may confirm an action with an empty body; only a page after the renewal does not.
     * Such a page, or a 401, after a token refresh gets one password login, like a read.
     * An answer that is still a 401 then is returned like any other refusal.
     *
     * @throws LibrusException.SessionExpired when the renewed session still gets a page (the login page)
     */
    public HttpResult post(String resource) {
        return session.exclusive(() -> postWithRenewal(resource));
    }

    private HttpResult postWithRenewal(String resource) {
        session.ensureLoggedIn();
        HttpResult result = postOnce(resource);
        if (isExpired(result)) {
            result = renewAndRetry(() -> postOnce(resource), Gateway::isRejected);
        }
        if (isPage(result)) {
            throw stillExpired(resource);
        }
        return result;
    }

    private HttpResult postOnce(String resource) {
        return session.http().postJson(session.endpoints().gateway(resource), null);
    }

    private JsonNode call(String resource, Supplier<HttpResult> request) {
        session.ensureLoggedIn();
        HttpResult result = request.get();
        if (isExpired(result)) {
            result = renewAndRetry(request, Gateway::isExpired);
        }
        if (isExpired(result)) {
            throw stillExpired(resource);
        }
        return classify(resource, result);
    }

    private static LibrusException.SessionExpired stillExpired(String resource) {
        return new LibrusException.SessionExpired("Librus keeps rejecting the session for " + resource);
    }

    /** Renews and retries; a refreshed token that is {@code stillExpired} gets one password login, never a second. */
    private HttpResult renewAndRetry(Supplier<HttpResult> request, Predicate<HttpResult> stillExpired) {
        boolean passwordLogin = session.renew();
        HttpResult result = request.get();
        if (stillExpired.test(result) && !passwordLogin) {
            session.relogin();
            result = request.get();
        }
        return result;
    }

    private HttpResult fetch(String resource) {
        return session.http().getJson(session.endpoints().gateway(resource));
    }

    /** A plain 401, or an HTML login page where JSON was expected, means the session is gone. */
    static boolean isExpired(HttpResult result) {
        return isUnauthorized(result) || (result.isSuccess() && !result.looksLikeJson());
    }

    /** Like {@link #isExpired}, but an answer that is neither JSON nor a page may be how Librus confirms an action. */
    private static boolean isRejected(HttpResult result) {
        return isUnauthorized(result) || isPage(result);
    }

    private static boolean isUnauthorized(HttpResult result) {
        return result.status() == 401 && !isInsufficientScopes(result);
    }

    private static boolean isPage(HttpResult result) {
        return result.isSuccess() && result.body().stripLeading().startsWith("<");
    }

    private static boolean isInsufficientScopes(HttpResult result) {
        return result.body().contains("Insufficient scopes");
    }

    private JsonNode classify(String resource, HttpResult result) {
        if (result.isSuccess()) {
            return Json.parse(json, result.body(),
                    e -> new LibrusException.ProtocolError("Malformed JSON from " + resource, e));
        }
        throw failure(resource, result.status());
    }

    /** Maps a non-2xx status (after renewal attempts) to the exception the caller can act on. */
    static LibrusException failure(String resource, int status) {
        return switch (status) {
            case 401, 403, 404 -> new LibrusException.ModuleUnavailable(resource + " is not available for this account");
            case 429, 502, 503, 504 -> new LibrusException.ServiceUnavailable("Librus is unavailable (HTTP " + status + ")");
            default -> new LibrusException.ProtocolError("Unexpected HTTP " + status + " for " + resource);
        };
    }
}
