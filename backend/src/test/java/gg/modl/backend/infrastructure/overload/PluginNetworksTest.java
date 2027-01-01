package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PluginNetworksTest {
    private final PluginNetworks networks = new PluginNetworks();

    @Test
    void onlyAddressesThatShowedAKeyAreKnown() {
        networks.remember("203.0.113.9");

        assertThat(networks.contains("203.0.113.9")).isTrue();
        assertThat(networks.contains("203.0.113.10")).isFalse();
    }
}
