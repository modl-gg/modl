import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { EvidenceField } from '@/features/punishment/evidence/EvidenceField';
import { useAddPunishmentEvidence, type PunishmentEvidenceSubmission } from '@/features/punishment/punishments';
import { toast } from '@/components/ui/use-toast';
import { refusalText } from '@/api/refusal-messages';
import { evidenceInit, type PunishmentEvidenceEntry, type PunishmentEvidenceInit } from '@/features/punishment/issue/punishment-request';
import { ActionFormPanel } from './ActionFormPanel';

interface PunishmentEvidenceFormProps {
  readonly playerId: string;
  readonly punishmentId: string;
  readonly onClose: () => void;
}

const EMPTY_EVIDENCE: PunishmentEvidenceEntry = { text: '', file: null };

function evidenceSubmission({ type, text, fileUrl, fileName, fileType, fileSize }: PunishmentEvidenceInit): PunishmentEvidenceSubmission {
  switch (type) {
    case 'file':
      return { type, text, url: fileUrl, fileName, fileType, fileSize };
    case 'url':
      return { type, text, url: text };
    case 'text':
      return { type, text };
  }
}

export function PunishmentEvidenceForm({ playerId, punishmentId, onClose }: PunishmentEvidenceFormProps) {
  const { t } = useTranslation();
  const [entry, setEntry] = useState(EMPTY_EVIDENCE);
  const [isUploading, setIsUploading] = useState(false);
  const addEvidence = useAddPunishmentEvidence();
  const evidence = evidenceInit(entry);

  const submit = () => {
    if (evidence === null) return;
    addEvidence.mutate({ uuid: playerId, punishmentId, evidence: evidenceSubmission(evidence) }, {
      onSuccess: () => {
        toast({ title: t('player.evidenceAdded') });
        onClose();
      },
      onError: (error) => {
        toast({ title: t('player.addEvidenceFailed'), description: refusalText(error, t, t('common.unknownError')), variant: 'destructive' });
      },
    });
  };

  return (
    <ActionFormPanel
      title={t('player.addEvidenceToTitle')}
      submitLabel={t('player.addEvidence')}
      canSubmit={evidence !== null && !isUploading && !addEvidence.isPending}
      onSubmit={submit}
      onCancel={onClose}
    >
      <EvidenceField
        entry={entry}
        label={t('player.addEvidenceToTitle')}
        playerId={playerId}
        onTextChange={(text) => { setEntry((current) => ({ ...current, text })); }}
        onFileChange={(file) => { setEntry((current) => ({ ...current, file })); }}
        onUploadingChange={setIsUploading}
      />
    </ActionFormPanel>
  );
}
