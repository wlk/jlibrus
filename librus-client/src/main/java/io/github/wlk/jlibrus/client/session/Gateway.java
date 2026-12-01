package io.github.wlk.jlibrus.client.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.http.HttpResult;
import io.github.wlk.jlibrus.client.parse.Json;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Reads JSON resources from the Synergia gateway ({@code /gateway/api/2.0/...}), renewing the session when
 * Librus says it expired: first with a token refresh, then with a full password login.
 */
public final class Gateway {

    private static final Map<String, String> ACCEPT_JSON = Map.of("Accept", "application/json");

    /** How long a refusal may be a stray one instead of "switched off": after the module's last answer, and in all. */
    static final Duration STRAY_REFUSAL_WINDOW = Duration.ofHours(24);

    private final SynergiaSession session;
    private final ObjectMapper json;
    /** When each module (a resource path without its query) last answered. */
    private final Map<String, Instant> lastAnswered = new ConcurrentHashMap<>();
    /** Since when each resource (with its query) has been refused on every read. */
    private final Map<String, Instant> refusedSince = new ConcurrentHashMap<>();

    public Gateway(SynergiaSession session, ObjectMapper json) {
        this.session = session;
        this.json = json;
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
            lastAnswered.put(moduleOf(resource), session.clock().instant());
            refusedSince.remove(resource);
            return answer;
        } catch (LibrusException.ModuleUnavailable e) {
            refusedSince.putIfAbsent(resource, session.clock().instant());
            return MissingNode.getInstance();
        }
    }

    /**
     * Whether the latest read of {@code resource} was refused although its module answered within
     * {@link #STRAY_REFUSAL_WINDOW}: it may not be switched off at all (a proxy, a rate limiter or a Librus deploy
     * can refuse one request), so what was read as "nothing there" may be incomplete. The refusal is kept per
     * resource, so a timetable week that was refused stays reported while other weeks answer. A module that never
     * answered, or a resource refused for the whole window, counts as switched off (for one week of a module that
     * still answers: as having nothing).
     */
    public boolean refusedAfterAnswering(String resource) {
        return isRecent(refusedSince.get(resource)) && isRecent(lastAnswered.get(moduleOf(resource)));
    }

    private boolean isRecent(Instant instant) {
        return instant != null && session.clock().instant().isBefore(instant.plus(STRAY_REFUSAL_WINDOW));
    }

    /** The module a resource belongs to: its path without the query, so every week of a timetable is one module. */
    private static String moduleOf(String resource) {
        int query = resource.indexOf('?');
        return query < 0 ? resource : resource.substring(0, query);
    }

    /** POST with an empty JSON object to a read-only resource that requires POST, returning its JSON. */
    public JsonNode postForJson(String resource) {
        return session.exclusive(() -> call(resource, () ->
                session.http().sendJson("POST", session.endpoints().gateway(resource), "{}")));
    }

    /** POST without body to an idempotent action such as {@code SchoolNotices/MarkAsRead/{id}}. */
    public HttpResult post(String resource) {
        return session.exclusive(() -> postWithRenewal(resource));
    }

    private HttpResult postWithRenewal(String resource) {
        int generation = session.ensureLoggedIn();
        HttpResult result = postOnce(resource);
        if (isExpired(result)) {
            session.renew(generation);
            result = postOnce(resource);
        }
        return result;
    }

    private HttpResult postOnce(String resource) {
        return session.http().sendJson("POST", session.endpoints().gateway(resource), null);
    }

    private JsonNode call(String resource, Supplier<HttpResult> request) {
        int generation = session.ensureLoggedIn();
        HttpResult result = request.get();
        if (isExpired(result)) {
            result = renewAndRetry(generation, request);
        }
        if (isExpired(result)) {
            throw new LibrusException.SessionExpired("Librus keeps rejecting the session for " + resource);
        }
        return classify(resource, result);
    }

    /** Renews and retries; a refreshed token that is still rejected gets one password login, never a second. */
    private HttpResult renewAndRetry(int generation, Supplier<HttpResult> request) {
        SynergiaSession.Renewal renewal = session.renew(generation);
        HttpResult result = request.get();
        if (isExpired(result) && !renewal.passwordLogin()) {
            session.relogin(renewal.generation());
            result = request.get();
        }
        return result;
    }

    private HttpResult fetch(String resource) {
        return session.http().get(session.endpoints().gateway(resource), ACCEPT_JSON);
    }

    /** A plain 401, or an HTML login page where JSON was expected, means the session is gone. */
    static boolean isExpired(HttpResult result) {
        if (result.status() == 401) {
            return !isInsufficientScopes(result);
        }
        return result.isSuccess() && !result.looksLikeJson();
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
