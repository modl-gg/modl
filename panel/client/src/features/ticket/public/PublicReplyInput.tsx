import { useTranslation } from 'react-i18next';
import { Textarea } from '@/components/ui/Textarea';
import { MESSAGE_MAX_LENGTH } from '@/features/ticket/ticket-limits';

interface PublicReplyInputProps {
  id: string;
  value: string;
  onChange: (value: string) => void;
}

export function PublicReplyInput({ id, value, onChange }: PublicReplyInputProps) {
  const { t } = useTranslation();
  return (
    <div className="space-y-1">
      <Textarea
        id={id}
        value={value}
        maxLength={MESSAGE_MAX_LENGTH}
        onChange={(event) => { onChange(event.target.value); }}
        className="min-h-[100px]"
      />
      <p className="text-right text-xs text-muted-foreground">
        {t('publicReply.characterCount', { used: value.length, max: MESSAGE_MAX_LENGTH })}
      </p>
    </div>
  );
}
