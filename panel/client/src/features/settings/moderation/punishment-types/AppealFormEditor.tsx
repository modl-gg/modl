import { useTranslation } from 'react-i18next';
import { APPEAL_FORM_FIELD_TYPES, type AppealFormSettings } from '@/features/form/forms';
import FormStructureEditor from '../../tickets/forms/FormStructureEditor';

export const EMPTY_APPEAL_FORM: AppealFormSettings = { fields: [], sections: [] };

const APPEAL_DRAG_TYPES = { section: 'appeal-section', field: 'appeal-field' };

interface AppealFormEditorProps {
  appealForm: AppealFormSettings | undefined;
  appealable: boolean;
  onChange: (update: (appealForm: AppealFormSettings) => AppealFormSettings) => void;
}

export default function AppealFormEditor({ appealForm = EMPTY_APPEAL_FORM, appealable, onChange }: AppealFormEditorProps) {
  const { t } = useTranslation();

  return (
    <FormStructureEditor
      kind="appeal"
      form={appealForm}
      fieldTypes={APPEAL_FORM_FIELD_TYPES}
      defaultType="text"
      dragTypes={APPEAL_DRAG_TYPES}
      headingLevel={3}
      addSectionLabel={t('settings.page.addSection')}
      emptyText={appealable ? t('settings.page.defaultAppealFormNote') : t('settings.page.appealsDisabled')}
      inert={!appealable}
      onChange={onChange}
    />
  );
}
