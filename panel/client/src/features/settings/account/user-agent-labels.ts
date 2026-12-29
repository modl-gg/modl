interface UserAgentRule {
  readonly pattern: RegExp;
  readonly label: string;
}

const BROWSERS: readonly UserAgentRule[] = [
  { pattern: /Edg/, label: 'Edge' },
  { pattern: /CriOS|Chrome/, label: 'Chrome' },
  { pattern: /FxiOS|Firefox/, label: 'Firefox' },
  { pattern: /Safari/, label: 'Safari' },
];

const OPERATING_SYSTEMS: readonly UserAgentRule[] = [
  { pattern: /Windows/, label: 'Windows' },
  { pattern: /iPhone|iPad|iPod/, label: 'iOS' },
  { pattern: /Mac/, label: 'macOS' },
  { pattern: /Android/, label: 'Android' },
  { pattern: /Linux/, label: 'Linux' },
];

function firstMatch(rules: readonly UserAgentRule[], userAgent: string): string | null {
  return rules.find((rule) => rule.pattern.test(userAgent))?.label ?? null;
}

export function detectBrowser(userAgent: string): string | null {
  return firstMatch(BROWSERS, userAgent);
}

export function detectOperatingSystem(userAgent: string): string | null {
  return firstMatch(OPERATING_SYSTEMS, userAgent);
}
