package io.github.wlk.jlibrus.client.session;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which modules answered and which resources were refused, to tell a stray refusal (a proxy, a rate
 * limiter or a Librus deploy refusing one request) from a module the school switched off.
 */
final class RefusalLog {

    /** How long a refusal may be a stray one instead of "switched off": after the module's last answer, and in all. */
    static final Duration STRAY_REFUSAL_WINDOW = Duration.ofHours(24);

    private final Clock clock;
    /** When each module (a resource path without its query) last answered. */
    private final Map<String, Instant> lastAnswered = new ConcurrentHashMap<>();
    /** Since when each resource (with its query) has been refused on every read. */
    private final Map<String, Instant> refusedSince = new ConcurrentHashMap<>();

    RefusalLog(Clock clock) {
        this.clock = clock;
    }

    /** {@code resource} answered: its module is on, and the resource is no longer refused. */
    void answered(String resource) {
        lastAnswered.put(moduleOf(resource), clock.instant());
        refusedSince.remove(resource);
    }

    /** {@code resource} was refused; a refusal that goes on keeps the time of the first one. */
    void refused(String resource) {
        refusedSince.putIfAbsent(resource, clock.instant());
    }

    /**
     * Whether {@code resource} is refused although its module answered within {@link #STRAY_REFUSAL_WINDOW}. A
     * module that never answered, or a resource refused for the whole window, counts as switched off.
     */
    boolean refusedAfterAnswering(String resource) {
        return isRecent(refusedSince.get(resource)) && isRecent(lastAnswered.get(moduleOf(resource)));
    }

    private boolean isRecent(Instant instant) {
        return instant != null && clock.instant().isBefore(instant.plus(STRAY_REFUSAL_WINDOW));
    }

    /** The module a resource belongs to: its path without the query, so every week of a timetable is one module. */
    private static String moduleOf(String resource) {
        return resource.split("\\?", 2)[0];
    }
}
