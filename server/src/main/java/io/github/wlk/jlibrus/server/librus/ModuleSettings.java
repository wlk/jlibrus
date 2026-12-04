package io.github.wlk.jlibrus.server.librus;

import io.github.wlk.jlibrus.server.domain.EnabledModules;
import io.github.wlk.jlibrus.server.domain.LibrusModule;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import org.eclipse.microprofile.config.Config;
import org.jboss.logging.Logger;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which Librus modules are on, from {@code LIBRUS_MODULE_<NAME>=true|false} (for example
 * {@code LIBRUS_MODULE_LUCKY_NUMBER=false}). Every module is on unless switched off; a misspelt module or a value
 * other than true/false stops the start, so a typo never leaves a module on unnoticed.
 */
@ApplicationScoped
public class ModuleSettings {

    static final String PREFIX = "LIBRUS_MODULE_";
    /** Keys this close to {@link #PREFIX} are read too, so a misspelt prefix stops the start instead of being ignored. */
    private static final String NEAR_PREFIX = "LIBRUS_MODUL";
    private static final Logger LOG = Logger.getLogger(ModuleSettings.class);

    private record Switch(LibrusModule module, boolean on) {
    }

    @Produces
    @Singleton
    @Startup
    EnabledModules enabledModules(Config config) {
        EnabledModules modules = parse(ConfigKeys.withPrefix(config, NEAR_PREFIX));
        List<LibrusModule> off = Arrays.stream(LibrusModule.values()).filter(m -> !modules.has(m)).toList();
        if (!off.isEmpty()) {
            LOG.infof("Librus modules switched off: %s", off);
        }
        return modules;
    }

    /** Reads the switches from any key/value source; keys are normalised like account settings. */
    public static EnabledModules parse(Map<String, String> source) {
        List<LibrusModule> off = source.entrySet().stream()
                .filter(e -> ConfigKeys.normalise(e.getKey()).startsWith(NEAR_PREFIX))
                .filter(e -> e.getValue() != null && !e.getValue().isBlank())
                .map(e -> toSwitch(ConfigKeys.normalise(e.getKey()), e.getValue().trim()))
                .filter(s -> !s.on())
                .map(Switch::module)
                .toList();
        return EnabledModules.allExcept(off);
    }

    private static Switch toSwitch(String key, String value) {
        return new Switch(module(key), isOn(key, value));
    }

    private static LibrusModule module(String key) {
        if (!key.startsWith(PREFIX)) {
            throw new IllegalArgumentException("Unknown setting " + key + "; Librus modules are switched with "
                    + PREFIX + "<NAME>");
        }
        String name = key.substring(PREFIX.length());
        return Arrays.stream(LibrusModule.values()).filter(m -> m.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown Librus module in " + key + "; known modules: "
                        + Arrays.toString(LibrusModule.values())));
    }

    private static boolean isOn(String key, String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException(key + " must be true or false, not '" + value + "'");
        };
    }
}
