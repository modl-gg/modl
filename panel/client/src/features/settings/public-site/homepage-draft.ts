import { keyByContent } from '@/lib/stable-keys';
import type { FooterLink, HomepageCardDraft, HomepageSettings } from '@/features/homepage/homepage-settings';
import type { VersionedSettings } from '@/features/settings/save/versioned-settings';
import { HOMEPAGE_CARD_LIMITS, HOMEPAGE_TEXT_LIMITS } from '@/features/settings/limits';
import { absoluteWebHref, safeExternalHref } from '@/lib/utils';

const SAVED_LINK_PREFIX = 'saved-';

export interface EditableFooterLink extends FooterLink {
  id: string;
}

export interface EditableHomepageCard extends HomepageCardDraft {
  key: string;
}

export interface HomepageDraft extends Omit<HomepageSettings, 'footerLinks' | 'cards'> {
  footerLinks: EditableFooterLink[];
  cards: EditableHomepageCard[];
}

export function editableFooterLinks(links: readonly FooterLink[]): EditableFooterLink[] {
  return keyByContent(links, ({ kind, label, url }) => JSON.stringify([kind, label, url]))
    .map(({ key, item }) => ({ id: `${SAVED_LINK_PREFIX}${key}`, ...item }));
}

function savedFooterLinks(links: readonly EditableFooterLink[]): FooterLink[] {
  return links.map(({ label, url, kind }) => ({ label, url, kind }));
}

export function isFooterLinkValid(link: FooterLink): boolean {
  const label = link.label.trim();
  return label !== ''
    && label.length <= HOMEPAGE_TEXT_LIMITS.footerLinkLabelLength
    && link.url.trim().length <= HOMEPAGE_TEXT_LIMITS.footerLinkUrlLength
    && absoluteWebHref(link.url) !== undefined;
}

function editableHomepageCards(cards: readonly HomepageCardDraft[]): EditableHomepageCard[] {
  return cards.map((card) => ({ key: card.id, ...card }));
}

function savedHomepageCards(cards: readonly EditableHomepageCard[]): HomepageCardDraft[] {
  return cards.map((card) => ({
    id: card.id,
    title: card.title,
    description: card.description,
    icon: card.icon,
    actionType: card.actionType,
    actionUrl: card.actionUrl,
    categoryId: card.categoryId,
    categoryName: card.categoryName,
    enabled: card.enabled,
  }));
}

export function isHomepageCardValid(card: HomepageCardDraft): boolean {
  const title = card.title.trim();
  if (title === '' || title.length > HOMEPAGE_CARD_LIMITS.titleLength || card.description.length > HOMEPAGE_CARD_LIMITS.descriptionLength) {
    return false;
  }
  if (card.actionType === 'url') {
    return card.actionUrl.trim().length <= HOMEPAGE_CARD_LIMITS.urlLength && safeExternalHref(card.actionUrl) !== undefined;
  }
  return card.categoryId !== '';
}

export function homepageDraftOf(settings: VersionedSettings<HomepageSettings>): VersionedSettings<HomepageDraft> {
  return {
    version: settings.version,
    value: {
      ...settings.value,
      footerLinks: editableFooterLinks(settings.value.footerLinks),
      cards: editableHomepageCards(settings.value.cards),
    },
  };
}

export function homepageSettingsOf(draft: HomepageDraft): HomepageSettings {
  return { ...draft, footerLinks: savedFooterLinks(draft.footerLinks), cards: savedHomepageCards(draft.cards) };
}

export function isHomepageDraftValid(draft: HomepageDraft): boolean {
  return draft.tagline.trim().length <= HOMEPAGE_TEXT_LIMITS.taglineLength
    && draft.serverAddress.length <= HOMEPAGE_TEXT_LIMITS.serverAddressLength
    && draft.footerLinks.length <= HOMEPAGE_TEXT_LIMITS.footerLinks
    && draft.footerLinks.every(isFooterLinkValid)
    && draft.cards.length <= HOMEPAGE_CARD_LIMITS.cards
    && draft.cards.every(isHomepageCardValid);
}
