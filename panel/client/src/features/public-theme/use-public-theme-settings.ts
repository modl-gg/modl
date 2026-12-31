import { create, type MessageInitShape } from '@bufbuild/protobuf';
import { queryOptions, useMutation, useQuery } from '@tanstack/react-query';
import {
  PublicColorScheme,
  PublicCustomCssEnvelopeSchema,
  PublicThemeBackgroundResponseSchema,
  PublicThemeEnvelopeSchema,
  PublicThemeFont,
  PublicThemeRadius,
  UpdatePublicCustomCssRequestSchema,
  UpdatePublicThemeRequestSchema,
  type PublicCustomCssEnvelope,
  type PublicTheme as PublicThemeMessage,
  type PublicThemeEnvelope,
  type PublicThemeSchema,
} from '@proto/modl/v1/settings_pb.ts';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { PUBLIC_SETTINGS_QUERY_KEY } from '@/api/public-queries';
import {
  DEFAULT_PUBLIC_THEME,
  type PublicFontId,
  type PublicRadiusId,
  type PublicSchemeDefault,
  type PublicTheme,
} from '@/features/public-theme/public-theme';
import { settingsVersion } from '@/features/settings/save/settings-envelope';
import { useVersionedSettingsSave, type SettingsWrite, type VersionedSettings } from '@/features/settings/save/versioned-settings';

export const PUBLIC_THEME_PATH = '/v1/panel/settings/public-theme';
export const PUBLIC_CUSTOM_CSS_PATH = '/v1/panel/settings/public-css';
export const PUBLIC_STYLESHEET_PATH = '/v1/public/theme.css';
const PUBLIC_THEME_BACKGROUND_PATH = `${PUBLIC_THEME_PATH}/background`;

const FONTS: readonly (readonly [PublicThemeFont, PublicFontId])[] = [
  [PublicThemeFont.SYSTEM, 'system'],
  [PublicThemeFont.INTER, 'inter'],
  [PublicThemeFont.NUNITO, 'nunito'],
  [PublicThemeFont.LORA, 'lora'],
  [PublicThemeFont.SPACE_GROTESK, 'space-grotesk'],
];

const RADII: readonly (readonly [PublicThemeRadius, PublicRadiusId])[] = [
  [PublicThemeRadius.NONE, 'none'],
  [PublicThemeRadius.SMALL, 'small'],
  [PublicThemeRadius.MEDIUM, 'medium'],
  [PublicThemeRadius.LARGE, 'large'],
];

const SCHEMES: readonly (readonly [PublicColorScheme, PublicSchemeDefault])[] = [
  [PublicColorScheme.SYSTEM, 'system'],
  [PublicColorScheme.LIGHT, 'light'],
  [PublicColorScheme.DARK, 'dark'],
];

function idOf<Wire, Id>(pairs: readonly (readonly [Wire, Id])[], wire: Wire, fallback: Id): Id {
  return pairs.find(([candidate]) => candidate === wire)?.[1] ?? fallback;
}

function wireOf<Wire, Id>(pairs: readonly (readonly [Wire, Id])[], id: Id, fallback: Wire): Wire {
  return pairs.find(([, candidate]) => candidate === id)?.[0] ?? fallback;
}

export function toPublicTheme(theme: PublicThemeMessage | undefined): PublicTheme {
  if (theme === undefined) return DEFAULT_PUBLIC_THEME;
  return {
    primaryColor: theme.primaryColor,
    accentColor: theme.accentColor,
    backgroundColor: theme.backgroundColor,
    backgroundImageUrl: theme.backgroundImageUrl,
    font: idOf(FONTS, theme.font, DEFAULT_PUBLIC_THEME.font),
    radius: idOf(RADII, theme.radius, DEFAULT_PUBLIC_THEME.radius),
    colorScheme: idOf(SCHEMES, theme.colorScheme, DEFAULT_PUBLIC_THEME.colorScheme),
  };
}

function toPublicThemeInit(theme: PublicTheme): MessageInitShape<typeof PublicThemeSchema> {
  return {
    primaryColor: theme.primaryColor,
    accentColor: theme.accentColor,
    backgroundColor: theme.backgroundColor,
    backgroundImageUrl: theme.backgroundImageUrl,
    font: wireOf(FONTS, theme.font, PublicThemeFont.SYSTEM),
    radius: wireOf(RADII, theme.radius, PublicThemeRadius.MEDIUM),
    colorScheme: wireOf(SCHEMES, theme.colorScheme, PublicColorScheme.SYSTEM),
  };
}

function toVersionedTheme(envelope: PublicThemeEnvelope): VersionedSettings<PublicTheme> {
  return { value: toPublicTheme(envelope.data), version: settingsVersion(envelope.meta) };
}

const publicThemeQuery = queryOptions({
  queryKey: [PUBLIC_THEME_PATH],
  queryFn: async () => toVersionedTheme(await protoFetch(PublicThemeEnvelopeSchema, PUBLIC_THEME_PATH)),
  refetchOnWindowFocus: false,
});

export function usePublicThemeSettings() {
  return useQuery(publicThemeQuery);
}

export function useSavePublicTheme() {
  return useVersionedSettingsSave(publicThemeQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<PublicTheme>) =>
    toVersionedTheme(await protoSend(
      'PUT',
      PUBLIC_THEME_PATH,
      UpdatePublicThemeRequestSchema,
      create(UpdatePublicThemeRequestSchema, { expectedVersion: BigInt(expectedVersion), theme: toPublicThemeInit(value) }),
      PublicThemeEnvelopeSchema,
    )), [PUBLIC_SETTINGS_QUERY_KEY]);
}

export function useUploadThemeBackground() {
  return useMutation({
    mutationFn: async (file: File): Promise<string> => {
      const body = new FormData();
      body.append('image', file);
      return (await protoFetch(PublicThemeBackgroundResponseSchema, PUBLIC_THEME_BACKGROUND_PATH, { method: 'POST', body })).url;
    },
  });
}

export interface PublicCustomCss {
  css: string;
  enabled: boolean;
}

export const DEFAULT_PUBLIC_CUSTOM_CSS: PublicCustomCss = { css: '', enabled: true };

function toVersionedCss({ data, meta }: PublicCustomCssEnvelope): VersionedSettings<PublicCustomCss> {
  return { value: data === undefined ? DEFAULT_PUBLIC_CUSTOM_CSS : { css: data.css, enabled: data.enabled }, version: settingsVersion(meta) };
}

const publicCustomCssQuery = queryOptions({
  queryKey: [PUBLIC_CUSTOM_CSS_PATH],
  queryFn: async () => toVersionedCss(await protoFetch(PublicCustomCssEnvelopeSchema, PUBLIC_CUSTOM_CSS_PATH)),
  refetchOnWindowFocus: false,
});

export function usePublicCustomCss() {
  return useQuery(publicCustomCssQuery);
}

export function useSavePublicCustomCss() {
  return useVersionedSettingsSave(publicCustomCssQuery.queryKey, async ({ expectedVersion, value }: SettingsWrite<PublicCustomCss>) =>
    toVersionedCss(await protoSend(
      'PUT',
      PUBLIC_CUSTOM_CSS_PATH,
      UpdatePublicCustomCssRequestSchema,
      create(UpdatePublicCustomCssRequestSchema, { expectedVersion: BigInt(expectedVersion), css: value.css, enabled: value.enabled }),
      PublicCustomCssEnvelopeSchema,
    )), [PUBLIC_SETTINGS_QUERY_KEY]);
}
