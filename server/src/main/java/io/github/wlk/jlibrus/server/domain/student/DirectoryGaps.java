package io.github.wlk.jlibrus.server.domain.student;

import io.github.wlk.jlibrus.client.model.Announcement;
import io.github.wlk.jlibrus.client.model.Attendance;
import io.github.wlk.jlibrus.client.model.BehaviourPoint;
import io.github.wlk.jlibrus.client.model.CalendarEvent;
import io.github.wlk.jlibrus.client.model.DescriptiveGrade;
import io.github.wlk.jlibrus.client.model.Grade;
import io.github.wlk.jlibrus.client.model.Homework;
import io.github.wlk.jlibrus.client.model.Note;
import io.github.wlk.jlibrus.client.model.ParentMeeting;
import io.github.wlk.jlibrus.client.model.TeacherAbsence;
import io.github.wlk.jlibrus.server.domain.student.DirectoryGap.Kind;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the ids that records reference and the cached {@link Directory} does not know (a new teacher, subject or
 * category appeared after it was cached). Such a directory must be refreshed before anything is stored,
 * because timeline entries are written once and never corrected. When that is worth it: {@link DirectoryReload}.
 */
public final class DirectoryGaps {

    private DirectoryGaps() {
    }

    public static Set<DirectoryGap> in(Directory d, StudentRecords r) {
        return Stream.of(
                missing(Kind.PERSON, d.people(), people(r)),
                missing(Kind.SUBJECT, d.subjects(), Stream.concat(
                        r.grades().stream().map(Grade::subjectId), r.events().stream().map(CalendarEvent::subjectId))),
                missing(Kind.LESSON, d.lessons(), r.attendances().stream().map(Attendance::lessonId)),
                missing(Kind.GRADE_CATEGORY, d.gradeCategories(), r.grades().stream().map(Grade::categoryId)),
                missing(Kind.ATTENDANCE_TYPE, d.attendanceTypes(), r.attendances().stream().map(Attendance::typeId)),
                missing(Kind.EVENT_CATEGORY, d.eventCategories(), r.events().stream().map(CalendarEvent::categoryId)),
                missing(Kind.NOTE_CATEGORY, d.noteCategories(), r.notes().stream().map(Note::categoryId)))
                .flatMap(Function.identity()).collect(Collectors.toUnmodifiableSet());
    }

    /** Everyone a timeline entry can name, whichever record names them; an id is null where Librus gives none. */
    private static Stream<Long> people(StudentRecords r) {
        return Stream.of(
                r.grades().stream().map(Grade::teacherId),
                r.descriptiveGrades().stream().map(DescriptiveGrade::teacherId),
                r.behaviour().stream().map(BehaviourPoint::teacherId),
                r.attendances().stream().map(Attendance::teacherId),
                r.notes().stream().map(Note::teacherId),
                r.announcements().stream().map(Announcement::authorId),
                r.homework().stream().map(Homework::teacherId),
                r.meetings().stream().map(ParentMeeting::teacherId),
                r.teacherAbsences().stream().map(TeacherAbsence::teacherId)).flatMap(Function.identity());
    }

    private static Stream<DirectoryGap> missing(Kind kind, Map<Long, ?> known, Stream<Long> ids) {
        return ids.filter(Objects::nonNull).filter(id -> !known.containsKey(id)).map(id -> new DirectoryGap(kind, id));
    }
}
