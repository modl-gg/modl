package gg.modl.backend.infrastructure.filter;

import gg.modl.backend.infrastructure.overload.AccountSlotFilter;
import gg.modl.backend.infrastructure.overload.RequestBodyFilter;
import gg.modl.backend.infrastructure.ratelimit.AccountRateLimitFilter;
import gg.modl.backend.instance.InstanceContext;
import jakarta.servlet.Filter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration
@RequiredArgsConstructor
public class FilterConfig {
    private final InstanceContext instanceContext;
    private final DatabaseFailureFilter databaseFailureFilter;
    private final ApiKeyFilter apiKeyFilter;
    private final SessionAuthenticationFilter sessionAuthenticationFilter;
    private final PanelPermissionFilter panelPermissionFilter;
    private final OriginCsrfFilter originCsrfFilter;
    private final AccountRateLimitFilter accountRateLimitFilter;
    private final AccountSlotFilter accountSlotFilter;
    private final RequestBodyFilter requestBodyFilter;

    @Bean
    public FilterRegistrationBean<InstanceRequestFilter> instanceRequestFilter() {
        FilterRegistrationBean<InstanceRequestFilter> registrationBean =
            new FilterRegistrationBean<>(new InstanceRequestFilter(instanceContext));
        registrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE + 3);
        return registrationBean;
    }

    @Bean
    public FilterRegistrationBean<DatabaseFailureFilter> databaseFailureFilterRegistration() {
        FilterRegistrationBean<DatabaseFailureFilter> registrationBean = new FilterRegistrationBean<>(databaseFailureFilter);
        registrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registrationBean;
    }

    @Bean
    public FilterRegistrationBean<ApiKeyFilter> apiKeyFilterRegistration() {
        return securityChainOnly(apiKeyFilter);
    }

    @Bean
    public FilterRegistrationBean<SessionAuthenticationFilter> sessionAuthenticationFilterRegistration() {
        return securityChainOnly(sessionAuthenticationFilter);
    }

    @Bean
    public FilterRegistrationBean<PanelPermissionFilter> panelPermissionFilterRegistration() {
        return securityChainOnly(panelPermissionFilter);
    }

    @Bean
    public FilterRegistrationBean<OriginCsrfFilter> originCsrfFilterRegistration() {
        return securityChainOnly(originCsrfFilter);
    }

    @Bean
    public FilterRegistrationBean<AccountRateLimitFilter> accountRateLimitFilterRegistration() {
        return securityChainOnly(accountRateLimitFilter);
    }

    @Bean
    public FilterRegistrationBean<AccountSlotFilter> accountSlotFilterRegistration() {
        return securityChainOnly(accountSlotFilter);
    }

    @Bean
    public FilterRegistrationBean<RequestBodyFilter> requestBodyFilterRegistration() {
        return securityChainOnly(requestBodyFilter);
    }

    private static <T extends Filter> FilterRegistrationBean<T> securityChainOnly(T filter) {
        FilterRegistrationBean<T> registrationBean = new FilterRegistrationBean<>(filter);
        registrationBean.setEnabled(false);
        return registrationBean;
    }
}
