package io.github.wlk.jlibrus.server.domain;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The Librus modules this installation uses. A module that is off is never read from Librus, and nothing of it -
 * screens, entry types, timeline entries, calendar items, summaries - is shown.
 *
 * @param modules the modules that are on, in {@link LibrusModule} order
 */
public record EnabledModules(List<LibrusModule> modules) {

    public EnabledModules {
        Set<LibrusModule> ordered = EnumSet.noneOf(LibrusModule.class);
        ordered.addAll(modules);
        modules = List.copyOf(ordered);
    }

    public static EnabledModules all() {
        return new EnabledModules(List.of(LibrusModule.values()));
    }

    public static EnabledModules allExcept(Collection<LibrusModule> off) {
        return new EnabledModules(Arrays.stream(LibrusModule.values()).filter(m -> !off.contains(m)).toList());
    }

    public boolean has(LibrusModule module) {
        return modules.contains(module);
    }

    public boolean hasAny(Collection<LibrusModule> candidates) {
        return candidates.stream().anyMatch(this::has);
    }

    /** Whether entries of this type may be shown: its module is on. */
    public boolean shows(EntryType type) {
        return has(type.module());
    }

    /** Entry types of the modules that are on, in {@link EntryType} order. */
    public Set<EntryType> types() {
        Set<EntryType> types = EnumSet.noneOf(EntryType.class);
        Arrays.stream(EntryType.values()).filter(this::shows).forEach(types::add);
        return types;
    }

    /** Fails with {@link ModuleSwitchedOff} unless at least one of {@code candidates} is on. */
    public void require(Collection<LibrusModule> candidates) {
        if (!hasAny(candidates)) {
            throw new ModuleSwitchedOff(List.copyOf(candidates));
        }
    }
}
