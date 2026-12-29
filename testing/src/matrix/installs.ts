import { currentSignal } from "../lib/cancellation";
import type { Logger } from "../lib/log";
import type { LineName } from "../lib/environment/state";
import { errorMessage } from "../lib/util";

export async function installServers(lines: readonly LineName[], atOnce: number, install: (line: LineName) => Promise<void>, logger: Logger): Promise<void> {
  const pending = [...new Set(lines)];
  const installer = async () => {
    for (let line = pending.shift(); line !== undefined; line = pending.shift()) {
      try {
        await install(line);
      } catch (error) {
        if (currentSignal()?.aborted === true) return;
        logger.warn(`could not install the ${line} server before the first job, so its jobs try again: ${errorMessage(error)}`);
      }
    }
  };
  await Promise.all(Array.from({ length: Math.min(atOnce, pending.length) }, installer));
}
