import type { ReactNode } from 'react';
import type { TFunction } from 'i18next';
import { useTranslation } from 'react-i18next';
import { useDrop } from 'react-dnd';
import { Plus } from 'lucide-react';
import { Badge } from '@/components/ui/Badge';
import { IconAction } from '@/components/ui/IconAction';
import { ListGroup, ListRow, ListRows } from '@/components/ui/List';
import { PencilSolid, TrashSolid } from '@/components/ui/solid-icons';
import type { ConfirmationRequest } from '@/components/ui/use-confirmation';
import { useDndConnectorRef } from '@/lib/sorting/use-dnd-connector-ref';
import { useFlipList } from '@/lib/browser/use-flip';
import { useSortable, type SortableItem } from '@/lib/sorting/use-sortable';
import { cn } from '@/lib/utils';
import type { LayoutField } from './form-layout';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';

export interface CardField extends LayoutField {
  label: string;
  required: boolean;
}

export interface CardSection {
  id: string;
  title: string;
  description?: string | undefined;
  hideByDefault?: boolean | undefined;
}

export interface FormDragTypes {
  section: string;
  field: string;
}

export interface FieldCardActions<Field extends CardField> {
  dragTypes: FormDragTypes;
  fieldTypeLabel: (field: Field) => ReactNode;
  moveField: (dragIndex: number, hoverIndex: number, sectionId: string) => void;
  moveFieldToSection: (fieldId: string, toSectionId: string, targetIndex?: number) => void;
  onEditField: (field: Field) => void;
  onDeleteField: (field: Field) => void;
}

interface FormFieldRowProps<Field extends CardField> extends FieldCardActions<Field> {
  field: Field;
  index: number;
  count: number;
  sectionId: string;
  sectionTitle?: string | undefined;
  isSettling: () => boolean;
}

export function FormFieldRow<Field extends CardField>({
  field,
  index,
  count,
  sectionId,
  sectionTitle,
  isSettling,
  dragTypes,
  fieldTypeLabel,
  moveField,
  moveFieldToSection,
  onEditField,
  onDeleteField,
}: FormFieldRowProps<Field>) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const sortable = useSortable<HTMLDivElement>({
    type: dragTypes.field,
    id: field.id,
    label: field.label,
    index,
    count,
    group: sectionId,
    groupLabel: sectionTitle,
    disabled: !canModify,
    isSettling,
    onMove: (dragIndex, hoverIndex) => {
      moveField(dragIndex, hoverIndex, sectionId);
    },
    onDropFromOtherGroup: (item) => {
      moveFieldToSection(item.id, sectionId, index);
    },
  });

  return (
    <ListRow
      ref={sortable.ref}
      handle={sortable.handle}
      dragging={sortable.isDragging}
      title={(
        <>
          {field.label}
          {field.required && (
            <>
              <span className="ml-0.5 text-destructive-text" aria-hidden="true">*</span>
              <span className="sr-only">{t('settings.tickets.required')}</span>
            </>
          )}
        </>
      )}
      column={fieldTypeLabel(field)}
      actions={canModify && (
        <>
          <IconAction variant="secondary" icon={PencilSolid} label={t('settings.tickets.editFormField')} onClick={() => { onEditField(field); }} />
          <IconAction variant="secondary" icon={TrashSolid} label={t('settings.tickets.deleteFormFieldTitle')} destructive onClick={() => { onDeleteField(field); }} />
        </>
      )}
    />
  );
}

interface FormFieldDropZoneProps {
  sectionId: string;
  dragType: string;
  moveFieldToSection: (fieldId: string, toSectionId: string) => void;
}

function FormFieldDropZone({ sectionId, dragType, moveFieldToSection }: FormFieldDropZoneProps) {
  const { t } = useTranslation();
  const [{ isOver, canDrop }, drop] = useDrop<SortableItem, unknown, { isOver: boolean; canDrop: boolean }>({
    accept: dragType,
    drop: (item) => {
      moveFieldToSection(item.id, sectionId);
    },
    canDrop: (item) => item.group !== sectionId,
    collect: (monitor) => ({ isOver: monitor.isOver(), canDrop: monitor.canDrop() }),
  });
  const dropRef = useDndConnectorRef<HTMLDivElement>(drop);
  const highlighted = isOver && canDrop;

  if (!canDrop) return null;

  return (
    <div
      ref={dropRef}
      className={cn(
        'flex min-h-10 items-center justify-center rounded-md p-2 text-sm transition-colors',
        highlighted ? 'bg-primary/15 text-primary' : 'bg-field',
      )}
    >
      {highlighted && t('settings.tickets.dropFieldHere')}
    </div>
  );
}

interface FormSectionGroupProps<Field extends CardField, Section extends CardSection> extends FieldCardActions<Field> {
  section: Section;
  index: number;
  count: number;
  fields: Field[];
  isSettling: () => boolean;
  moveSection: (dragIndex: number, hoverIndex: number) => void;
  onEditSection: (section: Section) => void;
  onDeleteSection: (section: Section) => void;
  onAddField: (sectionId: string) => void;
}

export function FormSectionGroup<Field extends CardField, Section extends CardSection>({
  section,
  index,
  count,
  fields,
  isSettling,
  moveSection,
  onEditSection,
  onDeleteSection,
  onAddField,
  ...fieldActions
}: FormSectionGroupProps<Field, Section>) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const fieldList = useFlipList<HTMLDivElement>(fields.map((field) => field.id));
  const sortable = useSortable<HTMLElement>({
    type: fieldActions.dragTypes.section,
    id: section.id,
    label: section.title,
    index,
    count,
    disabled: !canModify,
    isSettling,
    onMove: moveSection,
  });

  return (
    <ListGroup
      ref={sortable.ref}
      handle={sortable.handle}
      dragging={sortable.isDragging}
      title={section.title}
      count={fields.length}
      meta={section.hideByDefault === true && <Badge variant="outline">{t('settings.appealFormEditor.hiddenByDefault')}</Badge>}
      description={section.description}
      actions={canModify && (
        <div className="flex shrink-0 gap-2">
          <IconAction variant="secondary" icon={Plus} label={t('settings.tickets.addField')} onClick={() => { onAddField(section.id); }} />
          <IconAction variant="secondary" icon={PencilSolid} label={t('settings.tickets.editSection')} onClick={() => { onEditSection(section); }} />
          <IconAction variant="secondary" icon={TrashSolid} label={t('settings.tickets.deleteSectionTitle')} destructive onClick={() => { onDeleteSection(section); }} />
        </div>
      )}
    >
      <ListRows ref={fieldList.ref}>
        {fields.map((field, fieldIndex) => (
          <FormFieldRow key={field.id} field={field} index={fieldIndex} count={fields.length} sectionId={section.id} sectionTitle={section.title} isSettling={fieldList.isSettling} {...fieldActions} />
        ))}
        <FormFieldDropZone sectionId={section.id} dragType={fieldActions.dragTypes.field} moveFieldToSection={fieldActions.moveFieldToSection} />
      </ListRows>
    </ListGroup>
  );
}

export interface FormDeletion {
  kind: 'field' | 'section';
  id: string;
  name: string;
}

export function formDeletionRequest(t: TFunction, deletion: FormDeletion): ConfirmationRequest {
  switch (deletion.kind) {
    case 'field':
      return {
        title: t('settings.tickets.deleteFormFieldTitle'),
        description: t('settings.tickets.deleteFormFieldConfirm', { label: deletion.name }),
        action: t('common.delete'),
        destructive: true,
      };
    case 'section':
      return {
        title: t('settings.tickets.deleteSectionTitle'),
        description: t('settings.tickets.deleteSectionConfirm', { title: deletion.name }),
        action: t('common.delete'),
        destructive: true,
      };
  }
}
