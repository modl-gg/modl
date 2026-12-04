package gg.modl.minecraft.core.punishment;

import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse;
import gg.modl.minecraft.api.http.response.PunishmentDetailResponse.PunishmentDetail;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.util.Java8Collections;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class PunishmentDetailLookupTest {
    private static final String ID = "ZZZZZZZZ";

    @Test
    void aPunishmentTheServerDoesNotKnowIsAbsent() {
        Optional<PunishmentDetail> found = PunishmentDetailLookup.find(
                answering(Java8Collections.failedFuture(new ApiClientException(404, "Punishment not found", "NOT_FOUND"))),
                ID).join();

        assertFalse(found.isPresent());
    }

    @Test
    void anUnsuccessfulAnswerIsAbsent() {
        Optional<PunishmentDetail> found = PunishmentDetailLookup.find(
                answering(CompletableFuture.completedFuture(new PunishmentDetailResponse(null, 200))), ID).join();

        assertFalse(found.isPresent());
    }

    @Test
    void aKnownPunishmentIsReturned() {
        PunishmentDetail detail = PunishmentDetail.builder().build();

        Optional<PunishmentDetail> found = PunishmentDetailLookup.find(
                answering(CompletableFuture.completedFuture(new PunishmentDetailResponse(detail, 200))), ID).join();

        assertTrue(found.isPresent());
        assertSame(detail, found.get());
    }

    @Test
    void aMalformedIdIsAbsentWithoutARequest() {
        Optional<PunishmentDetail> found = PunishmentDetailLookup.find(new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PunishmentDetailResponse> getPunishmentDetail(String punishmentId) {
                return fail("no request expected for a malformed id");
            }
        }, "BAD\nID").join();

        assertFalse(found.isPresent());
    }

    @Test
    void anUnreachablePanelStaysAFailure() {
        PanelUnavailableException unavailable = new PanelUnavailableException("/minecraft/punishments/" + ID, 503, "down");

        CompletionException failure = assertThrows(CompletionException.class,
                () -> PunishmentDetailLookup.find(answering(Java8Collections.failedFuture(unavailable)), ID).join());

        assertSame(unavailable, failure.getCause());
    }

    @Test
    void anotherRefusalStaysAFailure() {
        ApiClientException refused = new ApiClientException(403, "Forbidden", "PERMISSION_DENIED");

        CompletionException failure = assertThrows(CompletionException.class,
                () -> PunishmentDetailLookup.find(answering(Java8Collections.failedFuture(refused)), ID).join());

        assertSame(refused, failure.getCause());
    }

    private static FakeModlHttpClient answering(CompletableFuture<PunishmentDetailResponse> answer) {
        return new FakeModlHttpClient() {
            @Override
            public CompletableFuture<PunishmentDetailResponse> getPunishmentDetail(String punishmentId) {
                return answer;
            }
        };
    }
}
