package gg.modl.backend.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImmediateUnitOfWorkTest {
    private final ImmediateUnitOfWork unitOfWork = new ImmediateUnitOfWork();
    private final List<String> steps = new ArrayList<>();

    @Test
    void effectsRunInOrderAfterTheOutermostWrite() {
        String result = unitOfWork.write(() -> {
            unitOfWork.afterCommit(() -> steps.add("first effect, inside: " + unitOfWork.insideWrite()));
            unitOfWork.write(() -> unitOfWork.afterCommit(() -> steps.add("second effect")));
            steps.add("unit, inside: " + unitOfWork.insideWrite());
            return "done";
        });

        assertThat(result).isEqualTo("done");
        assertThat(steps).containsExactly("unit, inside: true", "first effect, inside: false", "second effect");
    }

    @Test
    void aFailedWriteRunsNoEffectAndCountsNoWrite() {
        assertThatThrownBy(() -> unitOfWork.write(() -> {
            unitOfWork.afterCommit(() -> steps.add("effect"));
            throw new IllegalStateException("refused");
        })).isInstanceOf(IllegalStateException.class).hasMessage("refused");

        assertThat(steps).isEmpty();
        assertThat(unitOfWork.writes()).isZero();
        assertThat(unitOfWork.insideWrite()).isFalse();
    }

    @Test
    void joinedWritesCountAsOne() {
        unitOfWork.write(() -> unitOfWork.write(() -> steps.add("joined")));
        unitOfWork.write(() -> steps.add("alone"));

        assertThat(unitOfWork.writes()).isEqualTo(2);
    }

    @Test
    void anEffectNeedsAWrite() {
        assertThatThrownBy(() -> unitOfWork.afterCommit(() -> steps.add("effect"))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> unitOfWork.read(() -> {
            unitOfWork.afterCommit(() -> steps.add("effect"));
            return null;
        })).isInstanceOf(IllegalStateException.class);
        assertThat(steps).isEmpty();
    }

    @Test
    void unitsNestOnlyTheWayTheDatabaseAllows() {
        assertThatThrownBy(() -> unitOfWork.read(() -> unitOfWork.write(() -> "written")))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> unitOfWork.write(() -> unitOfWork.report(() -> "reported")))
            .isInstanceOf(IllegalStateException.class);
        assertThat(unitOfWork.write(() -> unitOfWork.read(() -> "read"))).isEqualTo("read");
        assertThat(unitOfWork.report(() -> "reported")).isEqualTo("reported");
        assertThat(unitOfWork.search(() -> "found")).isEqualTo("found");
    }
}
