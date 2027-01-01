package gg.modl.backend.infrastructure.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import gg.modl.backend.infrastructure.overload.AccountSlotFilter;
import gg.modl.backend.infrastructure.overload.RequestAdmissionFilter;
import gg.modl.backend.infrastructure.overload.RequestBodyFilter;
import gg.modl.backend.infrastructure.ratelimit.AccountRateLimitFilter;
import gg.modl.backend.infrastructure.ratelimit.RateLimitFilter;
import gg.modl.backend.instance.InstanceContext;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.annotation.OrderUtils;

class FilterConfigTest {
    private final FilterConfig config = new FilterConfig(mock(InstanceContext.class), mock(DatabaseFailureFilter.class), mock(ApiKeyFilter.class),
        mock(SessionAuthenticationFilter.class), mock(PanelPermissionFilter.class), mock(OriginCsrfFilter.class),
        mock(AccountRateLimitFilter.class), mock(AccountSlotFilter.class), mock(RequestBodyFilter.class));

    @Test
    void aFailedKeyLookupBeforeTheSecurityChainIsStillAnswered() {
        FilterRegistrationBean<DatabaseFailureFilter> failures = config.databaseFailureFilterRegistration();

        assertThat(failures.isEnabled()).isTrue();
        assertThat(failures.getOrder())
            .isLessThan(OrderUtils.getOrder(RateLimitFilter.class, 0))
            .isLessThan(OrderUtils.getOrder(RequestAdmissionFilter.class, 0));
    }
}
