package gg.modl.backend.infrastructure.retry;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RetryConfiguration {
    @Bean
    RetryPause retryPause() {
        return RetryPause.sleeping();
    }
}
