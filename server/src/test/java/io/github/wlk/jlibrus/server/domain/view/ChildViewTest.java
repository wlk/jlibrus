package io.github.wlk.jlibrus.server.domain.view;

import io.github.wlk.jlibrus.server.domain.TestStudent;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ChildViewTest {

    @Test
    void childReadFromLibrusIsNamedByItsLabelElseTheStudentsName() {
        assertThat(ChildView.of("1234567u", Optional.empty(), TestStudent.directory()))
                .isEqualTo(new ChildView("1234567u", "Ola Kowalska", "4b", "SP 7"));
        assertThat(ChildView.of("1234567u", Optional.of("Ola"), TestStudent.directory()).name()).isEqualTo("Ola");
    }

    @Test
    void unreadableChildIsNamedByItsLabelElseItsLoginWithoutClassOrSchool() {
        assertThat(ChildView.unreadable("1234567u", Optional.of("Ola")))
                .isEqualTo(new ChildView("1234567u", "Ola", null, null));
        assertThat(ChildView.unreadable("1234567u", Optional.empty()).name()).isEqualTo("1234567u");
    }
}
