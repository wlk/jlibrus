package io.github.wlk.jlibrus.server.domain.student;

import io.github.wlk.jlibrus.client.model.DescriptiveGrade;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static io.github.wlk.jlibrus.server.domain.TestStudent.TODAY;
import static org.assertj.core.api.Assertions.assertThat;

class StudentRecordsTest {

    private static DescriptiveGrade descriptive(LocalDate date, LocalDateTime added) {
        return new DescriptiveGrade("1", 100L, "B", null, null, date, added, 1, List.of(), List.of(),
                DescriptiveGrade.DescriptiveSystem.PARTIAL);
    }

    @Test
    void descriptiveGradeBelongsToItsDateElseTheDayItWasAdded() {
        assertThat(StudentRecords.dayOf(descriptive(TODAY, TODAY.plusDays(3).atTime(9, 0)))).isEqualTo(TODAY);
        assertThat(StudentRecords.dayOf(descriptive(null, TODAY.atTime(23, 59)))).isEqualTo(TODAY);
        assertThat(StudentRecords.dayOf(descriptive(null, null))).isNull();
    }
}
