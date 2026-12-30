import type { PlayerProfileAccess } from '@/app/session/permissions';
import { PlayerVoiceData } from './PlayerVoiceData';
import { PlayerVoiceLog } from './PlayerVoiceLog';
import { PlayerWatchAction } from './PlayerWatchAction';

interface PlayerVoiceTabProps {
  readonly playerId: string;
  readonly playerName: string;
  readonly access: PlayerProfileAccess;
}

export function PlayerVoiceTab({ playerId, playerName, access }: PlayerVoiceTabProps) {
  return (
    <div className="space-y-6">
      {access.voiceWatch && <PlayerWatchAction minecraftUuid={playerId} />}
      {access.voiceLogs && <PlayerVoiceLog playerId={playerId} />}
      {access.voiceData && <PlayerVoiceData playerId={playerId} playerName={playerName} />}
    </div>
  );
}
