import {
  usePatchOperatorLimits,
  usePatchUploadLimits,
  type OperatorLimitId,
  type OperatorLimitSetting,
  type StorageSettings,
  type VersionedLimits,
} from '@/features/settings/system/operations';
import { usePermissions } from '@/app/session/use-permissions';
import { changedLimitValues, limitDraftsOf, type LimitDrafts } from '../operator-limit-drafts';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { useSettingsDraft } from '../../save/use-settings-draft';

const NO_DRAFTS: LimitDrafts = {};

function uploadLimitsOf(settings: StorageSettings): VersionedLimits {
  return { limits: settings.limits, version: settings.limitsVersion };
}

export interface LimitsDraft {
  limits: ReadonlyMap<OperatorLimitId, OperatorLimitSetting>;
  valueOf: (limit: OperatorLimitSetting) => string;
  update: (id: OperatorLimitId, value: string) => void;
  hasInvalid: (ids: readonly OperatorLimitId[]) => boolean;
}

export function useLimitsDraft(settings: StorageSettings, allLimits: VersionedLimits | undefined): LimitsDraft {
  const { isSuperAdmin } = usePermissions();
  const canModify = useSettingsPageCanModify();
  const patchAll = usePatchOperatorLimits();
  const patchUploads = usePatchUploadLimits();
  const editable = isSuperAdmin ? allLimits : uploadLimitsOf(settings);

  const draft = useSettingsDraft({
    snapshot: canModify ? editable : undefined,
    fallback: NO_DRAFTS,
    valueOf: (snapshot) => limitDraftsOf(snapshot.limits),
    isValid: (drafts) => changedLimitValues(drafts, editable?.limits ?? []) !== null,
    save: async (drafts, base) => {
      const values = changedLimitValues(drafts, base.limits);
      if (values === null) return null;
      const changes = { expectedVersion: base.version, values };
      return isSuperAdmin ? patchAll.mutateAsync(changes) : uploadLimitsOf(await patchUploads.mutateAsync(changes));
    },
  });

  const limits = new Map([...(allLimits?.limits ?? []), ...(editable?.limits ?? [])].map((limit) => [limit.id, limit]));
  return {
    limits,
    valueOf: (limit) => (limit.managed ? String(limit.value) : draft.value[limit.id] ?? String(limit.value)),
    update: (id, value) => { draft.update((current) => ({ ...current, [id]: value })); },
    hasInvalid: (ids) => changedLimitValues(draft.value, ids.flatMap((id) => limits.get(id) ?? [])) === null,
  };
}
