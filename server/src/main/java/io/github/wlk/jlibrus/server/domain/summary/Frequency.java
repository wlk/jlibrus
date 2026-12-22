package io.github.wlk.jlibrus.server.domain.summary;

import io.github.wlk.jlibrus.server.domain.Codes;

/** How often an e-mail summary is sent. */
public enum Frequency {
    DAILY,
    WEEKLY,
    MONTHLY;

    public static Frequency parse(String raw) {
        return Codes.parse(Frequency.class, "Frequency", raw);
    }
}
