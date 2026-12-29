import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { create } from '@bufbuild/protobuf';
import {
  MailSettingsResponseSchema,
  MailSource,
  MailTestOutcome,
  TestMailRequestSchema,
  TestMailResponseSchema,
  UpdateMailSettingsRequestSchema,
  type MailSettingsResponse,
} from '@proto/modl/v1/settings_pb.ts';
import { apiErrorCode, ApiHttpError, serverErrorMessage } from '@/api/http-error';
import { protoFetch, protoSend } from '@/api/proto-fetch';
import { PUBLIC_SETTINGS_QUERY_KEY } from '@/api/public-queries';
import type { QueryGate } from '@/api/query-gate';

const MAIL_SETTINGS_PATH = '/v1/panel/settings/mail';
const MAIL_SETTINGS_QUERY_KEY = [MAIL_SETTINGS_PATH] as const;

export type MailSourceId = 'none' | 'config' | 'panel';

export interface MailServerSettings {
  host: string;
  port: number;
  username: string;
  from: string;
  starttls: boolean;
}

export interface MailSettingsState {
  source: MailSourceId;
  settings: MailServerSettings | null;
  passwordSet: boolean;
}

export interface MailCredentials {
  settings: MailServerSettings;
  password?: string;
}

export type MailFailureReason = 'connect-failed' | 'tls-failed' | 'auth-failed' | 'rejected' | 'timed-out';

export type MailTestOutcomeId = 'delivered' | MailFailureReason;

export interface MailTestResult {
  outcome: MailTestOutcomeId;
  detail: string;
  recipient: string;
}

export type MailSaveFailure =
  | { kind: 'refused'; reason: MailFailureReason; detail: string }
  | { kind: 'managed-by-config' }
  | { kind: 'password-required' }
  | { kind: 'failed' };

const MAIL_SOURCES: ReadonlyMap<MailSource, MailSourceId> = new Map<MailSource, MailSourceId>([
  [MailSource.UNSPECIFIED, 'none'],
  [MailSource.NONE, 'none'],
  [MailSource.CONFIG, 'config'],
  [MailSource.PANEL, 'panel'],
]);

const MAIL_TEST_OUTCOMES: ReadonlyMap<MailTestOutcome, MailTestOutcomeId> = new Map<MailTestOutcome, MailTestOutcomeId>([
  [MailTestOutcome.UNSPECIFIED, 'rejected'],
  [MailTestOutcome.DELIVERED, 'delivered'],
  [MailTestOutcome.CONNECT_FAILED, 'connect-failed'],
  [MailTestOutcome.TLS_FAILED, 'tls-failed'],
  [MailTestOutcome.AUTH_FAILED, 'auth-failed'],
  [MailTestOutcome.REJECTED, 'rejected'],
  [MailTestOutcome.TIMED_OUT, 'timed-out'],
]);

const MAIL_FAILURE_CODES: ReadonlyMap<string, MailFailureReason> = new Map<string, MailFailureReason>([
  ['MAIL_CONNECT_FAILED', 'connect-failed'],
  ['MAIL_TLS_FAILED', 'tls-failed'],
  ['MAIL_AUTH_FAILED', 'auth-failed'],
  ['MAIL_REJECTED', 'rejected'],
  ['MAIL_TIMED_OUT', 'timed-out'],
]);

function toMailSettingsState(response: MailSettingsResponse): MailSettingsState {
  const settings = response.settings;
  return {
    source: MAIL_SOURCES.get(response.source) ?? 'none',
    settings: settings
      ? { host: settings.host, port: settings.port, username: settings.username, from: settings.from, starttls: settings.starttls }
      : null,
    passwordSet: response.passwordSet,
  };
}

export function classifyMailSaveFailure(error: unknown): MailSaveFailure {
  const code = apiErrorCode(error);
  if (code === 'MAIL_MANAGED_BY_CONFIG') return { kind: 'managed-by-config' };
  if (code === 'MAIL_PASSWORD_REQUIRED') return { kind: 'password-required' };
  const reason = MAIL_FAILURE_CODES.get(code ?? '');
  if (!reason || !(error instanceof ApiHttpError)) return { kind: 'failed' };
  return { kind: 'refused', reason, detail: serverErrorMessage(error) ?? '' };
}

export function useMailSettings({ enabled = true }: QueryGate = {}) {
  return useQuery({
    queryKey: MAIL_SETTINGS_QUERY_KEY,
    enabled,
    queryFn: async () => toMailSettingsState(await protoFetch(MailSettingsResponseSchema, MAIL_SETTINGS_PATH)),
    staleTime: 60_000,
    refetchOnWindowFocus: false,
  });
}

function useMailSettingsMutation<Input>(send: (input: Input) => Promise<MailSettingsResponse>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (input: Input) => toMailSettingsState(await send(input)),
    onSuccess: (state) => {
      queryClient.setQueryData(MAIL_SETTINGS_QUERY_KEY, state);
      void queryClient.invalidateQueries({ queryKey: PUBLIC_SETTINGS_QUERY_KEY });
    },
    onError: (error) => {
      if (classifyMailSaveFailure(error).kind === 'managed-by-config') {
        void queryClient.invalidateQueries({ queryKey: MAIL_SETTINGS_QUERY_KEY });
      }
    },
  });
}

export function useSaveMailSettings() {
  return useMailSettingsMutation(async ({ settings, password }: MailCredentials) => protoSend(
    'PUT',
    MAIL_SETTINGS_PATH,
    UpdateMailSettingsRequestSchema,
    create(UpdateMailSettingsRequestSchema, { settings, password }),
    MailSettingsResponseSchema,
  ));
}

export function useRemoveMailSettings() {
  return useMailSettingsMutation(async () => protoFetch(MailSettingsResponseSchema, MAIL_SETTINGS_PATH, { method: 'DELETE' }));
}

export function useSendTestMail() {
  return useMutation({
    mutationFn: async (credentials: MailCredentials | null): Promise<MailTestResult> => {
      const result = await protoSend(
        'POST',
        `${MAIL_SETTINGS_PATH}/test`,
        TestMailRequestSchema,
        create(TestMailRequestSchema, credentials ?? {}),
        TestMailResponseSchema,
      );
      return { outcome: MAIL_TEST_OUTCOMES.get(result.outcome) ?? 'rejected', detail: result.detail, recipient: result.recipient };
    },
  });
}
