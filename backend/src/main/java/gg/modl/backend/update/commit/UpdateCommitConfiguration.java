package gg.modl.backend.update.commit;

import gg.modl.backend.infrastructure.proto.ProtobufErrorResponseWriter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration(proxyBeanMethods = false)
public class UpdateCommitConfiguration {
    @Bean
    FilterRegistrationBean<UpdateCommitGateFilter> updateCommitGateFilter(UpdateGate gate,
                                                                          ProtobufErrorResponseWriter protobufErrors) {
        FilterRegistrationBean<UpdateCommitGateFilter> registration =
            new FilterRegistrationBean<>(new UpdateCommitGateFilter(gate, protobufErrors));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
