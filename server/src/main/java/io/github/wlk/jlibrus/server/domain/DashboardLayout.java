package io.github.wlk.jlibrus.server.domain;

import java.util.Optional;

/**
 * How the dashboard (the home screen) shows the children; chosen once in settings, the same on every device.
 * Every child together until chosen.
 */
public enum DashboardLayout {
    /** Every child on one screen: each child's day side by side, what is coming up and what changed merged. */
    COMBINED,
    /** One child at a time, the one picked in the child switcher. */
    PER_CHILD;

    /** Shown until a layout is chosen. */
    public static final DashboardLayout DEFAULT = COMBINED;

    /** The code the web app uses ({@code combined}, {@code per_child}). */
    public String code() {
        return Codes.of(this);
    }

    /** Parses a code in any case; anything but a known layout is refused. */
    public static DashboardLayout parse(String raw) {
        return Codes.parse(DashboardLayout.class, "Dashboard layout", raw);
    }

    /** The layout of a code in any case, or nothing for an unknown one. */
    public static Optional<DashboardLayout> decode(String raw) {
        return Codes.decode(DashboardLayout.class, raw);
    }
}
