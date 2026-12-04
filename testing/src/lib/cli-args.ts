export interface ParsedArgs {
  positional: string[];
  flags: Record<string, string | true>;
}

export function parseArgs(argv: readonly string[], booleanFlags: ReadonlySet<string>): ParsedArgs {
  const positional: string[] = [];
  const flags: Record<string, string | true> = {};
  for (let index = 0; index < argv.length; index += 1) {
    const arg = argv[index] ?? "";
    if (!isFlag(arg)) {
      positional.push(arg);
      continue;
    }
    const key = arg.slice(2);
    const next = argv[index + 1];
    if (booleanFlags.has(key) || next === undefined || isFlag(next)) {
      flags[key] = true;
      continue;
    }
    flags[key] = next;
    index += 1;
  }
  return { positional, flags };
}

function isFlag(arg: string): boolean {
  return arg.startsWith("--");
}

export function flagSet(flags: ParsedArgs["flags"], key: string): boolean {
  return flags[key] === true;
}

export function flagText(flags: ParsedArgs["flags"], key: string): string | undefined {
  const value = flags[key];
  return typeof value === "string" ? value : undefined;
}

export function flagPositiveInteger(flags: ParsedArgs["flags"], key: string): number | undefined {
  const value = flags[key];
  if (value === undefined) return undefined;
  const parsed = value === true ? Number.NaN : Number(value);
  if (!Number.isInteger(parsed) || parsed <= 0) throw new Error(`--${key} must be a positive whole number`);
  return parsed;
}

export function printOut(data: unknown): void {
  process.stdout.write(`${typeof data === "string" ? data : JSON.stringify(data, null, 2)}\n`);
}
