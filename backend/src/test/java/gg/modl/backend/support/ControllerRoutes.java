package gg.modl.backend.support;

import java.lang.reflect.Method;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

public final class ControllerRoutes {
    private static final String BASE_PACKAGE = "gg.modl.backend";

    private ControllerRoutes() {
    }

    public record Route(String handler, List<RequestMethod> methods, String path) {
        public List<String> lines() {
            if (methods.isEmpty()) {
                throw new IllegalStateException(handler + " answers " + path + " without an explicit HTTP method");
            }
            return methods.stream().map(method -> method + " " + path).toList();
        }
    }

    public static List<Route> everyController(Predicate<Method> handlers) throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Route> routes = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
            Class<?> controller = Class.forName(candidate.getBeanClassName());
            if (!isTestClass(controller)) {
                routes.addAll(of(controller, handlers));
            }
        }
        return routes;
    }

    public static List<String> linesUnder(String path) throws ClassNotFoundException {
        return sortedLines(everyController(method -> true).stream().filter(route -> route.path().startsWith(path)).toList());
    }

    private static boolean isTestClass(Class<?> type) {
        CodeSource tests = ControllerRoutes.class.getProtectionDomain().getCodeSource();
        CodeSource source = type.getProtectionDomain().getCodeSource();
        return tests != null && source != null && tests.getLocation().equals(source.getLocation());
    }

    public static List<Route> of(Class<?> controller, Predicate<Method> handlers) {
        RequestMapping prefix = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        List<String> classPaths = prefix == null ? List.of("") : pathsOrRoot(prefix.path());
        List<Route> routes = new ArrayList<>();
        for (Method method : controller.getDeclaredMethods()) {
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping == null || !handlers.test(method)) continue;
            String handler = controller.getSimpleName() + "." + method.getName();
            for (String classPath : classPaths) {
                for (String methodPath : pathsOrRoot(mapping.path())) {
                    routes.add(new Route(handler, List.of(mapping.method()), classPath + methodPath));
                }
            }
        }
        return routes;
    }

    public static List<String> sortedLines(List<Route> routes) {
        return routes.stream().flatMap(route -> route.lines().stream()).sorted().toList();
    }

    private static List<String> pathsOrRoot(String[] paths) {
        return paths.length == 0 ? List.of("") : List.of(paths);
    }
}
