package io.github.wlk.jlibrus.server.domain.student;

import io.github.wlk.jlibrus.client.model.Announcement;
import io.github.wlk.jlibrus.client.model.Attendance;
import io.github.wlk.jlibrus.client.model.BehaviourPoint;
import io.github.wlk.jlibrus.client.model.CalendarEvent;
import io.github.wlk.jlibrus.client.model.DescriptiveGrade;
import io.github.wlk.jlibrus.client.model.Grade;
import io.github.wlk.jlibrus.client.model.GradeKind;
import io.github.wlk.jlibrus.client.model.Homework;
import io.github.wlk.jlibrus.client.model.Note;
import io.github.wlk.jlibrus.client.model.NotePolarity;
import io.github.wlk.jlibrus.client.model.ParentMeeting;
import io.github.wlk.jlibrus.client.model.TeacherAbsence;
import io.github.wlk.jlibrus.server.domain.TestStudent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.stream.Stream;

import static io.github.wlk.jlibrus.server.domain.TestStudent.TODAY;
import static org.assertj.core.api.Assertions.assertThat;

class DirectoryGapsTest {

    private final Directory directory = TestStudent.directory();

    private static StudentRecords with(List<Grade> grades, List<Attendance> attendances, List<CalendarEvent> events,
                                       List<Note> notes) {
        return new StudentRecords(grades, List.of(), attendances, events, List.of(), List.of(), List.of(), List.of(),
                List.of(), notes, Optional.empty(), List.of(), List.of(), List.of());
    }

    private static Grade grade(long subject, Long category, Long teacher) {
        return new Grade(1, "5", category, subject, teacher, 1, null, GradeKind.REGULAR, List.of(), null);
    }

    @Test
    void completeDirectoryHasNoGaps() {
        StudentRecords sample = TestStudent.records();
        StudentRecords known = with(sample.grades(), sample.attendances().subList(0, 2), sample.events(), sample.notes());
        assertThat(DirectoryGaps.stale(directory, known)).isFalse();
        assertThat(DirectoryGaps.stale(directory, sample)).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(), List.of(), List.of(), List.of()))).isFalse();
    }

    @Test
    void unknownGradeReferencesAreGaps() {
        assertThat(DirectoryGaps.stale(directory, with(List.of(grade(999, 1L, 11L)), List.of(), List.of(), List.of()))).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(grade(100, 77L, 11L)), List.of(), List.of(), List.of()))).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(grade(100, 1L, 77L)), List.of(), List.of(), List.of()))).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(grade(100, null, null)), List.of(), List.of(), List.of()))).isFalse();
    }

    /** A timeline entry or agenda item names this person, so a missing one must not be stored as nobody. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("recordsOfTeacher")
    void unknownPersonIsAGapWhereverARecordNamesOne(String kind, LongFunction<StudentRecords> recordsOf) {
        assertThat(DirectoryGaps.stale(directory, recordsOf.apply(77))).as("unknown").isTrue();
        assertThat(DirectoryGaps.stale(directory, recordsOf.apply(11))).as("known").isFalse();
    }

    static Stream<Arguments> recordsOfTeacher() {
        return Stream.of(
                named("behaviour", id -> only(List.of(new BehaviourPoint(1, "+5", "x", null, id, 1, null)), List.of(),
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of())),
                named("attendance", id -> only(List.of(), List.of(new Attendance("a", 500L, TODAY, 1, 1, 100, id, null)),
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of())),
                named("homework", id -> only(List.of(), List.of(),
                        List.of(new Homework(1, "x", "x", id, TODAY, TODAY, List.of())), List.of(), List.of(),
                        List.of(), List.of(), List.of())),
                named("parent meeting", id -> only(List.of(), List.of(), List.of(),
                        List.of(new ParentMeeting(1, "x", "x", "14", TODAY, null, id)), List.of(), List.of(), List.of(),
                        List.of())),
                named("teacher absence", id -> only(List.of(), List.of(), List.of(), List.of(),
                        List.of(new TeacherAbsence(1, id, TODAY, TODAY, null, null)), List.of(), List.of(), List.of())),
                named("announcement", id -> only(List.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(new Announcement("nb", "x", "x", TODAY, TODAY, id, null, false)), List.of(), List.of())),
                named("note", id -> only(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(new Note(1, "x", null, id, TODAY, NotePolarity.NEUTRAL)), List.of())),
                named("descriptive grade", id -> only(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(), List.of(new DescriptiveGrade("1", 100L, "6", "x", id, TODAY, null, 1, List.of(),
                                List.of(), DescriptiveGrade.DescriptiveSystem.CLASSIC)))));
    }

    private static Arguments named(String kind, LongFunction<StudentRecords> recordsOf) {
        return Arguments.of(kind, recordsOf);
    }

    private static StudentRecords only(List<BehaviourPoint> behaviour, List<Attendance> attendances,
                                       List<Homework> homework, List<ParentMeeting> meetings,
                                       List<TeacherAbsence> absences, List<Announcement> announcements,
                                       List<Note> notes, List<DescriptiveGrade> descriptive) {
        return new StudentRecords(List.of(), behaviour, attendances, List.of(), homework, meetings, List.of(), absences,
                announcements, notes, Optional.empty(), descriptive, List.of(), List.of());
    }

    @Test
    void unknownAttendanceEventAndNoteReferencesAreGaps() {
        Attendance unknownLesson = new Attendance("a", 777L, TODAY, 1, 1, 100, null, null);
        Attendance unknownType = new Attendance("b", 500L, TODAY, 1, 1, 555, null, null);
        Attendance noLesson = new Attendance("c", null, TODAY, 1, 1, 100, null, null);
        CalendarEvent unknownCategory = new CalendarEvent(1, "x", TODAY, 31L, null, null, null, null, null, null, null);
        CalendarEvent unknownSubject = new CalendarEvent(1, "x", TODAY, null, 31L, null, null, null, null, null, null);
        Note unknownNoteCategory = new Note(1, "x", 99L, null, TODAY, NotePolarity.NEUTRAL);

        assertThat(DirectoryGaps.stale(directory, with(List.of(), List.of(unknownLesson), List.of(), List.of()))).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(), List.of(unknownType), List.of(), List.of()))).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(), List.of(noLesson), List.of(), List.of()))).isFalse();
        assertThat(DirectoryGaps.stale(directory, with(List.of(), List.of(), List.of(unknownCategory), List.of()))).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(), List.of(), List.of(unknownSubject), List.of()))).isTrue();
        assertThat(DirectoryGaps.stale(directory, with(List.of(), List.of(), List.of(), List.of(unknownNoteCategory)))).isTrue();
    }
}
