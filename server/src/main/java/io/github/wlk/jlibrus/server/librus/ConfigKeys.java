package io.github.wlk.jlibrus.server.librus;

import org.eclipse.microprofile.config.Config;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Settings read straight from the environment, whose keys may be spelled as env vars or as properties. */
final class ConfigKeys {

    private ConfigKeys() {
    }

    /** Upper case, dots and dashes become underscores: {@code librus.account.1.login} is {@code LIBRUS_ACCOUNT_1_LOGIN}. */
    static String normalise(String key) {
        return key.toUpperCase(Locale.ROOT).replace('.', '_').replace('-', '_');
    }

    /** Every setting whose normalised key starts with {@code prefix}, keyed as configured. */
    static Map<String, String> withPrefix(Config config, String prefix) {
        Map<String, String> values = new HashMap<>();
        for (String name : config.getPropertyNames()) {
            if (normalise(name).startsWith(prefix)) {
                config.getOptionalValue(name, String.class).ifPresent(v -> values.put(name, v));
            }
        }
        return values;
    }
}
