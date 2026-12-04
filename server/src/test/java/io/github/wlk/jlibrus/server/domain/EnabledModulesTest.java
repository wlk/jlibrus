package io.github.wlk.jlibrus.server.domain;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EnabledModulesTest {

    @Test
    void everyModuleIsOnByDefault() {
        EnabledModules all = EnabledModules.all();

        assertThat(all.modules()).containsExactly(LibrusModule.values());
        assertThat(all.types()).containsExactly(EntryType.values());
        assertThat(all.has(LibrusModule.MESSAGES)).isTrue();
    }

    @Test
    void aModuleSwitchedOffHidesEveryEntryTypeItCarries() {
        EnabledModules modules = EnabledModules.allExcept(Set.of(LibrusModule.TIMETABLE, LibrusModule.LUCKY_NUMBER));

        assertThat(modules.has(LibrusModule.TIMETABLE)).isFalse();
        assertThat(modules.has(LibrusModule.GRADES)).isTrue();
        assertThat(modules.shows(EntryType.LESSON)).isFalse();
        assertThat(modules.shows(EntryType.TIMETABLE_CHANGE)).isFalse();
        assertThat(modules.shows(EntryType.GRADE)).isTrue();
        Set<EntryType> hidden = Set.of(EntryType.LESSON, EntryType.TIMETABLE_CHANGE, EntryType.LUCKY_NUMBER);
        assertThat(modules.types()).containsExactlyElementsOf(
                Arrays.stream(EntryType.values()).filter(t -> !hidden.contains(t)).toList());
    }

    @Test
    void everyModuleMayBeOff() {
        EnabledModules none = EnabledModules.allExcept(List.of(LibrusModule.values()));

        assertThat(none.modules()).isEmpty();
        assertThat(none.types()).isEmpty();
    }

    @Test
    void modulesAreKeptOnceInDeclarationOrder() {
        var modules = new EnabledModules(List.of(LibrusModule.MESSAGES, LibrusModule.GRADES, LibrusModule.MESSAGES));

        assertThat(modules.modules()).containsExactly(LibrusModule.GRADES, LibrusModule.MESSAGES);
    }

    @Test
    void anyOfIsOnWhenAtLeastOneOfTheModulesIs() {
        EnabledModules modules = EnabledModules.allExcept(Set.of(LibrusModule.NOTES, LibrusModule.ATTENDANCE));

        assertThat(modules.hasAny(List.of(LibrusModule.NOTES, LibrusModule.BEHAVIOUR))).isTrue();
        assertThat(modules.hasAny(List.of(LibrusModule.NOTES, LibrusModule.ATTENDANCE))).isFalse();
    }

    @Test
    void everyModuleCarriesAnEntryType() {
        assertThat(Arrays.stream(LibrusModule.values()).filter(m -> m.types().isEmpty())).isEmpty();
        assertThat(LibrusModule.TIMETABLE.types()).containsExactly(EntryType.TIMETABLE_CHANGE, EntryType.LESSON);
        assertThat(EntryType.MESSAGE.module()).isEqualTo(LibrusModule.MESSAGES);
    }

    @Test
    void savingKeepsTheStoredTypesNoFormShows() {
        EnabledModules modules = EnabledModules.allExcept(List.of(LibrusModule.GRADES, LibrusModule.TIMETABLE));

        assertThat(modules.keepingHidden(Set.of(EntryType.HOMEWORK),
                Set.of(EntryType.GRADE, EntryType.LESSON, EntryType.EVENT)))
                .containsExactly(EntryType.GRADE, EntryType.HOMEWORK, EntryType.LESSON);
        assertThat(EnabledModules.all().keepingHidden(Set.of(EntryType.NOTE), Set.of(EntryType.GRADE)))
                .containsExactly(EntryType.NOTE);
    }

    @Test
    void calendarModulesAreThoseWithDatedEntries() {
        assertThat(LibrusModule.calendarModules()).containsExactly(LibrusModule.TIMETABLE, LibrusModule.EVENTS,
                LibrusModule.HOMEWORK, LibrusModule.PARENT_MEETINGS, LibrusModule.FREE_DAYS,
                LibrusModule.TEACHER_ABSENCES, LibrusModule.SCHOOL_TRIPS);
    }

    @Test
    void requireFailsForASwitchedOffModuleOnly() {
        EnabledModules modules = EnabledModules.allExcept(EnumSet.of(LibrusModule.MESSAGES));

        modules.require(List.of(LibrusModule.GRADES, LibrusModule.MESSAGES));
        assertThatThrownBy(() -> modules.require(List.of(LibrusModule.MESSAGES)))
                .isInstanceOf(ModuleSwitchedOff.class)
                .hasMessageContaining("MESSAGES");
    }
}
