package io.github.wlk.jlibrus.mock;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Random ids the mock hands out, each naming the login it was issued for (session ids, one-time codes). */
final class IdRegistry {

    private final Map<String, String> logins = new ConcurrentHashMap<>();

    /** A new random id for {@code login}. */
    String issue(String login) {
        String id = randomId();
        logins.put(id, login);
        return id;
    }

    Optional<String> find(String id) {
        return Optional.ofNullable(logins.get(id));
    }

    /** One-time use: the login of {@code id}, which is forgotten. */
    Optional<String> take(String id) {
        return Optional.ofNullable(logins.remove(id));
    }

    void clear() {
        logins.clear();
    }

    static String randomId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
