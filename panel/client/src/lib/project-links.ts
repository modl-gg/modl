import { UPSTREAM_SOURCE_URL } from './upstream.ts';
import { API_PAGE, MIGRATING_PAGE, wikiUrl } from './wiki-links.ts';

export const WIKI_API_URL = wikiUrl(API_PAGE);
export const WIKI_MIGRATING_URL = wikiUrl(MIGRATING_PAGE);
const SOURCE_COMMIT = import.meta.env.VITE_MODL_SOURCE_COMMIT ?? '';
const BUILT_REPOSITORY = import.meta.env.VITE_MODL_SOURCE_REPOSITORY ?? '';
const SOURCE_REPOSITORY = BUILT_REPOSITORY === '' ? UPSTREAM_SOURCE_URL : BUILT_REPOSITORY;
export const RUNNING_SOURCE_URL = SOURCE_COMMIT === '' ? SOURCE_REPOSITORY : `${SOURCE_REPOSITORY}/tree/${SOURCE_COMMIT}`;
