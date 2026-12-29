import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/components/ui/Button';
import { ListRows } from '@/components/ui/List';
import { useConfirmation } from '@/components/ui/use-confirmation';
import { useFlipList } from '@/lib/browser/use-flip';
import type { FormFieldType } from '@/features/form/form-field-editing';
import type { FormFieldShape, FormSection } from '@/features/form/forms';
import FormFieldDialog, { formFieldTypeLabelKey, type FormFieldDialogKind } from './FormFieldDialog';
import {
  FormFieldRow,
  FormSectionGroup,
  formDeletionRequest,
  type FieldCardActions,
  type FormDeletion,
  type FormDragTypes,
} from './FormLayoutList';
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
  addSectionLabel: string;
  emptyText: string;
  onChange: (update: (form: Form) => Form) => void;
}

export default function FormStructureEditor<Type extends FormFieldType, Form extends FormLayout<FormFieldShape<Type>, FormSection>>({
  kind,
  form,
  fieldTypes,
  defaultType,
  dragTypes,
  addSectionLabel,
  emptyText,
  onChange,
}: FormStructureEditorProps<Type, Form>) {
  const { t } = useTranslation();
  const canModify = useSettingsPageCanModify();
  const [fieldEditor, setFieldEditor] = useState<FieldEditorState<Type> | null>(null);
  const [sectionEditor, setSectionEditor] = useState<SectionEditorState | null>(null);
  const confirmation = useConfirmation();
  const sections = sortedSections(form);
  const unsectionedFields = sectionFields(form, UNSECTIONED);
  const sectionList = useFlipList<HTMLDivElement>(sections.map((section) => section.id));
  const unsectionedList = useFlipList<HTMLDivElement>(unsectionedFields.map((field) => field.id));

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

  const unsectioned = unsectionedFields.length > 0 && (
    <ListRows ref={unsectionedList.ref}>
      {unsectionedFields.map((field, index) => (
        <FormFieldRow
          key={field.id}
          field={field}
          index={index}
          count={unsectionedFields.length}
          sectionId={UNSECTIONED}
          isSettling={unsectionedList.isSettling}
          {...fieldActions}
        />
      ))}
    </ListRows>
  );

  return (
    <div className="space-y-8">
      <SettingsDndProvider>
        {kind === 'ticket' && unsectioned}
        {sections.length > 0 && (
          <div ref={sectionList.ref} className="space-y-8">
            {sections.map((section, index) => (
              <FormSectionGroup
                key={section.id}
                section={section}
                index={index}
                count={sections.length}
                isSettling={sectionList.isSettling}
                fields={sectionFields(form, section.id)}
                moveSection={(dragIndex, hoverIndex) => { onChange((current) => moveSection(current, dragIndex, hoverIndex)); }}
                onEditSection={(edited) => { setSectionEditor({ section: edited }); }}
                onDeleteSection={(deleted) => { void confirmDeletion({ kind: 'section', id: deleted.id, name: deleted.title }); }}
                onAddField={(sectionId) => { setFieldEditor({ field: null, sectionId }); }}
                {...fieldActions}
              />
            ))}
          </div>
        )}
        {kind === 'appeal' && unsectioned}
      </SettingsDndProvider>
      {sections.length === 0 && form.fields.length === 0 && <p className="text-sm text-muted-foreground">{emptyText}</p>}
      {canModify && (
        <Button variant="secondary" size="sm" onClick={() => { setSectionEditor({ section: null }); }}>{addSectionLabel}</Button>
      )}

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
    </div>
  );
}
