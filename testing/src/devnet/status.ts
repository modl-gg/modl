import { ConsolePatterns } from "../lib/contract/contract";

export interface StatusPattern {
  pattern: RegExp;
  label: string;
}

export const CORE_STATUS: readonly StatusPattern[] = [
  { pattern: ConsolePatterns.pluginBooted, label: "running" },
  { pattern: ConsolePatterns.pluginFailed, label: "not running (see logs)" },
  { pattern: ConsolePatterns.remoteKeyRejected, label: "key rejected" },
  { pattern: ConsolePatterns.remoteUnavailable, label: "cannot reach the panel" },
  { pattern: ConsolePatterns.backendLinkLost, label: "reconnecting to the panel" },
  { pattern: ConsolePatterns.backendLinkRestored, label: "running" },
];

export const MEMBER_STATUS: readonly StatusPattern[] = [
  { pattern: ConsolePatterns.memberNetworkConnected, label: "connected to the modl network" },
  { pattern: ConsolePatterns.memberWaitsForKey, label: "idle, waiting for a server key (run connect after the panel setup)" },
  { pattern: ConsolePatterns.memberKeyRejected, label: "server key rejected" },
  { pattern: ConsolePatterns.memberNetworkLost, label: "reconnecting to the modl network" },
  { pattern: ConsolePatterns.pluginFailed, label: "not running (see logs)" },
];

export function latestStatus(lines: readonly string[], patterns: readonly StatusPattern[], fallback: string): string {
  for (const line of [...lines].reverse()) {
    const hit = patterns.find((entry) => entry.pattern.test(line));
    if (hit) return hit.label;
  }
  return fallback;
}
