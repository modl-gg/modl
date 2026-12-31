import { chromium, type Browser, type LaunchOptions } from "playwright-core";

const SIGNALS_LEFT_TO_THE_HARNESS = { handleSIGINT: false, handleSIGTERM: false, handleSIGHUP: false } as const;

export async function launchChromium(options: Pick<LaunchOptions, "args" | "channel" | "downloadsPath"> = {}): Promise<Browser> {
  return chromium.launch({ ...options, ...SIGNALS_LEFT_TO_THE_HARNESS });
}
