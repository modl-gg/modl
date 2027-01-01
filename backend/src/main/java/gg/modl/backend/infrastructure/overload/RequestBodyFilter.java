package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@RequiredArgsConstructor
public class RequestBodyFilter extends OncePerRequestFilter {
    private static final Set<String> BODILESS_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private static final String JSON = "json";

    private final RequestBodyReader reader = new RequestBodyReader(System::nanoTime);
    private final MemoryBudget budget;
    private final Refusals refusals;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        ClassifiedRoute route = RouteGroups.classify(request);
        String method = request.getMethod().toUpperCase(Locale.ROOT);
        if (RequestBodyLimits.streams(route, method)) {
            chain.doFilter(request, response);
            return;
        }
        String contentType = contentTypeOf(request);
        if (isForm(contentType) && hasBody(request)) {
            refusals.unsupportedForm(request, response);
            return;
        }
        if (BODILESS_METHODS.contains(method)) {
            chain.doFilter(request, response);
            return;
        }
        try (MemoryLease memory = budget.lease(RequestAdmissionFilter.laneOf(request))) {
            BufferedBody body;
            try {
                body = admitted(request, RequestBodyLimits.of(route, method), memory, contentType);
            } catch (RequestBodyRefusedException refusal) {
                refusals.refused(request, response, refusal);
                return;
            }
            chain.doFilter(new BufferedRequest(request, body), response);
        }
    }

    private BufferedBody admitted(HttpServletRequest request, BodyLimit limit, MemoryLease memory, String contentType)
        throws IOException {
        if (request.getContentLengthLong() > limit.maxBytes()) {
            throw RequestBodyRefusedException.tooLarge(limit);
        }
        BufferedBody body = reader.read(request.getInputStream(), limit, memory);
        if (contentType.contains(JSON)) {
            body.admitJson();
        }
        return body;
    }

    private static boolean hasBody(HttpServletRequest request) {
        long announced = request.getContentLengthLong();
        if (announced >= 0) {
            return announced > 0;
        }
        try {
            return request.getInputStream().read() >= 0;
        } catch (IOException unfinished) {
            return true;
        }
    }

    private static String contentTypeOf(HttpServletRequest request) {
        String contentType = request.getContentType();
        return contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
    }

    private static boolean isForm(String contentType) {
        return contentType.contains(MediaType.MULTIPART_FORM_DATA_VALUE)
            || contentType.contains(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
    }
}
