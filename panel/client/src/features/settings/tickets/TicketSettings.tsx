import QuickResponseSettings from './QuickResponseSettings';
import TicketFormsEditor from './forms/TicketFormsEditor';
import TicketLabelSettings from './TicketLabelSettings';
import { SettingsLoadGate } from '../layout/SettingsSections';
import { useQuickResponsesDraft, useTicketFormsDraft, useTicketLabelsDraft } from './use-ticket-settings-state';

export function QuickRepliesSettings() {
  const { draft, load } = useQuickResponsesDraft();
  return (
    <SettingsLoadGate loads={[load]}>
      <QuickResponseSettings quickResponses={draft.value} onQuickResponsesChange={draft.update} />
    </SettingsLoadGate>
  );
}

export function TicketLabelsSettings() {
  const { draft, load } = useTicketLabelsDraft();
  return (
    <SettingsLoadGate loads={[load]}>
      <TicketLabelSettings labels={draft.value} onLabelsChange={draft.update} />
    </SettingsLoadGate>
  );
}

export function TicketFormsSettings() {
  const { draft, load } = useTicketFormsDraft();
  return (
    <SettingsLoadGate loads={[load]}>
      <TicketFormsEditor
        ticketForms={draft.value}
        onTicketFormsChange={(update) => {
          draft.update((document) => ({ ...document, ...update(document) }));
        }}
      />
    </SettingsLoadGate>
  );
}
