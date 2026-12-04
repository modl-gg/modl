package gg.modl.backend.infrastructure.authorization;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.pattern.PathPatternParser;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

public final class PanelHandlerMappingTestSupport {

    private static final String BACKEND_PACKAGE = "gg.modl.backend";
    private static final List<Class<?>> PANEL_CONTROLLERS = scanPanelControllers();

    private PanelHandlerMappingTestSupport() {
    }

    private static List<Class<?>> scanPanelControllers() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        String productionClasses = codeLocation(PanelAccessPolicyResolver.class);
        List<Class<?>> controllers = scanner.findCandidateComponents(BACKEND_PACKAGE).stream()
            .map(BeanDefinition::getBeanClassName)
            .filter(Objects::nonNull)
            .<Class<?>>map(PanelHandlerMappingTestSupport::load)
            .filter(controller -> productionClasses.equals(codeLocation(controller)))
            .filter(PanelHandlerMappingTestSupport::carriesPanelPermission)
            .sorted(Comparator.comparing(Class::getName))
            .toList();
        if (controllers.isEmpty()) {
            throw new IllegalStateException("No panel controllers found under " + BACKEND_PACKAGE);
        }
        return controllers;
    }

    private static boolean carriesPanelPermission(Class<?> controller) {
        return Stream.<AnnotatedElement>concat(Stream.of(controller), Arrays.stream(controller.getDeclaredMethods()))
            .anyMatch(PanelHandlerMappingTestSupport::hasPanelPermission);
    }

    private static boolean hasPanelPermission(AnnotatedElement element) {
        return AnnotatedElementUtils.hasAnnotation(element, RequiresPanelPermission.class);
    }

    private static Class<?> load(String className) {
        try {
            return ClassUtils.forName(className, PanelHandlerMappingTestSupport.class.getClassLoader());
        } catch (ClassNotFoundException exception) {
            throw new IllegalStateException("Cannot load controller " + className, exception);
        }
    }

    private static String codeLocation(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation().toString();
    }

    public static PanelAccessPolicyResolver buildResolver() {
        return new PanelAccessPolicyResolver(providerOf(buildHandlerMapping()));
    }

    public static RequestMappingHandlerMapping buildHandlerMapping() {
        Object[] controllers = PANEL_CONTROLLERS.stream()
            .map(PanelHandlerMappingTestSupport::instantiateWithMocks)
            .toArray();
        return handlerMappingOf(controllers);
    }

    public static RequestMappingHandlerMapping handlerMappingOf(Object... controllers) {
        GenericApplicationContext context = new GenericApplicationContext();
        context.refresh();
        for (Object controller : controllers) {
            context.getBeanFactory().registerSingleton(controller.getClass().getName(), controller);
        }
        RequestMappingHandlerMapping handlerMapping = new RequestMappingHandlerMapping();
        handlerMapping.setPatternParser(new PathPatternParser());
        handlerMapping.setApplicationContext(context);
        handlerMapping.afterPropertiesSet();
        return handlerMapping;
    }

    private static Object instantiateWithMocks(Class<?> controller) {
        Constructor<?> constructor = widestConstructor(controller);
        constructor.setAccessible(true);
        Class<?>[] parameterTypes = constructor.getParameterTypes();
        Object[] arguments = new Object[parameterTypes.length];
        for (int index = 0; index < parameterTypes.length; index++) {
            arguments[index] = Mockito.mock(parameterTypes[index]);
        }
        try {
            return constructor.newInstance(arguments);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Failed to instantiate controller " + controller.getName(), exception);
        }
    }

    private static Constructor<?> widestConstructor(Class<?> controller) {
        return Arrays.stream(controller.getDeclaredConstructors())
            .max(Comparator.comparingInt(Constructor::getParameterCount))
            .orElseThrow(() -> new IllegalStateException("No constructor for " + controller.getName()));
    }

    public static ObjectProvider<RequestMappingHandlerMapping> providerOf(RequestMappingHandlerMapping handlerMapping) {
        return new ObjectProvider<>() {
            @Override
            public RequestMappingHandlerMapping getObject() {
                return handlerMapping;
            }

            @Override
            public RequestMappingHandlerMapping getObject(Object... args) {
                return handlerMapping;
            }

            @Override
            public RequestMappingHandlerMapping getIfAvailable() {
                return handlerMapping;
            }

            @Override
            public RequestMappingHandlerMapping getIfUnique() {
                return handlerMapping;
            }
        };
    }
}
