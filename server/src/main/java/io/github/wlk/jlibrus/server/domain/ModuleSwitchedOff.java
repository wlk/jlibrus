package io.github.wlk.jlibrus.server.domain;

import java.util.List;

/** Something was asked of Librus modules that are all switched off in this installation. */
public final class ModuleSwitchedOff extends RuntimeException {

    public ModuleSwitchedOff(List<LibrusModule> modules) {
        super("Librus module switched off: " + modules);
    }
}
