package gg.modl.backend.livemoderation.repository;

import static gg.modl.backend.database.jooq.Tables.LIVE_WATCH;
import static gg.modl.backend.database.jooq.Tables.LIVE_WATCH_ADDS;

import gg.modl.backend.database.expiry.ExpiringRows;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class LiveWatchExpiry {
    @Bean
    ExpiringRows liveWatchRows() {
        return new ExpiringRows(LIVE_WATCH, LIVE_WATCH.EXPIRES_AT);
    }

    @Bean
    ExpiringRows liveWatchAddRows() {
        return new ExpiringRows(LIVE_WATCH_ADDS, LIVE_WATCH_ADDS.EXPIRES_AT);
    }
}
