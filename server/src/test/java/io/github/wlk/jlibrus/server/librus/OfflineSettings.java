package io.github.wlk.jlibrus.server.librus;

import java.time.Duration;
import java.util.Optional;

/** Points every Librus host at a closed local port; nothing here talks to Librus. */
public final class OfflineSettings implements LibrusSettings {

    @Override
    public Optional<String> endpointOverride() {
        return Optional.of("http://127.0.0.1:9");
    }

    @Override
    public Optional<String> userAgent() {
        return Optional.of("jlibrus-test");
    }

    @Override
    public Duration requestTimeout() {
        return Duration.ofSeconds(1);
    }

    @Override
    public String timezone() {
        return "Europe/Warsaw";
    }

    @Override
    public double gradePlus() {
        return 0.5;
    }

    @Override
    public double gradeMinus() {
        return 0.25;
    }
}
