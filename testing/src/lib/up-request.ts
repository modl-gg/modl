import { z } from "zod";
import { NEWEST_FABRIC_LOADER, type UpRequest } from "./inspect";
import { JAVA_FEATURE_VERSION } from "./java-runtime";
import { lineChoices, paperLineJava } from "./lines";
import { LINE_NAMES, REMOTE_BACKEND_KINDS, VOICE_HOSTS } from "./state";

function choiceList(choices: readonly string[]): string {
  const last = choices.at(-1) ?? "";
  return choices.length < 2 ? last : `${choices.slice(0, -1).join(", ")}, or ${last}`;
}

export const UP_REQUEST_FIELDS = z.object({
  line: z
    .enum(LINE_NAMES)
    .optional()
    .describe(`platform line, latest by default: ${choiceList(lineChoices())}; legacy is Minecraft 1.8.8 on Java 8, folia runs Folia instead of Paper, and the mod lines run a Fabric, NeoForge, or Forge dedicated server with the modl mod; see mc_lines`),
  fresh: z.boolean().optional().describe("remove the topology's data first and boot from scratch"),
  adminEmail: z.string().optional().describe("preset the owner email instead of claiming with the setup code"),
  backend: z.enum(REMOTE_BACKEND_KINDS).optional().describe("remote topology: server jar (default) or the repository compose stack"),
  proxyPacketEvents: z.boolean().optional().describe("network topologies: install PacketEvents on the proxy (default true)"),
  java: z
    .string()
    .regex(JAVA_FEATURE_VERSION)
    .optional()
    .describe(`Java feature version for the servers, at least the line's (${paperLineJava()}; the mod lines take theirs from targets.json); servers that need more keep their minimum`),
  fabricLoader: z.string().optional().describe(`Fabric lines only: a Fabric Loader version, or ${NEWEST_FABRIC_LOADER} for the newest stable release, instead of the version catalog's`),
  deferSetup: z.boolean().optional().describe("leave the claim or owner sign-in to a scenario or the panel; network and remote then connect their servers on mc_connect"),
  updateFixture: z.boolean().optional().describe("build and sign test releases and add their mirror; the update scenarios need it"),
  realClient: z.boolean().optional().describe("add ViaVersion and ViaBackwards to the standalone Paper for a newer real client"),
  voice: z
    .enum(VOICE_HOSTS)
    .optional()
    .describe("voice chat plugin on the Minecraft servers, none by default: svc (Simple Voice Chat, with its proxy plugin on networks) or plasmo (Plasmo Voice, with its proxy addon on Velocity)"),
});

export type UpRequestFields = z.infer<typeof UP_REQUEST_FIELDS>;

export function upRequestOf(fields: UpRequestFields): Omit<UpRequest, "topology"> {
  return {
    line: fields.line,
    fresh: fields.fresh,
    adminEmail: fields.adminEmail,
    backend: fields.backend,
    proxyPacketEvents: fields.proxyPacketEvents,
    java: fields.java,
    fabricLoader: fields.fabricLoader,
    deferSetup: fields.deferSetup,
    updateFixture: fields.updateFixture,
    realClient: fields.realClient,
    voice: fields.voice,
  };
}
