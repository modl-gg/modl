import { z } from "zod";
import { Endpoints } from "../../lib/contract/contract";
import { HttpStatus } from "../../lib/panel/http";
import { offlineUuid } from "../../lib/util";
import type { ScenarioContext } from "../framework/framework";

const playerPunishments = z.object({
  profile: z.object({
    punishments: z.array(
      z.object({
        id: z.string(),
        type: z.string(),
        data: z.object({ active: z.boolean(), status: z.string().nullish(), expires: z.number().optional() }),
      }),
    ),
  }),
});

export type PlayerPunishment = z.infer<typeof playerPunishments>["profile"]["punishments"][number];

export async function punishmentsOf(t: ScenarioContext, player: string): Promise<PlayerPunishment[]> {
  const result = await t.instance.apiWithCredentials(Endpoints.minecraftPlayer(offlineUuid(player)), { auth: "api-key" });
  t.require(result.status === HttpStatus.ok, `reading the punishments of ${player} failed`);
  return playerPunishments.parse(result.json).profile.punishments;
}
