export interface ParsedArgs {
  positional: string[];
  flags: Record<string, string | true>;
}

export type FlagTable = Readonly<Record<string, "boolean" | "value">>;

const FLAG_PREFIX = "--";

function isFlag(word: string): boolean {
  return word.startsWith(FLAG_PREFIX);
}

function flagKind(flags: FlagTable, name: string): "boolean" | "value" {
  const kind = Object.hasOwn(flags, name) ? flags[name] : undefined;
  if (kind !== undefined) return kind;
  const valid = Object.keys(flags).map((flag) => `${FLAG_PREFIX}${flag}`);
  throw new Error(`unknown flag ${FLAG_PREFIX}${name} (${valid.length === 0 ? "this command takes none" : `valid: ${valid.join(", ")}`})`);
}

export function parseArgs(argv: readonly string[], flags: FlagTable): ParsedArgs {
  const parsed: ParsedArgs = { positional: [], flags: {} };
  const words = [...argv];
  for (let word = words.shift(); word !== undefined; word = words.shift()) {
    if (word === FLAG_PREFIX) {
      parsed.positional.push(...words);
      break;
    }
    if (!isFlag(word)) {
      parsed.positional.push(word);
      continue;
    }
    const separator = word.indexOf("=");
    const name = word.slice(FLAG_PREFIX.length, separator < 0 ? undefined : separator);
    const attached = separator < 0 ? undefined : word.slice(separator + 1);
    if (flagKind(flags, name) === "boolean") {
      if (attached !== undefined) throw new Error(`${FLAG_PREFIX}${name} takes no value`);
      parsed.flags[name] = true;
      continue;
    }
    const following = words[0];
    const value = attached ?? (following === undefined || isFlag(following) ? undefined : words.shift());
    if (value === undefined) throw new Error(`${FLAG_PREFIX}${name} needs a value`);
    parsed.flags[name] = value;
  }
  return parsed;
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

function isClosedPipe(error: Error): boolean {
  return "code" in error && error.code === "EPIPE";
}

export async function exitAfterOutput(code: number): Promise<never> {
  const failure = await new Promise<Error | null | undefined>((resolve) => {
    process.stdout.on("error", resolve);
    process.stdout.write("", resolve);
  });
  if (failure && !isClosedPipe(failure)) throw failure;
  process.exit(code);
}
