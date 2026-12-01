package io.github.wlk.jlibrus.server.domain.view;

import io.github.wlk.jlibrus.server.domain.student.Directory;

import java.util.Optional;

/**
 * A child as shown in the child switcher; class and school are null while its Librus account fails.
 *
 * @param id the child's Librus login
 */
public record ChildView(String id, String name, String className, String school) {

    /** The child as read from Librus; a configured label wins over the student's name. */
    public static ChildView of(String id, Optional<String> label, Directory directory) {
        return new ChildView(id, label.orElse(directory.me().studentName()), directory.schoolClass().name(),
                directory.school().name());
    }

    /** A child whose Librus details cannot be read, so it is still listed: named by its label, else its login. */
    public static ChildView unreadable(String id, Optional<String> label) {
        return new ChildView(id, label.orElse(id), null, null);
    }
}
