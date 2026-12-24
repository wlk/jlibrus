package io.github.wlk.jlibrus.server.domain.student;

import io.github.wlk.jlibrus.client.model.Announcement;
import io.github.wlk.jlibrus.client.model.Attendance;
import io.github.wlk.jlibrus.client.model.BehaviourPoint;
import io.github.wlk.jlibrus.client.model.DescriptiveGrade;
import io.github.wlk.jlibrus.client.model.Grade;
import io.github.wlk.jlibrus.client.model.Homework;
import io.github.wlk.jlibrus.client.model.Note;
import io.github.wlk.jlibrus.client.model.ParentMeeting;
import io.github.wlk.jlibrus.client.model.TeacherAbsence;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Detects records that reference ids the cached {@link Directory} does not know (a new teacher, subject or
 * category appeared after it was cached). Such a directory must be refreshed before anything is stored,
 * because timeline entries are written once and never corrected.
 */
public final class DirectoryGaps {

    private DirectoryGaps() {
    }

    public static boolean stale(Directory d, StudentRecords r) {
        return people(r).anyMatch(id -> unknown(d.people(), id)) || missesSubjectOrCategory(d, r);
    }

    private static boolean missesSubjectOrCategory(Directory d, StudentRecords r) {
        return r.grades().stream().anyMatch(g -> unknown(d.subjects(), g.subjectId())
                        || unknown(d.gradeCategories(), g.categoryId()))
                || r.attendances().stream().anyMatch(a -> unknown(d.lessons(), a.lessonId())
                        || unknown(d.attendanceTypes(), a.typeId()))
                || r.events().stream().anyMatch(e -> unknown(d.eventCategories(), e.categoryId())
                        || unknown(d.subjects(), e.subjectId()))
                || r.notes().stream().anyMatch(n -> unknown(d.noteCategories(), n.categoryId()));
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

    private static boolean unknown(Map<Long, ?> known, Long id) {
        return id != null && !known.containsKey(id);
    }
}
