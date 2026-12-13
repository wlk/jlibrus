package io.github.wlk.jlibrus.server.api;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SettingsResourceTest {

    @Test
    void childIdsAreLettersDigitsDotsDashesAndUnderscoresUpTo64Long() {
        String longest = "a".repeat(64);

        assertThat(SettingsResource.ids(null)).isEmpty();
        assertThat(SettingsResource.ids(Set.of("1234567u", "a.b_c-D9", longest)))
                .containsExactlyInAnyOrder("1234567u", "a.b_c-D9", longest);
    }

    @Test
    void anyOtherChildIdIsRefused() {
        for (String invalid : new String[]{"", "../etc", "a b", "ż", "a".repeat(65)}) {
            assertThatThrownBy(() -> SettingsResource.ids(Set.of("1234567u", invalid))).as(invalid)
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid child id");
        }
        assertThatThrownBy(() -> SettingsResource.ids(new HashSet<>(Arrays.asList("1234567u", null))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
