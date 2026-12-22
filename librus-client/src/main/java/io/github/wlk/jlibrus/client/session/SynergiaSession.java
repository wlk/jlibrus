package io.github.wlk.jlibrus.client.session;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.wlk.jlibrus.client.Credentials;
import io.github.wlk.jlibrus.client.LibrusEndpoints;
import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.http.HttpTransport;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Keeps one account's Synergia session alive. Requests run one at a time per account ({@link #exclusive}), and a
 * rejected request renews the session inside that work, so no other request sees the expired one. Renewal tries
 * {@code /refreshToken} first and falls back to a full password login. Failed logins back off exponentially so a
 * wrong password never hammers Librus.
 */
public final class SynergiaSession {

    private final Credentials credentials;
    private final LibrusEndpoints endpoints;
    private final HttpTransport http;
    private final SynergiaLogin login;
    private final Clock clock;
    private final ReentrantLock lock = new ReentrantLock();
    /** One request (including its renewal and retry) at a time per account: Librus dislikes parallel calls. */
    private final ReentrantLock requests = new ReentrantLock(true);

    private boolean loggedIn;
    private LoginBackoff backoff = LoginBackoff.NONE;

    public SynergiaSession(Credentials credentials, LibrusEndpoints endpoints, HttpTransport http,
                           ObjectMapper json, Clock clock) {
        this.credentials = credentials;
        this.endpoints = endpoints;
        this.http = http;
        this.login = new SynergiaLogin(endpoints, http, json);
        this.clock = clock;
    }

    public String login() {
        return credentials.login();
    }

    public LibrusEndpoints endpoints() {
        return endpoints;
    }

    public HttpTransport http() {
        return http;
    }

    Clock clock() {
        return clock;
    }

    /** Runs {@code work} while no other request of this account is in flight (fair, reentrant). */
    public <T> T exclusive(java.util.function.Supplier<T> work) {
        requests.lock();
        try {
            return work.get();
        } finally {
            requests.unlock();
        }
    }

    /** Logs in when no session exists yet. */
    public void ensureLoggedIn() {
        lock.lock();
        try {
            if (!loggedIn) {
                passwordLogin();
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Called after a request was rejected, inside the {@link #exclusive} work that made it. Refreshes the token, or
     * logs in again when refreshing fails.
     *
     * @return whether this renewal was a full password login (so another one cannot help)
     */
    public boolean renew() {
        lock.lock();
        try {
            if (refreshToken()) {
                return false;
            }
            passwordLogin();
            return true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Full password login regardless of refresh state (used when a refreshed token is still rejected), inside the
     * {@link #exclusive} work whose request was rejected.
     */
    public void relogin() {
        lock.lock();
        try {
            passwordLogin();
        } finally {
            lock.unlock();
        }
    }

    /** Whether {@code /refreshToken} handed out a new, non-empty API token. */
    private boolean refreshToken() {
        if (!loggedIn) {
            return false;
        }
        String before = login.apiToken().orElse("");
        return login.refreshApiToken().filter(after -> !after.isEmpty() && !after.equals(before)).isPresent();
    }

    private void passwordLogin() {
        Instant now = clock.instant();
        if (backoff.blocks(now)) {
            throw backoff.failure();
        }
        loggedIn = false;
        try {
            login.login(credentials);
        } catch (LibrusException e) {
            backoff = backoff.after(e, now);
            throw e;
        }
        loggedIn = true;
        backoff = LoginBackoff.NONE;
    }
}
