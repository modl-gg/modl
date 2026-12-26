import { readFileSync } from 'node:fs';
import { repositoryFile } from './repository-files.ts';

const FIXTURES = 'libs/voice-format/src/test/resources/gg/modl/voice/format';

export function voiceFixtureLines(name: string): string[] {
  return readFileSync(repositoryFile(`${FIXTURES}/${name}`), 'utf8').split('\n').filter((line) => line.trim() !== '');
}

export function goldenVoiceClip(): Uint8Array<ArrayBuffer> {
  const file = readFileSync(repositoryFile(`${FIXTURES}/golden-v1.modlvoice`));
  const bytes = new Uint8Array(file.byteLength);
  bytes.set(file);
  return bytes;
}
