package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.backend.infrastructure.web.ClientNetworkResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
@RequiredArgsConstructor
public class RequestAdmissionFilter extends OncePerRequestFilter {
    private static final String LANE = RequestAdmissionFilter.class.getName() + ".lane";

    private final SlowReaderLimit slowReaders = new SlowReaderLimit(System::nanoTime);
    private final LargeAnswers largeAnswers = new LargeAnswers();
    private final RequestLanes lanes;
    private final RequestSlots slots;
    private final MemoryBudget budget;
    private final ClientNetworkResolver clientNetworks;
    private final Refusals refusals;

    static RequestLane laneOf(HttpServletRequest request) {
        return request.getAttribute(LANE) instanceof RequestLane lane ? lane : RequestLane.PUBLIC;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return RouteGroups.classify(request).isOperational() && RequestLanes.isRead(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        ClassifiedRoute route = RouteGroups.classify(request);
        if (RequestUtil.isFromLocalPlugin(request) && !route.servesPlugins()) {
            refusals.notForPlugins(request, response);
            return;
        }
        RequestLane lane = lanes.laneOf(request, route);
        request.setAttribute(LANE, lane);
        Optional<RequestSlots.Slot> entered;
        try {
            entered = slots.enter(lane, clientNetworks.publicNetwork(request));
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            entered = Optional.empty();
        }
        if (entered.isEmpty()) {
            refusals.overloaded(request, response);
            return;
        }
        try (RequestSlots.Slot slot = entered.get()) {
            TransferPace pace = new TransferPace(System::nanoTime);
            HttpServletResponse paced = new PacedResponse(response, pace);
            if (lanes.keepsConnection(request)) {
                LastAnswer.unlessMoreFollow(response);
            }
            if (lane.streams()) {
                chain.doFilter(new PacedRequest(request, pace), paced);
            } else {
                answer(request, paced, chain, route, lane);
            }
        }
    }

    private void answer(HttpServletRequest request, HttpServletResponse response, FilterChain chain, ClassifiedRoute route,
                        RequestLane lane) throws ServletException, IOException {
        boolean read = RequestLanes.isRead(request);
        try (MemoryLease memory = budget.lease(lane)) {
            if (read && !hasRoomFor(largeAnswers.expectedBytes(route.path()), lane, memory)) {
                refusals.overloaded(request, response);
                return;
            }
            BufferedResponse buffered = new BufferedResponse(response, memory, !read);
            try {
                chain.doFilter(request, buffered);
            } finally {
                if (lane == RequestLane.PANEL && RequestUtil.getSessionEmail(request) == null) {
                    LastAnswer.on(response);
                }
            }
            largeAnswers.remember(route.path(), buffered.size());
            if (buffered.isOverBudget()) {
                response.reset();
                refusals.overloaded(request, response);
            } else {
                buffered.deliver(slowReaders);
            }
        }
    }

    private static boolean hasRoomFor(long bytes, RequestLane lane, MemoryLease memory) {
        return lane.hasCheckedKey() ? memory.reserve(bytes) : memory.reserveAtOnce(bytes);
    }
}
