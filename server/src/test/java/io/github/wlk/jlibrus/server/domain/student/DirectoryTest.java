package io.github.wlk.jlibrus.server.domain.student;

import io.github.wlk.jlibrus.client.model.AttendanceKind;
import io.github.wlk.jlibrus.server.domain.TestStudent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DirectoryTest {

    private final Directory directory = TestStudent.directory();

    @Test
    void attendanceOfAnUnknownTypeCountsAsPresent() {
        assertThat(directory.attendanceKind(1L)).isEqualTo(AttendanceKind.ABSENT);
        assertThat(directory.attendanceKind(2L)).isEqualTo(AttendanceKind.LATE);
        assertThat(directory.attendanceKind(777L)).isEqualTo(AttendanceKind.PRESENT);
        assertThat(directory.attendanceKind(null)).isEqualTo(AttendanceKind.PRESENT);
    }

    @Test
    void lessonSubjectIsTheSubjectOfItsTeachingAssignment() {
        assertThat(directory.lessonSubject(500L)).isEqualTo("Matematyka");
        assertThat(directory.lessonSubject(999L)).isEmpty();
        assertThat(directory.lessonSubject(null)).isEmpty();
    }

    @Test
    void gradeCommentTextJoinsTheKnownComments() {
        assertThat(directory.gradeCommentText(List.of(9L))).isEqualTo("Brawo");
        assertThat(directory.gradeCommentText(List.of(9L, 999L, 9L))).isEqualTo("Brawo; Brawo");
        assertThat(directory.gradeCommentText(List.of(999L))).isEmpty();
        assertThat(directory.gradeCommentText(List.of())).isEmpty();
    }
}
