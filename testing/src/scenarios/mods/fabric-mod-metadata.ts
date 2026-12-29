import { z } from "zod";
import { readJarEntry, walkJar, walkJarBytes } from "../../lib/jar";

const MOD_METADATA = "fabric.mod.json";

const modMetadataSchema = z.object({
  id: z.string().min(1),
  name: z.string().min(1),
  jars: z.array(z.object({ file: z.string().min(1) })).optional(),
  provides: z.array(z.string().min(1)).optional(),
});

type ModMetadata = z.infer<typeof modMetadataSchema>;

export interface ShippedFabricMod {
  modId: string;
  modName: string;
  capability: string;
  adapterIds: readonly string[];
}

function parseModMetadata(content: string | null, source: string): ModMetadata {
  if (content === null) throw new Error(`${source} has no ${MOD_METADATA}`);
  const parsed = modMetadataSchema.safeParse(JSON.parse(content));
  if (!parsed.success) throw new Error(`${source} has an invalid ${MOD_METADATA}: ${parsed.error.message}`);
  return parsed.data;
}

async function nestedModMetadata(bytes: Buffer, nestedJar: string): Promise<ModMetadata> {
  let content: string | null = null;
  await walkJarBytes(bytes, nestedJar, {
    wants: (name) => content === null && name === MOD_METADATA,
    visit: async (_, read) => {
      content = (await read()).toString("utf8");
    },
  });
  return parseModMetadata(content, nestedJar);
}

export async function readShippedFabricMod(jar: string): Promise<ShippedFabricMod> {
  const outer = parseModMetadata(await readJarEntry(jar, MOD_METADATA), jar);
  const nestedJars = new Set((outer.jars ?? []).map((nested) => nested.file));
  const adapters: ModMetadata[] = [];
  await walkJar(jar, {
    wants: (name) => nestedJars.has(name),
    visit: async (name, read) => {
      adapters.push(await nestedModMetadata(await read(), name));
    },
  });
  const capabilities = new Set(adapters.flatMap((adapter) => adapter.provides ?? []));
  const [capability] = capabilities;
  const everyAdapterProvidesIt = adapters.every((adapter) => capability !== undefined && (adapter.provides ?? []).includes(capability));
  if (adapters.length === 0 || capabilities.size !== 1 || capability === undefined || !everyAdapterProvidesIt) {
    throw new Error(`${jar} must nest adapters that all provide one capability, found ${String(adapters.length)} adapters providing ${[...capabilities].join(", ") || "nothing"}`);
  }
  return { modId: outer.id, modName: outer.name, capability, adapterIds: adapters.map((adapter) => adapter.id).sort() };
}
