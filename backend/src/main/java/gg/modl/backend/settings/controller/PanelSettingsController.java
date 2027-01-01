package gg.modl.backend.settings.controller;

import gg.modl.backend.ai.settings.AIModerationSettings;
import gg.modl.backend.ai.settings.AIModerationSettingsService;
import gg.modl.backend.ai.settings.AiModerationSettingsChange;
import gg.modl.backend.appeal.settings.AppealSettings;
import gg.modl.backend.appeal.settings.AppealSettingsService;
import gg.modl.backend.infrastructure.authorization.PanelAccessRule;
import gg.modl.backend.infrastructure.authorization.RequiresPanelPermission;
import gg.modl.backend.infrastructure.exception.ValidationException;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.infrastructure.validation.BeanValidationRunner;
import gg.modl.backend.player.settings.StaffNoteSettingsService;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettings;
import gg.modl.backend.punishment.enforcement.OffenderThresholdSettingsService;
import gg.modl.backend.replay.settings.ReplayRetentionSettings;
import gg.modl.backend.replay.settings.ReplayRetentionSettingsService;
import gg.modl.backend.retention.settings.DataRetentionChange;
import gg.modl.backend.retention.settings.DataRetentionSettings;
import gg.modl.backend.retention.settings.DataRetentionSettingsService;
import gg.modl.backend.role.service.PermissionService;
import gg.modl.backend.server.data.Server;
import gg.modl.backend.settings.data.GeneralSettings;
import gg.modl.backend.settings.data.SettingsFieldGroup;
import gg.modl.backend.settings.service.GeneralSettingsService;
import gg.modl.backend.settings.service.GeneralSettingsUpdater;
import gg.modl.backend.settings.service.IconUploadService;
import gg.modl.backend.settings.service.VersionedSettings;
import gg.modl.backend.ticket.settings.QuickResponseSettings;
import gg.modl.backend.ticket.settings.QuickResponseSettingsService;
import gg.modl.backend.ticket.settings.TicketFormSettings;
import gg.modl.backend.ticket.settings.TicketFormSettingsService;
import gg.modl.backend.ticket.settings.TicketLabelSettings;
import gg.modl.backend.ticket.settings.TicketLabelSettingsService;
import gg.modl.backend.ticket.settings.UpdateQuickResponsesRequest;
import gg.modl.backend.webhook.settings.WebhookSettings;
import gg.modl.backend.webhook.settings.WebhookSettingsChange;
import gg.modl.backend.webhook.settings.WebhookSettingsService;
import gg.modl.backend.webhook.settings.WebhookSettingsUpdater;
import gg.modl.proto.modl.v1.AppealSettingsEnvelope;
import gg.modl.proto.modl.v1.DataRetentionSettingsEnvelope;
import gg.modl.proto.modl.v1.GeneralSettingsEnvelope;
import gg.modl.proto.modl.v1.OffenderThresholdSettingsEnvelope;
import gg.modl.proto.modl.v1.PatchAppealSettingsRequest;
import gg.modl.proto.modl.v1.PatchDataRetentionSettingsRequest;
import gg.modl.proto.modl.v1.PatchGeneralSettingsRequest;
import gg.modl.proto.modl.v1.PatchQuickResponsesRequest;
import gg.modl.proto.modl.v1.PatchReplayRetentionSettingsRequest;
import gg.modl.proto.modl.v1.PatchStaffNoteSettingsRequest;
import gg.modl.proto.modl.v1.PatchStatusThresholdSettingsRequest;
import gg.modl.proto.modl.v1.PatchTicketFormSettingsRequest;
import gg.modl.proto.modl.v1.PatchTicketLabelSettingsRequest;
import gg.modl.proto.modl.v1.QuickResponseSettingsEnvelope;
import gg.modl.proto.modl.v1.ReplayRetentionSettingsEnvelope;
import gg.modl.proto.modl.v1.StaffNoteSettingsEnvelope;
import gg.modl.proto.modl.v1.TicketFormSettingsEnvelope;
import gg.modl.proto.modl.v1.TicketLabelSettingsEnvelope;
import gg.modl.proto.modl.v1.UpdateAIModerationSettingsRequest;
import gg.modl.proto.modl.v1.UpdateWebhookSettingsRequest;
import gg.modl.proto.modl.v1.UploadIconResponse;
import gg.modl.proto.modl.v1.WebhookTestResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping(RESTMappingV1.PANEL_SETTINGS)
@RequiresPanelPermission(view = PermissionService.ADMIN_SETTINGS_VIEW, modify = PermissionService.ADMIN_SETTINGS_MODIFY)
@RequiredArgsConstructor
public class PanelSettingsController {
    private final GeneralSettingsService generalSettingsService;
    private final GeneralSettingsUpdater generalSettingsUpdater;
    private final TicketLabelSettingsService ticketLabelSettingsService;
    private final AIModerationSettingsService aiModerationSettingsService;
    private final WebhookSettingsService webhookSettingsService;
    private final WebhookSettingsUpdater webhookSettingsUpdater;
    private final TicketFormSettingsService ticketFormSettingsService;
    private final QuickResponseSettingsService quickResponseSettingsService;
    private final IconUploadService iconUploadService;
    private final OffenderThresholdSettingsService offenderThresholdSettingsService;
    private final ReplayRetentionSettingsService replayRetentionSettingsService;
    private final DataRetentionSettingsService dataRetentionSettingsService;
    private final AppealSettingsService appealSettingsService;
    private final StaffNoteSettingsService staffNoteSettingsService;
    private final BeanValidationRunner validationRunner;

    @GetMapping("/general")
    public GeneralSettingsEnvelope getGeneralSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toGeneralSettingsEnvelope(generalSettingsService.getGeneralSettingsState(server));
    }

    @PatchMapping("/general")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public GeneralSettingsEnvelope patchGeneralSettings(
        @RequestBody PatchGeneralSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<GeneralSettings> updated = generalSettingsUpdater.patchGeneralSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            PanelSettingsProtoMapper.fromPatchGeneralSettingsRequest(body)
        );
        return PanelSettingsProtoMapper.toGeneralSettingsEnvelope(updated);
    }

    @GetMapping("/ticket-labels")
    @RequiresPanelPermission(rule = PanelAccessRule.TICKET_WORKFLOW_ACCESS)
    public TicketLabelSettingsEnvelope getTicketLabelSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toTicketLabelSettingsEnvelope(
            ticketLabelSettingsService.getTicketLabelSettingsState(server));
    }

    @PatchMapping("/ticket-labels")
    @RequiresPanelPermission(rule = PanelAccessRule.TICKET_WORKFLOW_ACCESS)
    public TicketLabelSettingsEnvelope patchTicketLabelSettings(
        @RequestBody PatchTicketLabelSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<TicketLabelSettings> updated = ticketLabelSettingsService.patchTicketLabelSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            PanelSettingsProtoMapper.fromPatchTicketLabelSettingsRequest(body)
        );
        return PanelSettingsProtoMapper.toTicketLabelSettingsEnvelope(updated);
    }

    @GetMapping("/appeals")
    public AppealSettingsEnvelope getAppealSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toAppealSettingsEnvelope(appealSettingsService.getAppealSettingsState(server));
    }

    @PatchMapping("/appeals")
    public AppealSettingsEnvelope patchAppealSettings(
        @RequestBody PatchAppealSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<AppealSettings> updated = appealSettingsService.patchAppealSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            body.hasCodeRequired() ? body.getCodeRequired() : null,
            body.hasAppealsPerPunishment() ? body.getAppealsPerPunishment() : null
        );
        return PanelSettingsProtoMapper.toAppealSettingsEnvelope(updated);
    }

    @GetMapping("/staff-notes")
    @RequiresPanelPermission(PermissionService.ADMIN_STAFF_MANAGE_ROLES)
    public StaffNoteSettingsEnvelope getStaffNoteSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toStaffNoteSettingsEnvelope(staffNoteSettingsService.state(server));
    }

    @PatchMapping("/staff-notes")
    @RequiresPanelPermission(PermissionService.ADMIN_STAFF_MANAGE_ROLES)
    public StaffNoteSettingsEnvelope patchStaffNoteSettings(
        @RequestBody PatchStaffNoteSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toStaffNoteSettingsEnvelope(staffNoteSettingsService.patch(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            body.hasNotesPerMinute() ? body.getNotesPerMinute() : null,
            body.hasWarningsOnJoin() ? body.getWarningsOnJoin() : null
        ));
    }

    @GetMapping("/status-thresholds")
    @RequiresPanelPermission(view = PermissionService.ADMIN_SETTINGS_VIEW_PUNISHMENTS, modify = PermissionService.ADMIN_SETTINGS_MODIFY_PUNISHMENTS)
    public OffenderThresholdSettingsEnvelope getStatusThresholds(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toOffenderThresholdSettingsEnvelope(
            offenderThresholdSettingsService.getThresholdSettingsState(server));
    }

    @PatchMapping("/status-thresholds")
    @RequiresPanelPermission(view = PermissionService.ADMIN_SETTINGS_VIEW_PUNISHMENTS, modify = PermissionService.ADMIN_SETTINGS_MODIFY_PUNISHMENTS)
    public OffenderThresholdSettingsEnvelope patchStatusThresholds(
        @RequestBody PatchStatusThresholdSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<OffenderThresholdSettings> updated = offenderThresholdSettingsService.replaceThresholdSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            PanelSettingsProtoMapper.fromOffenderThresholdSettings(body.getSettings())
        );
        return PanelSettingsProtoMapper.toOffenderThresholdSettingsEnvelope(updated);
    }

    @GetMapping("/replay-retention")
    public ReplayRetentionSettingsEnvelope getReplayRetentionSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toReplayRetentionSettingsEnvelope(
            replayRetentionSettingsService.getReplayRetentionSettingsState(server));
    }

    @PatchMapping("/replay-retention")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public ReplayRetentionSettingsEnvelope patchReplayRetentionSettings(
        @RequestBody PatchReplayRetentionSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<ReplayRetentionSettings> updated = replayRetentionSettingsService.patchReplayRetentionSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            body.hasEnabled() ? body.getEnabled() : null,
            body.hasDays() ? body.getDays() : null
        );
        return PanelSettingsProtoMapper.toReplayRetentionSettingsEnvelope(updated);
    }

    @GetMapping("/data-retention")
    public DataRetentionSettingsEnvelope getDataRetentionSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toDataRetentionSettingsEnvelope(
            dataRetentionSettingsService.getDataRetentionSettingsState(server));
    }

    @PatchMapping("/data-retention")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public DataRetentionSettingsEnvelope patchDataRetentionSettings(
        @RequestBody PatchDataRetentionSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<DataRetentionSettings> updated = dataRetentionSettingsService.patchDataRetentionSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            new DataRetentionChange(
                body.hasChatLogDays() ? body.getChatLogDays() : null,
                body.hasAuditLogDays() ? body.getAuditLogDays() : null,
                body.hasVoiceClipDays() ? body.getVoiceClipDays() : null,
                body.hasVoiceLogDays() ? body.getVoiceLogDays() : null,
                body.hasAttachedFilesExpire() ? body.getAttachedFilesExpire() : null,
                body.hasAttachedFileDays() ? body.getAttachedFileDays() : null)
        );
        return PanelSettingsProtoMapper.toDataRetentionSettingsEnvelope(updated);
    }

    @GetMapping("/ai-moderation")
    public gg.modl.proto.modl.v1.AIModerationSettings getAIModerationSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toAIModerationSettings(aiModerationSettingsService.getAIModerationSettingsState(server),
            aiModerationSettingsService.voiceReadiness());
    }

    @PatchMapping("/ai-moderation")
    public gg.modl.proto.modl.v1.AIModerationSettings updateAIModerationSettings(
        @RequestBody UpdateAIModerationSettingsRequest requestBody,
        HttpServletRequest request
    ) {
        return updateAIModeration(requestBody, request, SettingsFieldGroup.POLICY);
    }

    @PatchMapping("/ai-moderation/data-flow")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    public gg.modl.proto.modl.v1.AIModerationSettings updateAIModerationDataFlow(
        @RequestBody UpdateAIModerationSettingsRequest requestBody,
        HttpServletRequest request
    ) {
        return updateAIModeration(requestBody, request, SettingsFieldGroup.DATA_FLOW);
    }

    private gg.modl.proto.modl.v1.AIModerationSettings updateAIModeration(UpdateAIModerationSettingsRequest requestBody,
                                                                         HttpServletRequest request, SettingsFieldGroup group) {
        AiModerationSettingsChange change = PanelSettingsProtoMapper.fromUpdateAIModerationSettingsRequest(requestBody);
        validationRunner.validate(change);
        VersionedSettings<AIModerationSettings> updated = aiModerationSettingsService.update(RequestUtil.getRequestServer(request),
            RequestUtil.requireSessionEmail(request), requestBody.getExpectedVersion(), group, change,
            AcknowledgementProtoMapper.toInputs(requestBody.getAcknowledgementsList()));
        return PanelSettingsProtoMapper.toAIModerationSettings(updated, aiModerationSettingsService.voiceReadiness());
    }

    @GetMapping("/webhooks")
    public gg.modl.proto.modl.v1.WebhookSettings getWebhookSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toWebhookSettings(webhookSettingsService.getWebhookSettingsState(server),
            webhookSettingsService.lastDeliveryFailure());
    }

    @PatchMapping("/webhooks")
    public gg.modl.proto.modl.v1.WebhookSettings updateWebhookSettings(
        @RequestBody UpdateWebhookSettingsRequest requestBody,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        WebhookSettingsChange change = PanelSettingsProtoMapper.fromUpdateWebhookSettingsRequest(requestBody);
        VersionedSettings<WebhookSettings> updated = webhookSettingsUpdater.updateWebhookSettings(
            server, RequestUtil.requireSessionEmail(request), requestBody.getExpectedVersion(), change);
        return PanelSettingsProtoMapper.toWebhookSettings(updated, webhookSettingsService.lastDeliveryFailure());
    }

    @PostMapping("/webhooks/test")
    @ChangesNoSettings
    public WebhookTestResponse testWebhook(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        boolean success = webhookSettingsService.testWebhook(server);

        if (!success) {
            throw new ValidationException("Failed to send webhook test");
        }
        return PanelSettingsProtoMapper.toWebhookTestResponse("Webhook test sent successfully");
    }

    @GetMapping("/ticket-forms")
    public TicketFormSettingsEnvelope getTicketFormSettings(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toTicketFormSettingsEnvelope(
            ticketFormSettingsService.getTicketFormSettingsState(server));
    }

    @PatchMapping("/ticket-forms")
    public TicketFormSettingsEnvelope patchTicketFormSettings(
        @RequestBody PatchTicketFormSettingsRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        VersionedSettings<TicketFormSettings> updated = ticketFormSettingsService.patchTicketFormSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            PanelSettingsProtoMapper.fromTicketFormSettings(body.getSettings())
        );
        return PanelSettingsProtoMapper.toTicketFormSettingsEnvelope(updated);
    }

    @GetMapping("/quick-responses")
    @RequiresPanelPermission(rule = PanelAccessRule.TICKET_WORKFLOW_ACCESS)
    public QuickResponseSettingsEnvelope getQuickResponses(HttpServletRequest request) {
        Server server = RequestUtil.getRequestServer(request);
        return PanelSettingsProtoMapper.toQuickResponseSettingsEnvelope(
            quickResponseSettingsService.getQuickResponseSettingsState(server));
    }

    @PatchMapping("/quick-responses")
    @RequiresPanelPermission(rule = PanelAccessRule.TICKET_WORKFLOW_ACCESS)
    public QuickResponseSettingsEnvelope patchQuickResponses(
        @RequestBody PatchQuickResponsesRequest body,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        UpdateQuickResponsesRequest quickResponses = new UpdateQuickResponsesRequest(
            PanelSettingsProtoMapper.fromPatchQuickResponsesRequest(body));
        validationRunner.validate(quickResponses);
        VersionedSettings<QuickResponseSettings> updated = quickResponseSettingsService.patchQuickResponseSettings(
            server,
            RequestUtil.requireSessionEmail(request),
            body.getExpectedVersion(),
            quickResponses
        );
        return PanelSettingsProtoMapper.toQuickResponseSettingsEnvelope(updated);
    }

    @PostMapping("/upload-icon")
    @RequiresPanelPermission(rule = PanelAccessRule.SUPER_ADMIN)
    @ChangesNoSettings
    public UploadIconResponse uploadIcon(
        @RequestParam("icon") MultipartFile file,
        @RequestParam("iconType") String iconType,
        HttpServletRequest request
    ) {
        Server server = RequestUtil.getRequestServer(request);
        return UploadIconResponse.newBuilder().setUrl(iconUploadService.uploadIcon(server, file, iconType)).build();
    }
}
