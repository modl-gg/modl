import type { VideoDefinition } from "./definition";
import { importPlugins } from "./scripts/import-plugins";
import { linkAccount } from "./scripts/link-account";
import { paperInstall } from "./scripts/paper-install";
import { publicPages } from "./scripts/public-pages";
import { reportToReplay } from "./scripts/report-to-replay";
import { staffTeam } from "./scripts/staff-team";
import { velocityNetwork } from "./scripts/velocity-network";

export const VIDEOS: readonly VideoDefinition[] = [paperInstall, velocityNetwork, linkAccount, reportToReplay, importPlugins, staffTeam, publicPages];
