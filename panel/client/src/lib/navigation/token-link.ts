import { pathWithoutSearchParam, readSearchParam } from './search-param.ts';

const TOKEN_PARAM = 'token';

interface LinkAddress {
  readonly pathname: string;
  readonly search: string;
  readonly hash: string;
}

export interface TokenLink {
  readonly tokenIn: (address: LinkAddress) => string;
  readonly withoutToken: (address: LinkAddress) => string;
}

function fragmentToken(hash: string): string {
  return readSearchParam(hash.replace(/^#/, ''), TOKEN_PARAM);
}

export const FRAGMENT_LINK: TokenLink = {
  tokenIn: ({ hash }) => fragmentToken(hash),
  withoutToken: ({ pathname, search }) => `${pathname}${search}`,
};

export const INVITATION_LINK: TokenLink = {
  tokenIn: ({ hash, search }) => fragmentToken(hash) || readSearchParam(search, TOKEN_PARAM),
  withoutToken: ({ pathname, search }) => pathWithoutSearchParam(pathname, search, TOKEN_PARAM),
};
