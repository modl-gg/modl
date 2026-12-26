package gg.modl.backend.infrastructure.net;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HostNamesTest {
    @ParameterizedTest
    @ValueSource(strings = {"mail.example.com", "localhost", "mail_relay", "10.0.0.5", "::1", "2001:db8::25"})
    void aNameOrAnAddressIsAHost(String host) {
        assertThat(HostNames.isHost(host)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "mail example.com", "mail.example.com:25", "https://mail.example.com", "user@mail.example.com",
        "[::1]", "::1::", "mail.example.com\r\nX: y"})
    void anythingElseIsNot(String value) {
        assertThat(HostNames.isHost(value)).isFalse();
    }

    @Test
    void aNameIsAtMost253CharactersLong() {
        assertThat(HostNames.isHost("a".repeat(253))).isTrue();
        assertThat(HostNames.isHost("a".repeat(254))).isFalse();
    }
}
