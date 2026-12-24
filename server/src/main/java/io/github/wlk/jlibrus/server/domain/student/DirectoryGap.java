package io.github.wlk.jlibrus.server.domain.student;

/** An id that a record names and the child's {@link Directory} does not know. */
public record DirectoryGap(Kind kind, long id) {

    /** The list of the directory the id is missing from; the same number may exist in several. */
    public enum Kind {
        PERSON, SUBJECT, LESSON, GRADE_CATEGORY, ATTENDANCE_TYPE, EVENT_CATEGORY, NOTE_CATEGORY
    }
}
