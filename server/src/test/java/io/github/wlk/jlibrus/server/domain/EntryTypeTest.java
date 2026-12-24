package io.github.wlk.jlibrus.server.domain;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EntryTypeTest {

    @Test
    void blankCsvMeansNoType() {
        assertThat(EntryType.parseSet(" ")).isEmpty();
        assertThat(EntryType.parseSet(null)).isEmpty();
    }

    @Test
    void parsesCsvIgnoringCaseAndBlanks() {
        assertThat(EntryType.parseSet("grade, ,homework,,")).containsExactlyInAnyOrder(EntryType.GRADE, EntryType.HOMEWORK);
    }

    @Test
    void rejectsUnknownTypes() {
        assertThatThrownBy(() -> EntryType.parseSet("GRADE,NOPE")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown entry type: NOPE");
    }

    @Test
    void labelsAreEnglishOnlyForEnglishOtherwisePolish() {
        assertThat(EntryType.GRADE.label(Locale.forLanguageTag("pl"))).isEqualTo("Oceny");
        assertThat(EntryType.GRADE.label(Locale.ENGLISH)).isEqualTo("Grades");
        assertThat(EntryType.GRADE.label(Locale.GERMAN)).isEqualTo("Oceny");
    }

    @Test
    void calendarTypesAreThoseWithDates() {
        assertThat(EntryType.calendarTypes())
                .contains(EntryType.EVENT, EntryType.HOMEWORK, EntryType.FREE_DAY)
                .doesNotContain(EntryType.GRADE, EntryType.MESSAGE);
    }
}
