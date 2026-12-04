package gg.modl.backend.infrastructure.startup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanInstantiationException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.UnsatisfiedDependencyException;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.diagnostics.FailureAnalyzer;
import org.springframework.context.ApplicationContextException;
import org.springframework.core.io.support.SpringFactoriesLoader;

class StartRefusalFailureAnalyzerTest {
    private static final String REASON = "Another process is using /data/database. Give each server its own data directory.";

    @Test
    void describesARefusalBuriedUnderTheBeanCreationChainWithItsReasonAlone() {
        StartRefusedException refusal = new StartRefusedException(REASON);

        FailureAnalysis analysis = new StartRefusalFailureAnalyzer().analyze(startFailure(refusal));

        assertThat(analysis).isNotNull();
        assertThat(analysis.getDescription()).isEqualTo(REASON);
        assertThat(analysis.getAction()).isNull();
        assertThat(analysis.getCause()).isSameAs(refusal);
    }

    @Test
    void aSubtypeOfARefusalIsDescribedTheSameWay() {
        FailureAnalysis analysis = new StartRefusalFailureAnalyzer().analyze(startFailure(new SubtypeRefusal(REASON)));

        assertThat(analysis).isNotNull();
        assertThat(analysis.getDescription()).isEqualTo(REASON);
    }

    @Test
    void anUnexpectedFailureKeepsSpringsReportWithItsStackTrace() {
        assertThat(new StartRefusalFailureAnalyzer().analyze(startFailure(new IllegalStateException(REASON)))).isNull();
    }

    @Test
    void theRegisteredAnalyzersAnswerARefusalWithItsReasonBeforeAnyOther() {
        List<FailureAnalyzer> analyzers = SpringFactoriesLoader
            .forDefaultResourceLocation(StartRefusalFailureAnalyzerTest.class.getClassLoader())
            .load(FailureAnalyzer.class, SpringFactoriesLoader.FailureHandler.handleMessage((message, failure) -> {
            }));
        Throwable failure = startFailure(new StartRefusedException(REASON));

        Optional<FailureAnalysis> first = analyzers.stream()
            .map(analyzer -> analyzer.analyze(failure))
            .filter(Objects::nonNull)
            .findFirst();

        assertThat(analyzers).hasAtLeastOneElementOfType(StartRefusalFailureAnalyzer.class);
        assertThat(first).hasValueSatisfying(analysis -> assertThat(analysis.getDescription()).isEqualTo(REASON));
    }

    private static Throwable startFailure(Throwable refusal) {
        BeanInstantiationException instantiation = new BeanInstantiationException(Object.class,
            "Factory method 'instanceLock' threw exception with message: " + refusal.getMessage(), refusal);
        BeanCreationException lock = new BeanCreationException("instanceLock", "Failed to instantiate", instantiation);
        UnsatisfiedDependencyException connections = new UnsatisfiedDependencyException(null, "databaseConnections", "instanceLock",
            lock);
        return new ApplicationContextException("Unable to start web server", connections);
    }

    private static final class SubtypeRefusal extends StartRefusedException {
        private SubtypeRefusal(String reason) {
            super(reason);
        }
    }
}
