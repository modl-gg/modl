import { Redirect, useSearch } from 'wouter';
import { readSearchParam } from '@/lib/navigation/search-param';
import { panelReplayPath } from '@/features/replay/replay-reference';
import { PANEL_HOME_PATH } from '@/lib/navigation/return-path';

export default function ReplayPage() {
  const replayId = readSearchParam(useSearch(), 'id');
  return <Redirect to={replayId === '' ? PANEL_HOME_PATH : panelReplayPath(replayId)} replace />;
}
