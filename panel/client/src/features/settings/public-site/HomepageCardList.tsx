import { createElement, useId, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { EyeOff } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Dialog, DialogFooter, DialogHeader, DialogTitle, EditorDialogContent } from '@/components/ui/Dialog';
import { IconAction } from '@/components/ui/IconAction';
import { Input } from '@/components/ui/Input';
import { Label } from '@/components/ui/Label';
import { ListRow, ListRows } from '@/components/ui/List';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/Select';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import { Textarea } from '@/components/ui/Textarea';
import type { HomepageCardActionType } from '@/features/homepage/homepage-cards';
import type { HomepageCardDraft } from '@/features/homepage/homepage-settings';
import { useKnowledgebaseCategories } from '@/features/knowledgebase/knowledgebase';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useFlipList } from '@/lib/browser/use-flip';
import { useSortable } from '@/lib/sorting/use-sortable';
import { homepageIcon, HOMEPAGE_ICON_NAMES } from '@/features/homepage/homepage-icons';
import { HOMEPAGE_CARD_LIMITS } from '@/features/settings/limits';
import { movedItem } from '@/lib/sorting/move-item';
import { isHomepageCardValid, type EditableHomepageCard } from './homepage-draft';
import { SwitchRow } from '../layout/SettingFields';
import { useSettingsPageCanModify } from '../layout/SettingsPageFrame';

const ITEM_TYPE_HOMEPAGE_CARD = 'homepage-card';
const NEW_CARD_PREFIX = 'new-';

const EMPTY_CARD: HomepageCardDraft = {
  id: '',
  title: '',
  description: '',
  icon: 'BookOpen',
  actionType: 'url',
  actionUrl: '',
  categoryId: '',
  categoryName: '',
  enabled: true,
};

const isHomepageCardActionType = (value: string): value is HomepageCardActionType =>
  value === 'url' || value === 'category_dropdown';

const IconPreview = ({ iconName }: { iconName: string }) =>
  createElement(homepageIcon(iconName), { className: 'h-5 w-5 shrink-0 text-muted-foreground', 'aria-hidden': true });

interface HomepageCardRowProps {
  card: EditableHomepageCard;
  index: number;
  count: number;
  isSettling: () => boolean;
  onMove: (dragIndex: number, hoverIndex: number) => void;
  onEdit: (card: EditableHomepageCard) => void;
  onDelete: (card: EditableHomepageCard) => void;
}

function HomepageCardRow({ card, index, count, isSettling, onMove, onEdit, onDelete }: HomepageCardRowProps) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const edit = () => { onEdit(card); };
  const sortable = useSortable<HTMLDivElement>({
    type: ITEM_TYPE_HOMEPAGE_CARD,
    id: card.key,
    label: card.title,
    index,
    count,
    disabled: !canModify,
    isSettling,
    onMove,
  });

  return (
    <ListRow
      ref={sortable.ref}
      handle={sortable.handle}
      dragging={sortable.isDragging}
      title={(
        <span className="flex items-center gap-3">
          <IconPreview iconName={card.icon} />
          <span className="min-w-0">{card.title}</span>
          {!card.enabled && <EyeOff className="h-4 w-4 shrink-0 text-muted-foreground" role="img" aria-label={t('settings.homepage.hidden')} />}
        </span>
      )}
      onOpen={canModify ? edit : undefined}
      column={card.actionType === 'url' ? card.actionUrl : t('settings.homepage.cardCategorySummary', { name: card.categoryName })}
      actions={canModify && (
        <>
          <IconAction variant="secondary" icon={PencilSolid} label={t('settings.homepage.editCard')} onClick={edit} />
          <IconAction variant="secondary" icon={TrashSolid} label={t('settings.homepage.deleteCardTitle')} destructive onClick={() => { onDelete(card); }} />
        </>
      )}
    />
  );
}

interface HomepageCardDialogProps {
  editing: EditableHomepageCard | null;
  onClose: () => void;
  onSubmit: (card: HomepageCardDraft) => void;
}

function HomepageCardDialog({ editing, onClose, onSubmit }: HomepageCardDialogProps) {
  const { t } = useTranslation();
  const fieldId = useId();
  const { data: categories } = useKnowledgebaseCategories();
  const [form, setForm] = useState<HomepageCardDraft>(editing ?? EMPTY_CARD);
  const valid = isHomepageCardValid(form);

  const submit = () => {
    if (!valid) return;
    const categoryName = categories?.find((category) => category.id === form.categoryId)?.name ?? form.categoryName;
    onSubmit({ ...form, title: form.title.trim(), description: form.description.trim(), actionUrl: form.actionUrl.trim(), categoryName });
  };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <EditorDialogContent className="max-w-2xl" aria-describedby={undefined}>
        <DialogHeader>
          <DialogTitle>{editing === null ? t('settings.homepage.addNewCard') : t('settings.homepage.editCard')}</DialogTitle>
        </DialogHeader>
        <form
          id={`${fieldId}-form`}
          className="space-y-4"
          onSubmit={(event) => {
            event.preventDefault();
            submit();
          }}
        >
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            <div className="space-y-2">
              <Label htmlFor={`${fieldId}-title`}>{t('settings.homepage.cardTitle')}</Label>
              <Input
                id={`${fieldId}-title`}
                placeholder={t('settings.homepage.cardTitlePlaceholder')}
                value={form.title}
                maxLength={HOMEPAGE_CARD_LIMITS.titleLength}
                onChange={(event) => { setForm({ ...form, title: event.target.value }); }}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor={`${fieldId}-icon`}>{t('settings.homepage.icon')}</Label>
              <Select value={form.icon} onValueChange={(icon) => { setForm({ ...form, icon }); }}>
                <SelectTrigger id={`${fieldId}-icon`}>
                  <SelectValue />
                </SelectTrigger>
                <SelectContent className="max-h-48">
                  {HOMEPAGE_ICON_NAMES.map((iconName) => (
                    <SelectItem key={iconName} value={iconName}>
                      <div className="flex items-center gap-2">
                        <IconPreview iconName={iconName} />
                        {iconName}
                      </div>
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>

          <div className="space-y-2">
            <Label htmlFor={`${fieldId}-description`}>{t('settings.homepage.cardDescription')}</Label>
            <Textarea
              id={`${fieldId}-description`}
              placeholder={t('settings.homepage.cardDescriptionPlaceholder')}
              value={form.description}
              maxLength={HOMEPAGE_CARD_LIMITS.descriptionLength}
              onChange={(event) => { setForm({ ...form, description: event.target.value }); }}
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor={`${fieldId}-actionType`}>{t('settings.homepage.actionType')}</Label>
            <Select
              value={form.actionType}
              onValueChange={(value) => {
                if (isHomepageCardActionType(value)) setForm({ ...form, actionType: value });
              }}
            >
              <SelectTrigger id={`${fieldId}-actionType`}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="url">{t('settings.homepage.urlAction')}</SelectItem>
                <SelectItem value="category_dropdown">{t('settings.homepage.categoryDropdown')}</SelectItem>
              </SelectContent>
            </Select>
          </div>

          {form.actionType === 'url' ? (
            <div className="space-y-2">
              <Label htmlFor={`${fieldId}-actionUrl`}>{t('settings.homepage.url')}</Label>
              <Input
                id={`${fieldId}-actionUrl`}
                placeholder={t('settings.homepage.urlPlaceholder')}
                value={form.actionUrl}
                maxLength={HOMEPAGE_CARD_LIMITS.urlLength}
                onChange={(event) => { setForm({ ...form, actionUrl: event.target.value }); }}
              />
            </div>
          ) : (
            <div className="space-y-2">
              <Label htmlFor={`${fieldId}-categoryId`}>{t('settings.homepage.category')}</Label>
              <Select value={form.categoryId} onValueChange={(categoryId) => { setForm({ ...form, categoryId }); }}>
                <SelectTrigger id={`${fieldId}-categoryId`}>
                  <SelectValue placeholder={t('settings.homepage.selectCategory')} />
                </SelectTrigger>
                <SelectContent>
                  {categories?.map((category) => (
                    <SelectItem key={category.id} value={category.id}>{category.name}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          )}

          <SwitchRow
            id={`${fieldId}-enabled`}
            label={t('common.enabled')}
            checked={form.enabled}
            onChange={(enabled) => { setForm({ ...form, enabled }); }}
          />
        </form>
        <DialogFooter>
          <Button type="button" variant="secondary" onClick={onClose}>{t('common.cancel')}</Button>
          <Button type="submit" form={`${fieldId}-form`} disabled={!valid}>
            {editing === null ? t('common.add') : t('common.update')}
          </Button>
        </DialogFooter>
      </EditorDialogContent>
    </Dialog>
  );
}

export type HomepageCardEditorState = { mode: 'closed' } | { mode: 'create' } | { mode: 'edit'; card: EditableHomepageCard };

interface HomepageCardListProps {
  cards: EditableHomepageCard[];
  editor: HomepageCardEditorState;
  onEditorChange: (editor: HomepageCardEditorState) => void;
  onChange: (update: (cards: EditableHomepageCard[]) => EditableHomepageCard[]) => void;
}

export function HomepageCardList({ cards, editor, onEditorChange, onChange }: HomepageCardListProps) {
  const { t } = useTranslation();
  const confirmation = useConfirmation();
  const nextCardIdRef = useRef(0);
  const cardList = useFlipList<HTMLDivElement>(cards.map((card) => card.key));

  const closeEditor = () => { onEditorChange({ mode: 'closed' }); };

  const submit = (card: HomepageCardDraft) => {
    if (editor.mode === 'edit') {
      const { key } = editor.card;
      onChange((current) => current.map((candidate) => (candidate.key === key ? { ...card, id: candidate.id, key } : candidate)));
    } else {
      nextCardIdRef.current += 1;
      const key = `${NEW_CARD_PREFIX}${String(nextCardIdRef.current)}`;
      onChange((current) => (current.length >= HOMEPAGE_CARD_LIMITS.cards ? current : [...current, { ...card, id: '', key }]));
    }
    closeEditor();
  };

  const remove = async (card: EditableHomepageCard) => {
    const confirmed = await confirmation.confirm({
      title: t('settings.homepage.deleteCardTitle'),
      description: t('settings.homepage.removeCardConfirm', { title: card.title }),
      action: t('common.delete'),
      destructive: true,
    });
    if (confirmed) onChange((current) => current.filter((candidate) => candidate.key !== card.key));
  };

  const move = (dragIndex: number, hoverIndex: number) => {
    onChange((current) => movedItem(current, dragIndex, hoverIndex));
  };

  return (
    <>
      {cards.length === 0 ? (
        <p className="py-8 text-center text-sm text-muted-foreground">{t('settings.homepage.noCards')}</p>
      ) : (
        <ListRows ref={cardList.ref}>
          {cards.map((card, index) => (
            <HomepageCardRow
              key={card.key}
              card={card}
              index={index}
              count={cards.length}
              isSettling={cardList.isSettling}
              onMove={move}
              onEdit={(edited) => { onEditorChange({ mode: 'edit', card: edited }); }}
              onDelete={(deleted) => { void remove(deleted); }}
            />
          ))}
        </ListRows>
      )}
      {editor.mode !== 'closed' && (
        <HomepageCardDialog
          editing={editor.mode === 'edit' ? editor.card : null}
          onClose={closeEditor}
          onSubmit={submit}
        />
      )}
      {confirmation.dialog}
    </>
  );
}
