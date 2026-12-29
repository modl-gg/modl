package gg.modl.backend.infrastructure.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Valid;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;

class ValidOnContainerElementsTest {
    private static final String ROOT_PACKAGE = "gg.modl.backend";
    private static final String TEST_SUFFIX = "Test";
    private static final List<Class<?>> CONTAINERS = List.of(Iterable.class, Map.class, Optional.class);

    @Test
    void cascadedContainersMarkTheirElementsInsteadOfTheContainer() throws ClassNotFoundException {
        List<String> offenders = new ArrayList<>();
        for (Class<?> type : backendClasses()) {
            offenders.addAll(validContainers(type));
        }

        assertThat(offenders)
            .as("@Valid on a container makes Hibernate Validator log HV000271; write List<@Valid X> instead")
            .isEmpty();
    }

    @Test
    void theRuleFindsValidOnEveryContainerDeclaration() {
        assertThat(validContainers(ValidOnList.class)).isNotEmpty();
        assertThat(validContainers(ValidOnMap.class)).isNotEmpty();
        assertThat(validContainers(ValidOnOptional.class)).isNotEmpty();
        assertThat(validContainers(ValidOnMethodParameter.class)).isNotEmpty();
        assertThat(validContainers(ValidOnElements.class)).isEmpty();
        assertThat(validContainers(ValidOnValue.class)).isEmpty();
    }

    private static List<String> validContainers(Class<?> type) {
        List<String> found = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            addIfCascadedContainer(found, type, field.getName(), field, field.getType());
        }
        for (Executable executable : executables(type)) {
            if (executable instanceof Method method) {
                addIfCascadedContainer(found, type, method.getName() + "()", method, method.getReturnType());
            }
            for (Parameter parameter : executable.getParameters()) {
                addIfCascadedContainer(found, type, executable.getName() + "(" + parameter.getName() + ")", parameter,
                    parameter.getType());
            }
        }
        return found;
    }

    private static void addIfCascadedContainer(List<String> found, Class<?> owner, String member, AnnotatedElement element,
                                               Class<?> declaredType) {
        if (element.isAnnotationPresent(Valid.class) && isContainer(declaredType)) {
            found.add(owner.getName() + "#" + member);
        }
    }

    private static boolean isContainer(Class<?> declaredType) {
        return CONTAINERS.stream().anyMatch(container -> container.isAssignableFrom(declaredType));
    }

    private static List<Executable> executables(Class<?> type) {
        return Stream.concat(Stream.of(type.getDeclaredConstructors()), Stream.of(type.getDeclaredMethods())).toList();
    }

    private static List<Class<?>> backendClasses() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
                return true;
            }
        };
        scanner.addIncludeFilter((reader, factory) -> !isTestClass(reader.getClassMetadata().getClassName()));
        List<Class<?>> classes = new ArrayList<>();
        ClassLoader loader = ValidOnContainerElementsTest.class.getClassLoader();
        for (BeanDefinition candidate : scanner.findCandidateComponents(ROOT_PACKAGE)) {
            classes.add(Class.forName(candidate.getBeanClassName(), false, loader));
        }
        return classes;
    }

    private static boolean isTestClass(String className) {
        int nested = className.indexOf('$');
        String topLevel = nested < 0 ? className : className.substring(0, nested);
        return topLevel.endsWith(TEST_SUFFIX);
    }

    private record Element(String name) {
    }

    private record ValidOnList(@Valid List<Element> elements) {
    }

    private record ValidOnMap(@Valid Map<String, Element> elements) {
    }

    private record ValidOnOptional(@Valid Optional<Element> element) {
    }

    private record ValidOnElements(List<@Valid Element> elements, Map<String, @Valid Element> named) {
    }

    private record ValidOnValue(@Valid Element element) {
    }

    interface ValidOnMethodParameter {
        void accept(@Valid List<Element> elements);
    }
}
