package io.github.wlk.jlibrus.server.domain.student;

import io.github.wlk.jlibrus.client.model.AccountInfo;
import io.github.wlk.jlibrus.client.model.AttendanceKind;
import io.github.wlk.jlibrus.client.model.AttendanceType;
import io.github.wlk.jlibrus.client.model.Classroom;
import io.github.wlk.jlibrus.client.model.EventCategory;
import io.github.wlk.jlibrus.client.model.GradeCategory;
import io.github.wlk.jlibrus.client.model.GradeComment;
import io.github.wlk.jlibrus.client.model.LessonAssignment;
import io.github.wlk.jlibrus.client.model.NoteCategory;
import io.github.wlk.jlibrus.client.model.Person;
import io.github.wlk.jlibrus.client.model.School;
import io.github.wlk.jlibrus.client.model.SchoolClass;
import io.github.wlk.jlibrus.client.model.Subject;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Rarely-changing reference data of one child, indexed by id, with name lookups that never fail
 * (unknown ids resolve to an empty string).
 */
public record Directory(AccountInfo me, SchoolClass schoolClass, School school,
                        Map<Long, Subject> subjects, Map<Long, Person> people,
                        Map<Long, LessonAssignment> lessons, Map<Long, Classroom> classrooms,
                        Map<Long, GradeCategory> gradeCategories, Map<Long, GradeComment> gradeComments,
                        Map<Long, AttendanceType> attendanceTypes, Map<Long, EventCategory> eventCategories,
                        Map<Long, NoteCategory> noteCategories) {

    public Directory {
        subjects = Map.copyOf(subjects);
        people = Map.copyOf(people);
        lessons = Map.copyOf(lessons);
        classrooms = Map.copyOf(classrooms);
        gradeCategories = Map.copyOf(gradeCategories);
        gradeComments = Map.copyOf(gradeComments);
        attendanceTypes = Map.copyOf(attendanceTypes);
        eventCategories = Map.copyOf(eventCategories);
        noteCategories = Map.copyOf(noteCategories);
    }

    public String subjectName(Long id) {
        return lookup(subjects, id).map(Subject::name).orElse("");
    }

    public String personName(Long id) {
        return lookup(people, id).map(Person::fullName).orElse("");
    }

    public String classroomName(Long id) {
        return lookup(classrooms, id).map(Classroom::displayName).orElse("");
    }

    public String eventCategoryName(Long id) {
        return lookup(eventCategories, id).map(EventCategory::name).orElse("");
    }

    public String noteCategoryName(Long id) {
        return lookup(noteCategories, id).map(NoteCategory::name).orElse("");
    }

    /** Subject of a teaching assignment ({@code Lessons}), the only link an attendance has to its subject. */
    public String lessonSubject(Long lessonId) {
        return lookup(lessons, lessonId).map(lesson -> subjectName(lesson.subjectId())).orElse("");
    }

    public Optional<AttendanceType> attendanceType(Long id) {
        return lookup(attendanceTypes, id);
    }

    /** What an attendance record means; a type the directory does not know counts as present. */
    public AttendanceKind attendanceKind(Long typeId) {
        return attendanceType(typeId).map(AttendanceType::kind).orElse(AttendanceKind.PRESENT);
    }

    /** Texts of a grade's comments joined with "; "; comments the directory does not know are left out. */
    public String gradeCommentText(List<Long> commentIds) {
        return commentIds.stream().map(gradeComments::get).filter(Objects::nonNull).map(GradeComment::text)
                .collect(Collectors.joining("; "));
    }

    public Optional<GradeCategory> gradeCategory(Long id) {
        return lookup(gradeCategories, id);
    }

    private static <T> Optional<T> lookup(Map<Long, T> map, Long id) {
        return id == null ? Optional.empty() : Optional.ofNullable(map.get(id));
    }
}
