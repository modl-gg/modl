import type { VideoDefinition } from "./definition";
import { importPlugins } from "./scripts/import-plugins";
import { linkAccount } from "./scripts/link-account";
import { paperInstall } from "./scripts/paper-install";
import { publicPages } from "./scripts/public-pages";
import { reportToReplay } from "./scripts/report-to-replay";
import { staffTeam } from "./scripts/staff-team";
import { teaserV3 } from "./scripts/teaser-v3";
import { velocityNetwork } from "./scripts/velocity-network";
import { voiceEvidence } from "./scripts/voice-evidence";
import { voiceMutes } from "./scripts/voice-mutes";

export const VIDEOS: readonly VideoDefinition[] = [paperInstall, velocityNetwork, linkAccount, reportToReplay, importPlugins, staffTeam, publicPages, voiceMutes, voiceEvidence, teaserV3];
