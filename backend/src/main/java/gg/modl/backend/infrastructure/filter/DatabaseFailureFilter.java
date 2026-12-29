package gg.modl.backend.infrastructure.filter;

import gg.modl.backend.database.failure.DatabaseBusyException;
import gg.modl.backend.database.failure.DatabaseUnavailableException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Component
public class DatabaseFailureFilter extends OncePerRequestFilter {
    private final HandlerExceptionResolver exceptionResolver;

    public DatabaseFailureFilter(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (DatabaseBusyException | DatabaseUnavailableException failure) {
            if (response.isCommitted() || exceptionResolver.resolveException(request, response, null, failure) == null) {
                throw failure;
            }
        }
    }
}
