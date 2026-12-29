import { create, type MessageInitShape } from '@bufbuild/protobuf';
import { queryOptions, useQuery } from '@tanstack/react-query';
import {
  HomepageCardActionType as WireCardActionType,
  HomepageFooterLinkKind,
  HomepageSettingsEnvelopeSchema,
  PublicHomepageResponseSchema,
  UpdateHomepageSettingsRequestSchema,
  type HomepageCardDraft as HomepageCardDraftMessage,
  type HomepageFooterLink as HomepageFooterLinkMessage,
  type HomepageSettingsEnvelope,
  type HomepageCardDraftSchema,
  type HomepageSettingsSchema,
} from '@proto/modl/v1/settings_pb.ts';
import { optionalField } from '@/lib/defined-fields';
import { PUBLIC_SETTINGS_QUERY_KEY } from '@/api/public-queries';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { RATE_LIMIT_AWARE_RETRY } from '@/api/query-retry';
import type { HomepageCardActionType } from './homepage-cards';
import {
  PANEL_HOMEPAGE_SETTINGS_PATH,
  PANEL_HOMEPAGE_SETTINGS_QUERY_KEY,
  PUBLIC_HOMEPAGE_PATH,
  PUBLIC_HOMEPAGE_QUERY_KEY,
  PUBLIC_HOMEPAGE_QUERY_KEYS,
} from './homepage-query-keys';
import { settingsVersion } from '@/features/settings/save/settings-envelope';
import { useVersionedSettingsSave, type SettingsWrite, type VersionedSettings } from '@/features/settings/save/versioned-settings';

export const FOOTER_LINK_KINDS = ['discord', 'store', 'website', 'vote', 'other'] as const;

export type FooterLinkKind = (typeof FOOTER_LINK_KINDS)[number];

export interface FooterLink {
  label: string;
  url: string;
  kind: FooterLinkKind;
}

export interface HomepageCardDraft {
  id: string;
  title: string;
  description: string;
  icon: string;
  actionType: HomepageCardActionType;
  actionUrl: string;
  categoryId: string;
  categoryName: string;
  enabled: boolean;
}

export interface HomepageSettings {
  enabled: boolean;
  tagline: string;
  serverAddress: string;
  showPlayerCount: boolean;
  footerLinks: FooterLink[];
  cards: HomepageCardDraft[];
}

export interface PublicHomepage {
  tagline: string;
  serverAddress: string;
  onlinePlayers?: number;
  footerLinks: FooterLink[];
}

export const DEFAULT_HOMEPAGE_SETTINGS: HomepageSettings = {
  enabled: true,
  tagline: '',
  serverAddress: '',
  showPlayerCount: false,
  footerLinks: [],
  cards: [],
};

const PLAYER_COUNT_REFRESH_MS = 30_000;

const KINDS: readonly (readonly [HomepageFooterLinkKind, FooterLinkKind])[] = [
  [HomepageFooterLinkKind.DISCORD, 'discord'],
  [HomepageFooterLinkKind.STORE, 'store'],
  [HomepageFooterLinkKind.WEBSITE, 'website'],
  [HomepageFooterLinkKind.VOTE, 'vote'],
  [HomepageFooterLinkKind.OTHER, 'other'],
];

function kindOf(wire: HomepageFooterLinkKind): FooterLinkKind {
  return KINDS.find(([candidate]) => candidate === wire)?.[1] ?? 'other';
}

function wireKindOf(kind: FooterLinkKind): HomepageFooterLinkKind {
  return KINDS.find(([, candidate]) => candidate === kind)?.[0] ?? HomepageFooterLinkKind.OTHER;
}

function toFooterLink(link: HomepageFooterLinkMessage): FooterLink {
  return { label: link.label, url: link.url, kind: kindOf(link.kind) };
}

function toCardDraft(card: HomepageCardDraftMessage): HomepageCardDraft {
  return {
    id: card.id,
    title: card.title,
    description: card.description,
    icon: card.icon,
    actionType: card.actionType === WireCardActionType.CATEGORY ? 'category_dropdown' : 'url',
    actionUrl: card.actionUrl,
    categoryId: card.categoryId,
    categoryName: card.categoryName,
    enabled: card.enabled,
  };
}

function toCardDraftInit(card: HomepageCardDraft): MessageInitShape<typeof HomepageCardDraftSchema> {
  return {
    id: card.id,
    title: card.title,
    description: card.description,
    icon: card.icon,
    actionType: card.actionType === 'category_dropdown' ? WireCardActionType.CATEGORY : WireCardActionType.LINK,
    actionUrl: card.actionType === 'url' ? card.actionUrl : '',
    categoryId: card.actionType === 'category_dropdown' ? card.categoryId : '',
    enabled: card.enabled,
  };
}

function toHomepageSettings({ cards, data }: HomepageSettingsEnvelope): HomepageSettings {
  if (data === undefined) return DEFAULT_HOMEPAGE_SETTINGS;
  return {
    enabled: data.enabled ?? DEFAULT_HOMEPAGE_SETTINGS.enabled,
    tagline: data.tagline,
    serverAddress: data.serverAddress,
    showPlayerCount: data.showPlayerCount,
    footerLinks: data.footerLinks.map(toFooterLink),
    cards: cards.map(toCardDraft),
  };
}

function toVersionedHomepageSettings(envelope: HomepageSettingsEnvelope): VersionedSettings<HomepageSettings> {
  return { value: toHomepageSettings(envelope), version: settingsVersion(envelope.meta) };
}

function toHomepageSettingsInit(settings: HomepageSettings): MessageInitShape<typeof HomepageSettingsSchema> {
  return {
    enabled: settings.enabled,
    tagline: settings.tagline,
    serverAddress: settings.serverAddress,
    showPlayerCount: settings.showPlayerCount,
    footerLinks: settings.footerLinks.map((link) => ({ label: link.label, url: link.url, kind: wireKindOf(link.kind) })),
  };
}

const homepageSettingsQuery = queryOptions({
  queryKey: PANEL_HOMEPAGE_SETTINGS_QUERY_KEY,
  queryFn: async () => toVersionedHomepageSettings(await protoFetch(HomepageSettingsEnvelopeSchema, PANEL_HOMEPAGE_SETTINGS_PATH)),
  refetchOnWindowFocus: false,
});

export function useHomepageSettings() {
  return useQuery(homepageSettingsQuery);
}

export function useSaveHomepageSettings() {
  return useVersionedSettingsSave(homepageSettingsQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<HomepageSettings>) =>
    toVersionedHomepageSettings(await protoSend(
      'PUT',
      PANEL_HOMEPAGE_SETTINGS_PATH,
      UpdateHomepageSettingsRequestSchema,
      create(UpdateHomepageSettingsRequestSchema, {
        expectedVersion: BigInt(expectedVersion),
        settings: toHomepageSettingsInit(value),
        cardsUpdate: { cards: value.cards.map(toCardDraftInit) },
      }),
      HomepageSettingsEnvelopeSchema,
    )), [...PUBLIC_HOMEPAGE_QUERY_KEYS, PUBLIC_SETTINGS_QUERY_KEY]);
}

export function usePublicHomepage() {
  return useQuery({
    queryKey: PUBLIC_HOMEPAGE_QUERY_KEY,
    queryFn: async (): Promise<PublicHomepage> => {
      const response = await protoFetch(PublicHomepageResponseSchema, PUBLIC_HOMEPAGE_PATH);
      return {
        tagline: response.tagline,
        serverAddress: response.serverAddress,
        ...optionalField('onlinePlayers', response.onlinePlayers),
        footerLinks: response.footerLinks.map(toFooterLink),
      };
    },
    staleTime: PLAYER_COUNT_REFRESH_MS,
    refetchInterval: (query) => (query.state.data?.onlinePlayers === undefined ? false : PLAYER_COUNT_REFRESH_MS),
    ...RATE_LIMIT_AWARE_RETRY,
  });
}
