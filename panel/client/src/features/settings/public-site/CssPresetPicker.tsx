import { useTranslation } from 'react-i18next';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { toast } from '@/components/ui/use-toast';
import { CSS_PRESETS, type CssPreset } from './css-presets/css-presets';

interface CssPresetPickerProps {
  css: string;
  onPick: (css: string) => void;
}

export function CssPresetPicker({ css, onPick }: CssPresetPickerProps) {
  const { t } = useTranslation();
  const confirmation = useConfirmation();

  const pick = async (preset: CssPreset) => {
    const confirmed = css.trim() === '' || await confirmation.confirm({
      title: t('settings.customCss.replaceTitle'),
      description: t('settings.customCss.replaceDescription', { preset: t(preset.labelKey) }),
      action: t('settings.customCss.replace'),
      destructive: true,
    });
    if (!confirmed) return;
    try {
      onPick(await preset.load());
    } catch {
      toast({ title: t('settings.customCss.presetLoadFailed'), variant: 'destructive' });
    }
  };

  return (
    <>
      <ul className="grid grid-cols-2 gap-x-4 gap-y-5 lg:grid-cols-4">
        {CSS_PRESETS.map((preset) => (
          <li key={preset.id}>
            <button
              type="button"
              className="group w-full rounded-md text-left focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-4 focus-visible:ring-offset-background"
              onClick={() => { void pick(preset); }}
            >
              <img src={preset.picture} alt="" loading="lazy" width={640} height={420} className="h-auto w-full rounded-md transition-opacity group-hover:opacity-80" />
              <span className="mt-2 block text-sm font-medium">{t(preset.labelKey)}</span>
            </button>
          </li>
        ))}
      </ul>
      {confirmation.dialog}
    </>
  );
}
