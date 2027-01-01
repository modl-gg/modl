package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.rest.RequestUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@RequiredArgsConstructor
public class AccountSlotFilter extends OncePerRequestFilter {
    private final RequestSlots slots;
    private final Refusals refusals;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String account = RequestUtil.getSessionEmail(request);
        if (account == null) {
            chain.doFilter(request, response);
            return;
        }
        Optional<RequestSlots.Slot> entered;
        try {
            entered = slots.enterAccount(account);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            entered = Optional.empty();
        }
        if (entered.isEmpty()) {
            refusals.overloaded(request, response);
            return;
        }
        try (RequestSlots.Slot slot = entered.get()) {
            chain.doFilter(request, response);
        }
    }
}
