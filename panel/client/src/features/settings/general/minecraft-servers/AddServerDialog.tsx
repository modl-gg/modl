import { Plus } from 'lucide-react';
import { useState, type SyntheticEvent } from 'react';
import { useTranslation } from 'react-i18next';

import { Button } from '@/components/ui/Button';
import { SettingsPageActionButton } from '../../layout/SettingsPageFrame';
import { Checkbox } from '@/components/ui/Checkbox';
import {
  Dialog,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
  EditorDialogContent,
} from '@/components/ui/Dialog';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { Notice } from '@/components/ui/Notice';
import { RadioGroup, RadioGroupItem } from '@/components/ui/RadioGroup';
import { useCreateServerKey, type IssuedServerKey, type ServerKeyRole } from '@/features/settings/general/minecraft-servers/server-keys';
import { createKeyErrorKey, IssuedKeyConfiguration } from './IssuedServerKey';

const ROLE_OPTIONS: readonly { role: ServerKeyRole; labelKey: string }[] = [
  { role: 'core', labelKey: 'settings.servers.roleCore' },
  { role: 'behind-proxy', labelKey: 'settings.servers.roleBehindProxy' },
];
const NAME_PATTERN = /^[A-Za-z0-9_.-]{1,64}$/;

interface NewServerFormProps {
  readonly createKey: ReturnType<typeof useCreateServerKey>;
  readonly onIssued: (issued: IssuedServerKey) => void;
}

function NewServerForm({ createKey, onIssued }: NewServerFormProps) {
  const { t } = useTranslation();
  const [name, setName] = useState('');
  const [role, setRole] = useState<ServerKeyRole>('core');
  const [allowProxyCommands, setAllowProxyCommands] = useState(false);

  const selectRole = (selected: string) => {
    const option = ROLE_OPTIONS.find((candidate) => candidate.role === selected);
    if (option) setRole(option.role);
  };

  const submit = (event: SyntheticEvent<HTMLFormElement>) => {
    event.preventDefault();
    createKey.mutate({ name, role, allowProxyCommands }, { onSuccess: onIssued });
  };

  const errorKey = createKeyErrorKey(createKey.error);

  return (
    <form className="space-y-4" onSubmit={submit}>
      <div className="space-y-2">
        <Label htmlFor="server-key-name">{t('settings.servers.nameLabel')}</Label>
        <Input
          id="server-key-name"
          value={name}
          autoComplete="off"
          maxLength={64}
          aria-describedby={role === 'behind-proxy' ? 'server-key-name-hint' : undefined}
          onChange={(event) => { setName(event.target.value); }}
        />
        {role === 'behind-proxy' && (
          <p id="server-key-name-hint" className="text-xs text-muted-foreground">{t('settings.servers.nameHint')}</p>
        )}
      </div>
      <fieldset className="space-y-2">
        <legend className="text-sm font-medium">{t('settings.servers.roleLabel')}</legend>
        <RadioGroup value={role} onValueChange={selectRole}>
          {ROLE_OPTIONS.map((option) => (
            <div key={option.role} className="flex items-center gap-2">
              <RadioGroupItem id={`server-key-role-${option.role}`} value={option.role} />
              <Label htmlFor={`server-key-role-${option.role}`}>{t(option.labelKey)}</Label>
            </div>
          ))}
        </RadioGroup>
      </fieldset>
      {role === 'behind-proxy' && (
        <div className="flex items-start gap-3">
          <Checkbox
            className="mt-0.5"
            id="server-key-proxy-commands"
            checked={allowProxyCommands}
            aria-describedby="server-key-proxy-commands-hint"
            onCheckedChange={(checked) => { setAllowProxyCommands(checked === true); }}
          />
          <div className="space-y-1">
            <Label htmlFor="server-key-proxy-commands">{t('settings.servers.allowProxyCommands')}</Label>
            <p id="server-key-proxy-commands-hint" className="text-xs text-muted-foreground">
              {t('settings.servers.allowProxyCommandsHint')}
            </p>
          </div>
        </div>
      )}
      {createKey.isError && <Notice variant="error" announce>{t(errorKey)}</Notice>}
      <DialogFooter>
        <Button type="submit" disabled={!NAME_PATTERN.test(name) || createKey.isPending}>
          {t('settings.servers.create')}
        </Button>
      </DialogFooter>
    </form>
  );
}

const AddServerDialog = () => {
  const { t } = useTranslation();
  const createKey = useCreateServerKey();
  const [open, setOpen] = useState(false);
  const [issued, setIssued] = useState<IssuedServerKey | null>(null);

  const changeOpen = (next: boolean) => {
    if (createKey.isPending) return;
    setOpen(next);
    if (!next) {
      setIssued(null);
      createKey.reset();
    }
  };

  return (
    <Dialog open={open} onOpenChange={changeOpen}>
      <DialogTrigger asChild>
        <SettingsPageActionButton icon={Plus} label={t('settings.servers.addServer')} />
      </DialogTrigger>
      <EditorDialogContent aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{issued?.name ?? t('settings.servers.addServerTitle')}</DialogTitle>
        </DialogHeader>
        {issued ? <IssuedKeyConfiguration issued={issued} /> : <NewServerForm createKey={createKey} onIssued={setIssued} />}
      </EditorDialogContent>
    </Dialog>
  );
};

export default AddServerDialog;
