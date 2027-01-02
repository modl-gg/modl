import { join } from "node:path";
import { CACHE_DIR } from "../../lib/paths";
import { requirePinnedFile, type PinnedFile } from "../assets/pinned-file";

export const MUSIC_DIR = join(CACHE_DIR, "video-music");

interface MusicTrack {
  title: string;
  author: string;
  licence: string;
  page: string;
  file: PinnedFile;
}

interface MusicCredit {
  title: string;
  author: string;
  licence: string;
  source: string;
  file: string;
  sha256: string;
}

export const BACKGROUND_MUSIC: MusicTrack = {
  title: "Gymnopedie No. 1 (Erik Satie)",
  author: "Teknopazzo",
  licence: "CC0 1.0 (Wikimedia Commons)",
  page: "https://commons.wikimedia.org/wiki/File:Gymnopedie_No._1..ogg",
  file: {
    url: "https://upload.wikimedia.org/wikipedia/commons/b/b7/Gymnopedie_No._1..ogg",
    sha256: "13e4e03797169392166b9f11d9bf9c421c022b48ad87d9b10bd441ce068502da",
    path: join(MUSIC_DIR, "gymnopedie-1.ogg"),
  },
};

export function musicCredit(track: MusicTrack): MusicCredit {
  return { title: track.title, author: track.author, licence: track.licence, source: track.page, file: track.file.url, sha256: track.file.sha256 };
}

export async function requireMusic(track: MusicTrack): Promise<string> {
  return requirePinnedFile(track.file);
}
