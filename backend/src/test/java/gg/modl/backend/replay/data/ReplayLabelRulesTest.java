package gg.modl.backend.replay.data;

import static org.assertj.core.api.Assertions.assertThat;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import gg.modl.proto.modl.v1.SubmitReplayLabelsRequest;
import gg.modl.proto.modl.v1.SubmitReplayLabelsRequest.ReplayLabel.CheatDetail;
import gg.modl.proto.modl.v1.SubmitReplayLabelsRequest.ReplayLabel.TimeRange;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class ReplayLabelRulesTest {
    private static final String UUID = "11111111-2222-3333-4444-555555555555";

    private final Validator validator = ValidatorFactory.newBuilder().build();

    @Test
    void theLimitsComeFromTheRequestRules() {
        assertThat(ReplayLabelLimits.MAX_PLAYERS).isEqualTo(20);
        assertThat(ReplayLabelLimits.UUID_MAX_LENGTH).isEqualTo(64);
        assertThat(ReplayLabelLimits.PLAYER_NAME_MAX_LENGTH).isEqualTo(64);
        assertThat(ReplayLabelLimits.VERDICT_MAX_LENGTH).isEqualTo(32);
        assertThat(ReplayLabelLimits.MIN_CONFIDENCE).isZero();
        assertThat(ReplayLabelLimits.MAX_CONFIDENCE).isEqualTo(100);
        assertThat(ReplayLabelLimits.MAX_CHEATS).isEqualTo(20);
        assertThat(ReplayLabelLimits.NOTES_MAX_LENGTH).isEqualTo(2000);
        assertThat(ReplayLabelLimits.CHEAT_TYPE_MAX_LENGTH).isEqualTo(64);
        assertThat(ReplayLabelLimits.MAX_TIME_RANGES).isEqualTo(50);
        assertThat(ReplayLabelLimits.MAX_TIME_RANGE_MS).isEqualTo(24L * 60L * 60L * 1000L);
    }

    @Test
    void aCompleteLabelWithAZeroLengthRangeIsAccepted() throws ValidationException {
        assertThat(valid(request(cheatingLabel("aim", range(5_000L, 5_000L))))).isTrue();
    }

    @Test
    void onlyTheKnownVerdictsAreAccepted() throws ValidationException {
        for (String verdict : new String[] {"legit", "cheating", "unsure"}) {
            assertThat(valid(request(label(verdict)))).as(verdict).isTrue();
        }
        assertThat(valid(request(label("guilty")))).isFalse();
        assertThat(valid(request(label("")))).isFalse();
    }

    @Test
    void onlyTheKnownCheatTypesAreAccepted() throws ValidationException {
        for (String type : new String[] {"aim", "trigger", "strafe_wtap", "connection", "scaffold", "automation",
            "xray_esp", "movement", "other"}) {
            assertThat(valid(request(cheatingLabel(type, range(0L, 1_000L))))).as(type).isTrue();
        }
        assertThat(valid(request(cheatingLabel("reach", range(0L, 1_000L))))).isFalse();
    }

    @Test
    void aBlankPlayerIdIsRefused() throws ValidationException {
        assertThat(valid(request(label("legit").toBuilder().setUuid(" ").build()))).isFalse();
        assertThat(valid(request(label("legit").toBuilder().setUuid("").build()))).isFalse();
    }

    @Test
    void anInvertedTimeRangeIsRefused() throws ValidationException {
        assertThat(valid(request(cheatingLabel("aim", range(10_000L, 5_000L))))).isFalse();
    }

    @Test
    void aTimeRangeBeyondADayIsRefused() throws ValidationException {
        assertThat(valid(request(cheatingLabel("aim", range(0L, ReplayLabelLimits.MAX_TIME_RANGE_MS + 1))))).isFalse();
    }

    @Test
    void notesOverTheLimitAreRefused() throws ValidationException {
        SubmitReplayLabelsRequest.ReplayLabel atLimit = label("legit").toBuilder()
            .setNotes("n".repeat(ReplayLabelLimits.NOTES_MAX_LENGTH)).build();
        SubmitReplayLabelsRequest.ReplayLabel overLimit = label("legit").toBuilder()
            .setNotes("n".repeat(ReplayLabelLimits.NOTES_MAX_LENGTH + 1)).build();

        assertThat(valid(request(atLimit))).isTrue();
        assertThat(valid(request(overLimit))).isFalse();
    }

    @Test
    void confidenceOutsideZeroToOneHundredIsRefused() throws ValidationException {
        assertThat(valid(request(label("legit").toBuilder().setConfidence(101).build()))).isFalse();
        assertThat(valid(request(label("legit").toBuilder().setConfidence(-1).build()))).isFalse();
    }

    @Test
    void tooManyPlayersCheatsOrRangesAreRefused() throws ValidationException {
        SubmitReplayLabelsRequest players = SubmitReplayLabelsRequest.newBuilder()
            .addAllPlayers(Collections.nCopies(ReplayLabelLimits.MAX_PLAYERS + 1, label("legit"))).build();
        CheatDetail cheat = cheat("aim", range(0L, 1L));
        SubmitReplayLabelsRequest.ReplayLabel cheats = label("cheating").toBuilder()
            .addAllCheats(Collections.nCopies(ReplayLabelLimits.MAX_CHEATS + 1, cheat)).build();
        CheatDetail ranges = cheat.toBuilder()
            .addAllTimeRanges(Collections.nCopies(ReplayLabelLimits.MAX_TIME_RANGES, range(0L, 1L))).build();

        assertThat(valid(players)).isFalse();
        assertThat(valid(request(cheats))).isFalse();
        assertThat(valid(request(label("cheating").toBuilder().addCheats(ranges).build()))).isFalse();
    }

    @Test
    void anEmptySubmissionIsRefused() throws ValidationException {
        assertThat(valid(SubmitReplayLabelsRequest.getDefaultInstance())).isFalse();
    }

    private boolean valid(SubmitReplayLabelsRequest request) throws ValidationException {
        return validator.validate(request).isSuccess();
    }

    private static SubmitReplayLabelsRequest request(SubmitReplayLabelsRequest.ReplayLabel label) {
        return SubmitReplayLabelsRequest.newBuilder().addPlayers(label).build();
    }

    private static SubmitReplayLabelsRequest.ReplayLabel label(String verdict) {
        return SubmitReplayLabelsRequest.ReplayLabel.newBuilder().setUuid(UUID).setVerdict(verdict).setConfidence(80).build();
    }

    private static SubmitReplayLabelsRequest.ReplayLabel cheatingLabel(String type, TimeRange range) {
        return label("cheating").toBuilder().addCheats(cheat(type, range)).build();
    }

    private static CheatDetail cheat(String type, TimeRange range) {
        return CheatDetail.newBuilder().setType(type).addTimeRanges(range).build();
    }

    private static TimeRange range(long startMs, long endMs) {
        return TimeRange.newBuilder().setStartMs(startMs).setEndMs(endMs).build();
    }
}
