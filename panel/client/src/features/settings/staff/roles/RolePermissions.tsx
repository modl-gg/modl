import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { PUNISHMENT_APPLY_PREFIX } from '@/app/session/permissions';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Input';
import { ListGroup, ListRows } from '@/components/ui/List';
import type { StaffPermission, StaffPermissionCategory } from '@/features/settings/staff/members/staff';
import { sameValue } from '@/features/settings/save/settings-save-model';
import { SwitchRow } from '../../layout/SettingFields';
import { permissionText } from './permission-labels';
import type { CatalogCategory, RoleCatalog } from './role-catalog';
import { categoryGrant, permissionBranches, toggledCategory, toggledPermission } from './role-permissions';

interface RolePermissionsProps {
  catalog: RoleCatalog<StaffPermissionCategory, StaffPermission>;
  held: readonly string[];
  canGrant: (permissionId: string) => boolean;
  onChange: (update: (held: readonly string[]) => string[]) => void;
}

interface PermissionGroupProps extends RolePermissionsProps {
  entry: CatalogCategory<StaffPermissionCategory, StaffPermission>;
  matches: (permission: StaffPermission) => boolean;
  searching: boolean;
}

function PermissionGroup({ entry: { category, permissions }, matches, searching, catalog: { grants }, held, canGrant, onChange }: PermissionGroupProps) {
  const { t } = useTranslation();
  const id = useId();
  const branches = permissionBranches(permissions, matches);
  if (branches.length === 0) return null;

  const title = t(`settings.roles.category.${category}`);
  const toggleAll = categoryGrant(permissions, held, grants, canGrant) === 'all' ? t('settings.roles.turnAllOff') : t('settings.roles.turnAllOn');
  const canToggleAll = !sameValue(toggledCategory(permissions, held, grants, canGrant).toSorted(), held.toSorted());

  const permissionRow = (permission: StaffPermission, impliedBy: StaffPermission | null) => {
    const text = permissionText(permission, t);
    const description = permission.id.startsWith(PUNISHMENT_APPLY_PREFIX) ? undefined : text.description;
    return (
      <div role="listitem" className="grid min-h-11 items-center">
        <SwitchRow
          id={`${id}-${permission.id}`}
          label={text.name}
          hint={impliedBy === null ? description : t('settings.needs.includedIn', { name: permissionText(impliedBy, t).name })}
          checked={impliedBy !== null || held.includes(permission.id)}
          disabled={impliedBy !== null || !canGrant(permission.id)}
          onChange={() => { onChange((current) => toggledPermission(permission.id, current)); }}
        />
      </div>
    );
  };

  return (
    <ListGroup
      title={title}
      actions={!searching && (
        <Button
          variant="ghost"
          size="sm"
          className="-mr-3"
          aria-label={`${toggleAll}: ${title}`}
          disabled={!canToggleAll}
          onClick={() => { onChange((current) => toggledCategory(permissions, current, grants, canGrant)); }}
        >
          {toggleAll}
        </Button>
      )}
    >
      <ListRows>
        {branches.map(({ parent, children }) => (
          <div key={parent.id} className="divide-y">
            {permissionRow(parent, null)}
            {children.map((child) => <div key={child.id} className="pl-6">{permissionRow(child, held.includes(parent.id) ? parent : null)}</div>)}
          </div>
        ))}
      </ListRows>
    </ListGroup>
  );
}

export function RolePermissions(props: RolePermissionsProps) {
  const { t } = useTranslation();
  const [search, setSearch] = useState('');
  const query = search.trim().toLowerCase();
  const matches = (permission: StaffPermission) => {
    const { name, description } = permissionText(permission, t);
    return name.toLowerCase().includes(query) || description.toLowerCase().includes(query);
  };
  const limited = props.catalog.categories.some(({ permissions }) => permissions.some(({ id }) => !props.canGrant(id)));
  const found = props.catalog.categories.filter(({ permissions }) => permissions.some(matches));

  return (
    <div className="space-y-9">
      <Input
        type="search"
        value={search}
        aria-label={t('settings.roles.searchPermissions')}
        placeholder={t('settings.roles.searchPermissions')}
        onChange={(event) => { setSearch(event.target.value); }}
      />
      {limited && <p className="text-label text-muted-foreground">{t('settings.needs.ownPermission')}</p>}
      {found.length === 0 && <p className="text-sm text-muted-foreground">{t('common.noResults')}</p>}
      {found.map((entry) => <PermissionGroup key={entry.category} entry={entry} matches={matches} searching={query !== ''} {...props} />)}
    </div>
  );
}
