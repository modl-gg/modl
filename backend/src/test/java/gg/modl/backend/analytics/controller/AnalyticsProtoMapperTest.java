package gg.modl.backend.analytics.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.analytics.service.PlayerActivitySummary;
import gg.modl.proto.modl.v1.PlayerActivityResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnalyticsProtoMapperTest {
    @Test
    void suspiciousActivityCarriesNoProxyCount() {
        assertThat(PlayerActivityResponse.SuspiciousActivity.getDescriptor().findFieldByName("proxy_count")).isNull();
    }

    @Test
    void suspiciousActivityMapsEveryVpnStatusAndHostingCount() {
        PlayerActivitySummary summary = new PlayerActivitySummary(List.of(), List.of(),
            new PlayerActivitySummary.SuspiciousActivity(3, 5, 7, 2));

        PlayerActivityResponse.SuspiciousActivity mapped = AnalyticsProtoMapper.toPlayerActivity(summary).getSuspiciousActivity();

        assertThat(mapped.getVpnYesCount()).isEqualTo(3);
        assertThat(mapped.getVpnNoCount()).isEqualTo(5);
        assertThat(mapped.getVpnUnknownCount()).isEqualTo(7);
        assertThat(mapped.getHostingCount()).isEqualTo(2);
    }
}
