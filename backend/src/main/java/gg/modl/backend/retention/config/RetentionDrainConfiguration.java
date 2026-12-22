package gg.modl.backend.retention.config;

import gg.modl.backend.infrastructure.scheduling.BulkWorkPause;
import gg.modl.backend.retention.TimedDrain;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RetentionDrainConfiguration {

    @Bean
    TimedDrain retentionDrain(BulkWorkPause bulkWorkPause) {
        return TimedDrain.pausedBy(bulkWorkPause);
    }
}
