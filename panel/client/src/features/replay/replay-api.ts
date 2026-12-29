import { create } from '@bufbuild/protobuf';
import {
  ReplayLabelResponseSchema,
  SubmitReplayLabelsRequestSchema,
  type SubmitReplayLabelsRequest_ReplayLabel,
} from '@proto/modl/v1/replay_panel_pb.ts';
import { protoSend } from '@/api/proto-fetch';
import { toNum } from '@/api/proto-ui';

export interface ReplayLabelInput {
  readonly uuid: string;
  readonly playerName: string;
  readonly verdict: string;
  readonly confidence: number;
  readonly notes: string;
  readonly cheats: readonly {
    readonly type: string;
    readonly timeRanges: readonly { readonly startMs: number; readonly endMs: number }[];
  }[];
}

export function replayLabelsOf(labels: readonly SubmitReplayLabelsRequest_ReplayLabel[]): ReplayLabelInput[] {
  return labels.map((label) => ({
    uuid: label.uuid,
    playerName: label.playerName,
    verdict: label.verdict,
    confidence: label.confidence,
    notes: label.notes,
    cheats: label.cheats.map((cheat) => ({
      type: cheat.type,
      timeRanges: cheat.timeRanges.map((range) => ({ startMs: toNum(range.startMs), endMs: toNum(range.endMs) })),
    })),
  }));
}

export async function submitReplayLabels(replayId: string, labels: readonly ReplayLabelInput[]): Promise<void> {
  const request = create(SubmitReplayLabelsRequestSchema, {
    players: labels.map((label) => ({
      uuid: label.uuid,
      playerName: label.playerName,
      verdict: label.verdict,
      confidence: label.confidence,
      notes: label.notes,
      cheats: label.cheats.map((cheat) => ({
        type: cheat.type,
        timeRanges: cheat.timeRanges.map((range) => ({ startMs: BigInt(Math.round(range.startMs)), endMs: BigInt(Math.round(range.endMs)) })),
      })),
    })),
  });
  await protoSend('POST', `/v1/panel/replays/${encodeURIComponent(replayId)}/label`, SubmitReplayLabelsRequestSchema, request, ReplayLabelResponseSchema);
}
