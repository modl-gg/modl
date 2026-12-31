import list from './list.webp';
import minecraft from './minecraft.webp';
import split from './split.webp';
import tiles from './tiles.webp';

export interface CssPreset {
  id: string;
  labelKey: string;
  picture: string;
  load: () => Promise<string>;
}

export const CSS_PRESETS: readonly CssPreset[] = [
  { id: 'split', labelKey: 'settings.customCss.presets.split', picture: split, load: async () => (await import('./split.css?raw')).default },
  { id: 'tiles', labelKey: 'settings.customCss.presets.tiles', picture: tiles, load: async () => (await import('./tiles.css?raw')).default },
  { id: 'list', labelKey: 'settings.customCss.presets.list', picture: list, load: async () => (await import('./list.css?raw')).default },
  { id: 'minecraft', labelKey: 'settings.customCss.presets.minecraft', picture: minecraft, load: async () => (await import('./minecraft.css?raw')).default },
];
