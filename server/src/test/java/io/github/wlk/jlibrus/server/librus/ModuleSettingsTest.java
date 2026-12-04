package io.github.wlk.jlibrus.server.librus;

import io.github.wlk.jlibrus.server.domain.LibrusModule;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModuleSettingsTest {

    @Test
    void nothingSetLeavesEveryModuleOn() {
        assertThat(ModuleSettings.parse(Map.of("PATH", "/usr/bin")).modules()).containsExactly(LibrusModule.values());
    }

    @Test
    void falseSwitchesAModuleOffInAnySpellingOfTheKey() {
        var modules = ModuleSettings.parse(Map.of(
                "LIBRUS_MODULE_LUCKY_NUMBER", "false",
                "librus.module.messages", " FALSE ",
                "librus-module-school-trips", "False",
                "LIBRUS_MODULE_GRADES", "true",
                "LIBRUS_MODULE_HOMEWORK", " "));

        assertThat(modules.has(LibrusModule.LUCKY_NUMBER)).isFalse();
        assertThat(modules.has(LibrusModule.MESSAGES)).isFalse();
        assertThat(modules.has(LibrusModule.SCHOOL_TRIPS)).isFalse();
        assertThat(modules.has(LibrusModule.GRADES)).isTrue();
        assertThat(modules.has(LibrusModule.HOMEWORK)).isTrue();
    }

    @Test
    void anUnknownModuleIsAnErrorNamingTheKnownOnes() {
        assertThatThrownBy(() -> ModuleSettings.parse(Map.of("LIBRUS_MODULE_MESAGES", "false")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("LIBRUS_MODULE_MESAGES")
                .hasMessageContaining("MESSAGES");
    }

    @Test
    void aMisspeltPrefixIsAnErrorRatherThanIgnored() {
        assertThatThrownBy(() -> ModuleSettings.parse(Map.of("LIBRUS_MODULES_MESSAGES", "false")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("LIBRUS_MODULES_MESSAGES")
                .hasMessageContaining("LIBRUS_MODULE_<NAME>");
        assertThatThrownBy(() -> ModuleSettings.parse(Map.of("librus.modul.messages", "false")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aValueOtherThanTrueOrFalseIsAnError() {
        assertThatThrownBy(() -> ModuleSettings.parse(Map.of("LIBRUS_MODULE_MESSAGES", "off")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("LIBRUS_MODULE_MESSAGES")
                .hasMessageContaining("true or false");
    }
}
