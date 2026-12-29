import { useState } from 'react';
import { Plus } from 'lucide-react';
import { useTranslation } from 'react-i18next';
import { IconAction } from '@/components/ui/IconAction';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useFlipList } from '@/lib/browser/use-flip';
import type { FormFieldType } from '@/features/form/form-field-editing';
import { cn } from '@/lib/utils';
import type { FormFieldShape, FormSection } from '@/features/form/forms';
import FormFieldDialog, { formFieldTypeLabelKey, type FormFieldDialogKind } from './FormFieldDialog';
import {
  FormFieldCard,
  FormSectionCard,
  formDeletionRequest,
  type FieldCardActions,
  type FormDeletion,
  type FormDragTypes,
} from './FormLayoutCards';
import FormSectionDialog from './FormSectionDialog';
import { useSettingsPageCanModify } from '../../layout/SettingsPageFrame';
import { SettingsDndProvider } from '../../save/SettingsDndProvider';
import {
  UNSECTIONED,
  moveFieldInSection,
  moveFieldToSection,
  moveSection,
  removeField,
  removeSection,
  sectionFields,
  sortedSections,
  upsertField,
  upsertSection,
  type FormLayout,
} from './form-layout';

interface FieldEditorState<Type extends FormFieldType> {
  field: FormFieldShape<Type> | null;
  sectionId: string;
}

interface SectionEditorState {
  section: FormSection | null;
}

interface FormStructureEditorProps<Type extends FormFieldType, Form extends FormLayout<FormFieldShape<Type>, FormSection>> {
  kind: FormFieldDialogKind;
  form: Form;
  fieldTypes: readonly Type[];
  defaultType: Type;
  dragTypes: FormDragTypes;
  headingLevel: 3 | 4;
  addSectionLabel: string;
  heading?: string;
  emptyText: string;
  inert?: boolean;
  onChange: (update: (form: Form) => Form) => void;
}

export default function FormStructureEditor<Type extends FormFieldType, Form extends FormLayout<FormFieldShape<Type>, FormSection>>({
  kind,
  form,
  fieldTypes,
  defaultType,
  dragTypes,
  headingLevel,
  addSectionLabel,
  heading,
  emptyText,
  inert = false,
  onChange,
}: FormStructureEditorProps<Type, Form>) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const [fieldEditor, setFieldEditor] = useState<FieldEditorState<Type> | null>(null);
  const [sectionEditor, setSectionEditor] = useState<SectionEditorState | null>(null);
  const confirmation = useConfirmation();
  const sections = sortedSections(form);
  const unsectionedFields = sectionFields(form, UNSECTIONED);
  const list = useFlipList<HTMLDivElement>([...sections.map((section) => section.id), ...unsectionedFields.map((field) => field.id)]);

  const confirmDeletion = async (deletion: FormDeletion) => {
    if (!(await confirmation.confirm(formDeletionRequest(t, deletion)))) return;
    onChange((current) => (deletion.kind === 'field' ? removeField(current, deletion.id) : removeSection(current, deletion.id)));
  };

  const fieldActions: FieldCardActions<FormFieldShape<Type>> = {
    dragTypes,
    fieldTypeLabel: (field) => t(formFieldTypeLabelKey(field.type)),
    moveField: (dragIndex, hoverIndex, sectionId) => {
      onChange((current) => moveFieldInSection(current, dragIndex, hoverIndex, sectionId));
    },
    moveFieldToSection: (fieldId, toSectionId, targetIndex) => {
      onChange((current) => moveFieldToSection(current, fieldId, toSectionId, targetIndex));
    },
    onEditField: (field) => {
      setFieldEditor({ field, sectionId: field.sectionId ?? UNSECTIONED });
    },
    onDeleteField: (field) => {
      void confirmDeletion({ kind: 'field', id: field.id, name: field.label });
    },
  };

  const unsectionedCards = unsectionedFields.map((field, index) => (
    <FormFieldCard
      key={field.id}
      field={field}
      index={index}
      count={unsectionedFields.length}
      sectionId={UNSECTIONED}
      isSettling={list.isSettling}
      {...fieldActions}
    />
  ));

  return (
    <section className="space-y-3">
      {(heading !== undefined || canModify) && (
        <div className="flex min-h-9 items-center justify-between gap-2">
          {heading !== undefined && <h3 className="text-sm font-semibold">{heading}</h3>}
          {canModify && (
            <span className="ml-auto">
              <IconAction
                icon={Plus}
                label={addSectionLabel}
                variant="outline"
                disabled={inert}
                onClick={() => { setSectionEditor({ section: null }); }}
              />
            </span>
          )}
        </div>
      )}

      <div ref={list.ref} inert={inert} className={cn('space-y-3', inert && 'opacity-50')}>
        <SettingsDndProvider>
          {kind === 'ticket' && unsectionedCards}
          {sections.map((section, index) => (
            <FormSectionCard
              key={section.id}
              section={section}
              index={index}
              count={sections.length}
              headingLevel={headingLevel}
              isSettling={list.isSettling}
              fields={sectionFields(form, section.id)}
              moveSection={(dragIndex, hoverIndex) => { onChange((current) => moveSection(current, dragIndex, hoverIndex)); }}
              onEditSection={(edited) => { setSectionEditor({ section: edited }); }}
              onDeleteSection={(deleted) => { void confirmDeletion({ kind: 'section', id: deleted.id, name: deleted.title }); }}
              onAddField={(sectionId) => { setFieldEditor({ field: null, sectionId }); }}
              {...fieldActions}
            />
          ))}
          {kind === 'appeal' && unsectionedCards}
          {sections.length === 0 && form.fields.length === 0 && (
            <p className="py-8 text-center text-sm text-muted-foreground">{emptyText}</p>
          )}
        </SettingsDndProvider>
      </div>

      {fieldEditor !== null && (
        <FormFieldDialog
          kind={kind}
          fieldTypes={fieldTypes}
          defaultType={defaultType}
          field={fieldEditor.field}
          sectionId={fieldEditor.sectionId}
          sections={sections}
          onSubmit={(field) => {
            onChange((current) => upsertField(current, field));
            setFieldEditor(null);
          }}
          onClose={() => { setFieldEditor(null); }}
        />
      )}

      {sectionEditor !== null && (
        <FormSectionDialog
          section={sectionEditor.section}
          onSubmit={(section) => {
            onChange((current) => upsertSection(current, section));
            setSectionEditor(null);
          }}
          onClose={() => { setSectionEditor(null); }}
        />
      )}

      {confirmation.dialog}
    </section>
  );
}
