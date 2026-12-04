package io.github.wlk.jlibrus.server.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LanguageTest {

    @Test
    void parsesTheCodesTheWebAppSendsIgnoringCaseAndBlanks() {
        assertThat(Language.parse("en")).isEqualTo(Language.EN);
        assertThat(Language.parse(" PL ")).isEqualTo(Language.PL);
    }

    @Test
    void refusesAnyOtherLanguage() {
        assertThatThrownBy(() -> Language.parse("de")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("de");
        assertThatThrownBy(() -> Language.parse("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Language.parse(null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Language is required");
    }

    @Test
    void decodesAStoredValueOrNothing() {
        assertThat(Language.decode("en")).contains(Language.EN);
        assertThat(Language.decode("xx")).isEmpty();
    }

    @Test
    void codeIsWhatTheWebAppUses() {
        assertThat(Language.EN.code()).isEqualTo("en");
        assertThat(Language.PL.code()).isEqualTo("pl");
    }
}
