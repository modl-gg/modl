package gg.modl.backend.livemoderation.controller;

import static gg.modl.backend.infrastructure.proto.ProtoMapperSupport.toTimestamp;

import gg.modl.backend.ai.data.AIAnalysisResult;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.livemoderation.episode.AutomodEpisodeService;
import gg.modl.backend.livemoderation.episode.AutomodEpisodes;
import gg.modl.backend.livemoderation.repository.AutomodEpisodeRow;
import gg.modl.backend.livemoderation.repository.EpisodeEvidence;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.ticket.controller.PanelTicketProtoMapper;
import gg.modl.proto.modl.v1.AutomodChatEvidence;
import gg.modl.proto.modl.v1.AutomodEpisode;
import gg.modl.proto.modl.v1.AutomodEpisodeDecision;
import gg.modl.proto.modl.v1.AutomodEpisodeSource;
import gg.modl.proto.modl.v1.AutomodEpisodesResponse;
import gg.modl.proto.modl.v1.AutomodEvidence;
import gg.modl.proto.modl.v1.VoiceEvidenceQuote;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(RESTMappingV1.PANEL_TICKETS)
@RequiresPanelPermission(PermissionService.TICKET_VIEW_ALL)
@RequiredArgsConstructor
public class PanelAutomodEpisodesController {
    private final AutomodEpisodeService episodes;

    @GetMapping("/{id}/automod-episodes")
    public AutomodEpisodesResponse list(@PathVariable String id) {
        return toProto(episodes.list(id));
    }

    @PostMapping("/{id}/automod-episodes/{episodeId}/apply")
    public ResponseEntity<Void> apply(@PathVariable String id, @PathVariable String episodeId, HttpServletRequest request) {
        episodes.apply(RequestUtil.getRequestServer(request), id, episodeId, RequestUtil.requireSessionEmail(request));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/automod-episodes/{episodeId}/dismiss")
    public ResponseEntity<Void> dismiss(@PathVariable String id, @PathVariable String episodeId, HttpServletRequest request) {
        episodes.dismiss(RequestUtil.getRequestServer(request), id, episodeId, RequestUtil.requireSessionEmail(request));
        return ResponseEntity.noContent().build();
    }

    static AutomodEpisodesResponse toProto(AutomodEpisodes listed) {
        AutomodEpisodesResponse.Builder response = AutomodEpisodesResponse.newBuilder().setDroppedEpisodes(listed.droppedEpisodes());
        listed.episodes().forEach(episode -> response.addEpisodes(toProto(episode)));
        return response.build();
    }

    private static AutomodEvidence toProto(EpisodeEvidence line) {
        EpisodeEvidence.SpokenQuote spoken = line.spoken();
        if (spoken != null) {
            return AutomodEvidence.newBuilder().setVoice(VoiceEvidenceQuote.newBuilder()
                .setClipId(spoken.clipId())
                .setSpeakerUuid(spoken.speakerUuid())
                .setLineKey(spoken.lineKey())).build();
        }
        AutomodChatEvidence.Builder chat = AutomodChatEvidence.newBuilder()
            .setChatLogId(Long.toString(line.chatLogId()))
            .setText(line.text())
            .setSentAt(toTimestamp(line.sentAt()))
            .setServerName(line.serverName())
            .setBySubject(line.bySubject());
        String username = line.username();
        if (username != null) {
            chat.setUsername(username);
        }
        return AutomodEvidence.newBuilder().setChat(chat).build();
    }

    private static AutomodEpisode toProto(AutomodEpisodeRow episode) {
        AutomodEpisode.Builder proto = AutomodEpisode.newBuilder()
            .setId(episode.id())
            .setOpenedAt(toTimestamp(episode.openedAt()))
            .setSource(switch (episode.source()) {
                case CHAT -> AutomodEpisodeSource.AUTOMOD_EPISODE_SOURCE_CHAT;
                case VOICE -> AutomodEpisodeSource.AUTOMOD_EPISODE_SOURCE_VOICE;
            })
            .setOutcomeTarget(episode.outcomeTarget())
            .setDecision(switch (episode.decision()) {
                case PENDING -> AutomodEpisodeDecision.AUTOMOD_EPISODE_DECISION_PENDING;
                case AGREED -> AutomodEpisodeDecision.AUTOMOD_EPISODE_DECISION_AGREED;
                case DISAGREED -> AutomodEpisodeDecision.AUTOMOD_EPISODE_DECISION_DISAGREED;
                case UNREVIEWED -> AutomodEpisodeDecision.AUTOMOD_EPISODE_DECISION_UNREVIEWED;
            });
        for (EpisodeEvidence line : episode.evidence()) {
            proto.addEvidence(toProto(line));
        }
        AIAnalysisResult verdict = episode.verdict();
        if (verdict != null) {
            proto.setVerdict(PanelTicketProtoMapper.toAiAnalysis(verdict));
        }
        String decidedBy = episode.decidedBy();
        if (decidedBy != null) {
            proto.setDecidedBy(decidedBy);
        }
        String punishmentId = episode.punishmentId();
        if (punishmentId != null) {
            proto.setPunishmentId(punishmentId);
        }
        return proto.build();
    }
}
