package gg.modl.backend.replay.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.nullToEmpty;

import gg.modl.backend.replay.data.ReplayLabel;
import gg.modl.backend.replay.dto.PanelReplayView;
import gg.modl.proto.modl.v1.PanelReplayResponse;
import gg.modl.proto.modl.v1.ReplayLabelResponse;
import gg.modl.proto.modl.v1.SubmitReplayLabelsRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ReplayProtoMapper {

    public PanelReplayResponse toPanelReplay(PanelReplayView replay) {
        return PanelReplayResponse.newBuilder()
            .setReplayId(nullToEmpty(replay.replayId()))
            .setMcVersion(nullToEmpty(replay.mcVersion()))
            .setStatus(replay.status().id())
            .setFileSize(replay.fileSize())
            .setCreatedAt(replay.createdAt())
            .setTargetUuid(nullToEmpty(replay.targetUuid()))
            .setTargetName(nullToEmpty(replay.targetName()))
            .addAllLabels(replay.labels().stream().map(ReplayProtoMapper::toProtoLabel).toList())
            .setReplayUrl(nullToEmpty(replay.replayUrl()))
            .setFormatVersion(replay.formatVersion() == null ? 0 : replay.formatVersion())
            .build();
    }

    private static SubmitReplayLabelsRequest.ReplayLabel toProtoLabel(ReplayLabel label) {
        return SubmitReplayLabelsRequest.ReplayLabel.newBuilder()
            .setUuid(label.getUuid())
            .setPlayerName(nullToEmpty(label.getPlayerName()))
            .setVerdict(label.getVerdict())
            .setConfidence(label.getConfidence())
            .addAllCheats(label.getCheats().stream().map(ReplayProtoMapper::toProtoCheat).toList())
            .setNotes(nullToEmpty(label.getNotes()))
            .build();
    }

    private static SubmitReplayLabelsRequest.ReplayLabel.CheatDetail toProtoCheat(ReplayLabel.CheatDetail cheat) {
        return SubmitReplayLabelsRequest.ReplayLabel.CheatDetail.newBuilder()
            .setType(cheat.getType())
            .addAllTimeRanges(cheat.getTimeRanges().stream().map(ReplayProtoMapper::toProtoRange).toList())
            .build();
    }

    private static SubmitReplayLabelsRequest.ReplayLabel.TimeRange toProtoRange(ReplayLabel.TimeRange range) {
        return SubmitReplayLabelsRequest.ReplayLabel.TimeRange.newBuilder()
            .setStartMs(range.getStartMs())
            .setEndMs(range.getEndMs())
            .build();
    }

    public ReplayLabelResponse labelResponse(String status) {
        return ReplayLabelResponse.newBuilder()
            .setStatus(nullToEmpty(status))
            .build();
    }

    public List<ReplayLabel> toReplayLabels(SubmitReplayLabelsRequest request) {
        List<ReplayLabel> labels = new ArrayList<>(request.getPlayersCount());
        for (SubmitReplayLabelsRequest.ReplayLabel player : request.getPlayersList()) {
            labels.add(toReplayLabel(player));
        }
        return labels;
    }

    private ReplayLabel toReplayLabel(SubmitReplayLabelsRequest.ReplayLabel player) {
        ReplayLabel label = new ReplayLabel();
        label.setUuid(player.getUuid());
        label.setPlayerName(player.getPlayerName());
        label.setVerdict(player.getVerdict());
        label.setConfidence(player.getConfidence());
        label.setNotes(player.getNotes());

        List<ReplayLabel.CheatDetail> cheats = new ArrayList<>(player.getCheatsCount());
        for (SubmitReplayLabelsRequest.ReplayLabel.CheatDetail cheat : player.getCheatsList()) {
            cheats.add(toCheatDetail(cheat));
        }
        label.setCheats(cheats);
        return label;
    }

    private ReplayLabel.CheatDetail toCheatDetail(SubmitReplayLabelsRequest.ReplayLabel.CheatDetail cheat) {
        ReplayLabel.CheatDetail detail = new ReplayLabel.CheatDetail();
        detail.setType(cheat.getType());

        List<ReplayLabel.TimeRange> ranges = new ArrayList<>(cheat.getTimeRangesCount());
        for (SubmitReplayLabelsRequest.ReplayLabel.TimeRange range : cheat.getTimeRangesList()) {
            ReplayLabel.TimeRange timeRange = new ReplayLabel.TimeRange();
            timeRange.setStartMs(range.getStartMs());
            timeRange.setEndMs(range.getEndMs());
            ranges.add(timeRange);
        }
        detail.setTimeRanges(ranges);
        return detail;
    }
}
