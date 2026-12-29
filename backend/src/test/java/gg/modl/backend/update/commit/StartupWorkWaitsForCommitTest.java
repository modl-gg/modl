package gg.modl.backend.update.commit;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.sql.DatabaseWorkExecutor;
import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.databasemove.service.DatabaseMoveService;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.livemoderation.ingest.LiveChatIngest;
import gg.modl.backend.livemoderation.voice.LiveVoiceIngest;
import gg.modl.backend.update.state.InstanceStateRepository;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

class StartupWorkWaitsForCommitTest {
    private static final String ROOT_PACKAGE = "gg.modl.backend";
    private static final Set<Class<?>> MAY_RUN_ON_READY = Set.of(UpdateCommit.class);
    private static final Set<Class<?>> DATABASE_ACCESS = Set.of(UnitOfWork.class, DatabaseWorkExecutor.class, DSLContext.class);
    private static final Set<Class<?>> GUARDS_ITS_OWN_COMMITTED_WORK = Set.of(DatabaseMoveService.class, LiveChatIngest.class,
        LiveVoiceIngest.class);
    private static final String REPOSITORY_SUFFIX = "Repository";
    private static final String SETTINGS_STORE_SUFFIX = "SettingsStore";

    @Test
    void onlyTheCommitListensForTheReadyEvent() throws ClassNotFoundException {
        List<String> early = new ArrayList<>();
        for (Class<?> type : backendClasses()) {
            for (Method method : type.getDeclaredMethods()) {
                if (listensFor(method, ApplicationReadyEvent.class) && !MAY_RUN_ON_READY.contains(type)) {
                    early.add(type.getName() + "#" + method.getName());
                }
            }
        }

        assertThat(early).as("startup work must listen for InstanceCommittedEvent").isEmpty();
    }

    @Test
    void scheduledDatabaseWorkGoesThroughScheduledDatabaseJobs() throws ClassNotFoundException {
        List<String> direct = new ArrayList<>();
        for (Class<?> type : backendClasses()) {
            if (hasScheduledMethod(type) && touchesDatabaseDirectly(type) && !takesScheduledDatabaseJobs(type)) {
                direct.add(type.getName());
            }
        }

        assertThat(direct).as("scheduled classes with database access must run it through ScheduledDatabaseJobs").isEmpty();
    }

    @Test
    void databaseWorkAfterTheCommitGoesThroughScheduledDatabaseJobs() throws ClassNotFoundException {
        List<Class<?>> direct = new ArrayList<>();
        for (Class<?> type : backendClasses()) {
            if (listensFor(type, InstanceCommittedEvent.class) && (touchesDatabaseDirectly(type) || takesSettingsStore(type))
                && !takesScheduledDatabaseJobs(type)) {
                direct.add(type);
            }
        }

        assertThat(direct).as("one failing listener must not end a start that has already committed")
            .containsExactlyInAnyOrderElementsOf(GUARDS_ITS_OWN_COMMITTED_WORK);
    }

    @Test
    void theRuleRecognizesEveryDirectDatabaseDependency() {
        assertThat(touchesDatabaseDirectly(TakesUnitOfWork.class)).isTrue();
        assertThat(touchesDatabaseDirectly(TakesRepositoryPort.class)).isTrue();
        assertThat(touchesDatabaseDirectly(TakesWorkExecutor.class)).isTrue();
        assertThat(touchesDatabaseDirectly(TakesDsl.class)).isTrue();
        assertThat(touchesDatabaseDirectly(TakesNothing.class)).isFalse();
        assertThat(takesScheduledDatabaseJobs(TakesJobs.class)).isTrue();
        assertThat(takesScheduledDatabaseJobs(TakesUnitOfWork.class)).isFalse();
    }

    private static boolean listensFor(Class<?> type, Class<?> event) {
        return Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> listensFor(method, event));
    }

    private static boolean listensFor(Method method, Class<?> event) {
        EventListener listener = method.getAnnotation(EventListener.class);
        if (listener == null) {
            return false;
        }
        boolean declared = Arrays.asList(listener.value()).contains(event)
            || Arrays.asList(listener.classes()).contains(event);
        boolean parameter = method.getParameterCount() == 1 && method.getParameterTypes()[0] == event;
        return declared || parameter;
    }

    private static boolean hasScheduledMethod(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> method.isAnnotationPresent(Scheduled.class));
    }

    private static boolean touchesDatabaseDirectly(Class<?> type) {
        return constructorParameters(type).anyMatch(parameter -> DATABASE_ACCESS.contains(parameter) || isRepositoryPort(parameter));
    }

    private static boolean takesScheduledDatabaseJobs(Class<?> type) {
        return constructorParameters(type).anyMatch(ScheduledDatabaseJobs.class::equals);
    }

    private static boolean takesSettingsStore(Class<?> type) {
        return constructorParameters(type).anyMatch(parameter -> parameter.getSimpleName().endsWith(SETTINGS_STORE_SUFFIX));
    }

    private static boolean isRepositoryPort(Class<?> parameter) {
        return parameter.isInterface() && parameter.getName().startsWith(ROOT_PACKAGE + ".")
            && parameter.getSimpleName().endsWith(REPOSITORY_SUFFIX);
    }

    private static Stream<Class<?>> constructorParameters(Class<?> type) {
        return Arrays.stream(type.getDeclaredConstructors()).flatMap(constructor -> Arrays.stream(constructor.getParameterTypes()));
    }

    private static List<Class<?>> backendClasses() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return true;
            }
        };
        scanner.addIncludeFilter((reader, factory) -> !reader.getClassMetadata().getClassName().contains("Test"));
        List<Class<?>> classes = new ArrayList<>();
        ClassLoader loader = StartupWorkWaitsForCommitTest.class.getClassLoader();
        for (BeanDefinition candidate : scanner.findCandidateComponents(ROOT_PACKAGE)) {
            classes.add(Class.forName(candidate.getBeanClassName(), false, loader));
        }
        return classes;
    }

    private record TakesUnitOfWork(UnitOfWork unitOfWork) {
    }

    private record TakesRepositoryPort(InstanceStateRepository repository) {
    }

    private record TakesWorkExecutor(DatabaseWorkExecutor work) {
    }

    private record TakesDsl(DSLContext dsl) {
    }

    private record TakesJobs(ScheduledDatabaseJobs jobs, UnitOfWork unitOfWork) {
    }

    private record TakesNothing(String name) {
    }
}
