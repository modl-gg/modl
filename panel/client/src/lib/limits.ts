import { CreateArticleRequestSchema, CreateCategoryRequestSchema } from '@proto/modl/v1/knowledgebase_pb.ts';
import {
  SubmitReplayLabelsRequest_ReplayLabel_CheatDetailSchema,
  SubmitReplayLabelsRequest_ReplayLabelSchema,
  SubmitReplayLabelsRequestSchema,
} from '@proto/modl/v1/replay_panel_pb.ts';
import {
  HomepageCardDraftSchema,
  HomepageCardsUpdateSchema,
  LabelSchema,
  PatchGeneralSettingsRequestSchema,
  PatchTicketLabelSettingsRequestSchema,
  PunishmentTypeRequestSchema,
  UpdateWebhookSettingsRequestSchema,
  WebhookEmbedFieldRequestSchema,
  WebhookEmbedTemplateRequestSchema,
} from '@proto/modl/v1/settings_pb.ts';
import { RoleRequestSchema } from '@proto/modl/v1/staff_panel_pb.ts';
import { AddNoteRequestSchema, CreateTicketRequestSchema } from '@proto/modl/v1/ticket_panel_pb.ts';
import { RenameWebAuthnCredentialRequestSchema } from '@proto/modl/v1/webauthn_pb.ts';
import { inclusiveRangeOf, maxItemsOf, maxLengthOf } from './proto-bounds.ts';

export const REPLAY_LABEL_LIMITS = {
  players: maxItemsOf(SubmitReplayLabelsRequestSchema.field.players),
  notesLength: maxLengthOf(SubmitReplayLabelsRequest_ReplayLabelSchema.field.notes),
  confidence: inclusiveRangeOf(SubmitReplayLabelsRequest_ReplayLabelSchema.field.confidence),
  rangesPerCheat: maxItemsOf(SubmitReplayLabelsRequest_ReplayLabel_CheatDetailSchema.field.timeRanges),
} as const;

export const TICKET_LABEL_LIMITS = {
  labels: maxItemsOf(PatchTicketLabelSettingsRequestSchema.field.labels),
  nameLength: maxLengthOf(LabelSchema.field.name),
  descriptionLength: maxLengthOf(LabelSchema.field.description),
} as const;

export const WEBHOOK_LIMITS = {
  urlLength: maxLengthOf(UpdateWebhookSettingsRequestSchema.field.discordWebhookUrl),
  botNameLength: maxLengthOf(UpdateWebhookSettingsRequestSchema.field.botName),
  avatarUrlLength: maxLengthOf(UpdateWebhookSettingsRequestSchema.field.avatarUrl),
  embedTitleLength: maxLengthOf(WebhookEmbedTemplateRequestSchema.field.title),
  embedDescriptionLength: maxLengthOf(WebhookEmbedTemplateRequestSchema.field.description),
  embedFields: maxItemsOf(WebhookEmbedTemplateRequestSchema.field.fields),
  fieldNameLength: maxLengthOf(WebhookEmbedFieldRequestSchema.field.name),
  fieldValueLength: maxLengthOf(WebhookEmbedFieldRequestSchema.field.value),
} as const;

export const ROLE_LIMITS = {
  nameLength: maxLengthOf(RoleRequestSchema.field.name),
  descriptionLength: maxLengthOf(RoleRequestSchema.field.description),
} as const;

export const KNOWLEDGEBASE_LIMITS = {
  categoryNameLength: maxLengthOf(CreateCategoryRequestSchema.field.name),
  categoryDescriptionLength: maxLengthOf(CreateCategoryRequestSchema.field.description),
  articleTitleLength: maxLengthOf(CreateArticleRequestSchema.field.title),
  articleContentLength: maxLengthOf(CreateArticleRequestSchema.field.content),
} as const;

export const PUNISHMENT_TYPE_LIMITS = {
  nameLength: maxLengthOf(PunishmentTypeRequestSchema.field.name),
  staffDescriptionLength: maxLengthOf(PunishmentTypeRequestSchema.field.staffDescription),
  playerDescriptionLength: maxLengthOf(PunishmentTypeRequestSchema.field.playerDescription),
} as const;

export const HOMEPAGE_CARD_LIMITS = {
  cards: maxItemsOf(HomepageCardsUpdateSchema.field.cards),
  titleLength: maxLengthOf(HomepageCardDraftSchema.field.title),
  descriptionLength: maxLengthOf(HomepageCardDraftSchema.field.description),
  urlLength: maxLengthOf(HomepageCardDraftSchema.field.actionUrl),
} as const;

export const HOMEPAGE_TEXT_LIMITS = {
  taglineLength: 160,
  serverAddressLength: 255,
  footerLinks: 8,
  footerLinkLabelLength: 48,
  footerLinkUrlLength: 2048,
} as const;

export const SERVER_NAME_MAX_LENGTH = maxLengthOf(PatchGeneralSettingsRequestSchema.field.serverDisplayName);

export const NOTE_TEXT_MAX_LENGTH = maxLengthOf(AddNoteRequestSchema.field.text);

export const CREATOR_NAME_MAX_LENGTH = maxLengthOf(CreateTicketRequestSchema.field.creatorName);

export const PASSKEY_NAME_MAX_LENGTH = maxLengthOf(RenameWebAuthnCredentialRequestSchema.field.name);
