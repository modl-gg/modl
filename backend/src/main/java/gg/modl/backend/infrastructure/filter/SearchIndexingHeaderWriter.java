package gg.modl.backend.infrastructure.filter;

import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.security.web.header.HeaderWriter;

final class SearchIndexingHeaderWriter implements HeaderWriter {
    static final String HEADER = "X-Robots-Tag";
    static final String NO_INDEX = "noindex";

    private static final Set<String> INDEXED_PAGES = Set.of("/", "/knowledgebase", "/appeal", "/submit-ticket", "/privacy/moderation");
    private static final Set<String> INDEXED_SECTIONS = Set.of("/article", "/submit-ticket");

    @Override
    public void writeHeaders(HttpServletRequest request, HttpServletResponse response) {
        ClassifiedRoute route = RouteGroups.classify(request);
        if (!route.isApi() && !isFile(route.path()) && !isIndexed(route)) {
            response.setHeader(HEADER, NO_INDEX);
        }
    }

    private static boolean isFile(String path) {
        return path.indexOf('.', path.lastIndexOf('/') + 1) >= 0;
    }

    private static boolean isIndexed(ClassifiedRoute route) {
        return INDEXED_PAGES.contains(route.path()) || INDEXED_SECTIONS.stream().anyMatch(route::isChildOf);
    }
}
