package gg.modl.backend.player.controller;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.punishment.dto.response.PunishmentSearchResult;
import gg.modl.proto.modl.v1.PunishmentSearchResultsResponse;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class PunishmentSearchResultsProtoTest {
    @Test
    void everyResultTravelsWithItsPlayerAndIssueTime() {
        Instant issued = Instant.parse("2026-06-15T13:58:00.250Z");

        PunishmentSearchResultsResponse response = PanelPlayerProtoMapper.toPunishmentSearchResults(List.of(
            new PunishmentSearchResult("AB12CD34", "Steve", 2, "Active", issued)));

        assertThat(response.getResultsList()).singleElement().satisfies(result -> {
            assertThat(result.getId()).isEqualTo("AB12CD34");
            assertThat(result.getPlayerName()).isEqualTo("Steve");
            assertThat(result.getTypeOrdinal()).isEqualTo(2);
            assertThat(result.getStatus()).isEqualTo("Active");
            assertThat(result.getIssued().getSeconds()).isEqualTo(issued.getEpochSecond());
            assertThat(result.getIssued().getNanos()).isEqualTo(issued.getNano());
        });
    }

    @Test
    void aMissingPlayerNameAndIssueTimeStayUnset() {
        PunishmentSearchResultsResponse response = PanelPlayerProtoMapper.toPunishmentSearchResults(List.of(
            new PunishmentSearchResult("AB12CD34", null, 0, "Inactive", null)));

        assertThat(response.getResultsList()).singleElement().satisfies(result -> {
            assertThat(result.hasPlayerName()).isFalse();
            assertThat(result.hasIssued()).isFalse();
        });
    }

    @Test
    void noResultsIsAnEmptyList() {
        assertThat(PanelPlayerProtoMapper.toPunishmentSearchResults(List.of()).getResultsCount()).isZero();
    }
}
