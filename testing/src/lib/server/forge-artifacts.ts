import type { ArtifactPin } from "../artifacts";
import { FORGE_FAMILY_LOADERS, MOD_TARGETS, type ForgeFamilyLoader, type ModTarget } from "./mod-targets";
import { catalogVersion } from "../product";

const CHECKSUM_TABLE = "testing/src/lib/server/forge-artifacts.ts";

const INSTALLER_CHECKSUMS: Readonly<Record<ForgeFamilyLoader, Readonly<Record<string, string>>>> = {
  neoforge: {
    "21.1.268": "6e9da1f350ab34b303ebdec2d446389bd176632d84b61f7ba52eb5a80086c8ff",
    "21.4.161": "3696ad5d47dee24b09a557c98289a82834ef539fee7634ebd26e1e6ea92b881b",
    "21.11.48": "1f14a4bac4aa885a497550fa5a8374451b7014cec27e1bb69ab16742fb689db0",
    "26.2.0.95": "2805c5c90a31223815979aa9feaaf7fb3a1859d5c09cdd8d6c8a14442ab6f2a8",
    "26.3.0.119": "59c2e0cc29382afba2935f8314e42d5f4ce8b22b361a7ed27a15cedcd21a7309",
    "26.4.0.34-beta": "a58bccb39196b36da5faa61a60c4c4a2e5ade52474f902ad0d6559bbf9d30a10",
  },
  forge: {
    "1.20.1-47.4.29": "a60f4e219abc6ae5ab5c9c0458741fbb8aba15deaf444810ff61bf3e94e907f4",
  },
};

const INSTALLER_REPOSITORIES: Readonly<Record<ForgeFamilyLoader, string>> = {
  neoforge: "https://maven.neoforged.net/releases/net/neoforged/neoforge",
  forge: "https://maven.minecraftforge.net/net/minecraftforge/forge",
};

export const FORGE_FAMILY_ARTIFACTS = {
  proxyCompatibleForge: {
    file: "proxy-compatible-forge-1.3.1.jar",
    version: "1.3.1",
    sha256: "ea541aff6276970d98506965c8e71bd4ad7329452f631b2f45eb08edea425271",
    source: { kind: "url", url: "https://cdn.modrinth.com/data/vDyrHl8l/versions/qiZ49HIW/proxy-compatible-forge-1.3.1.jar" },
  },
  viaProxy: {
    file: "ViaProxy-3.5.0.jar",
    version: "3.5.0",
    sha256: "41ca52f09358684ba4d32d91cf8e18ff336e0888085f3aac22f453eb17c27ce3",
    source: { kind: "url", url: "https://github.com/ViaVersion/ViaProxy/releases/download/v3.5.0/ViaProxy-3.5.0.jar" },
  },
} as const satisfies Record<string, ArtifactPin>;

export function catalogLoaderVersion(loader: ForgeFamilyLoader, target: ModTarget): string {
  return catalogVersion(`${loader}-${target.minecraft.replaceAll(".", "-")}`);
}

export function checksummedInstallers(loader: ForgeFamilyLoader): string[] {
  return Object.keys(INSTALLER_CHECKSUMS[loader]);
}

export function installerPin(loader: ForgeFamilyLoader, version: string): ArtifactPin {
  const sha256 = INSTALLER_CHECKSUMS[loader][version];
  if (sha256 === undefined) throw new Error(`add the checksum for the ${loader} ${version} installer to ${CHECKSUM_TABLE}`);
  return installerArtifact(loader, version, sha256);
}

export function installerArtifact(loader: ForgeFamilyLoader, version: string, sha256: string): ArtifactPin {
  const file = `${loader}-${version}-installer.jar`;
  return { file, version, sha256, source: { kind: "url", url: `${INSTALLER_REPOSITORIES[loader]}/${version}/${file}` } };
}

export function forgeFamilyTargetArtifacts(): ArtifactPin[] {
  return FORGE_FAMILY_LOADERS.flatMap((loader) => MOD_TARGETS[loader].map((target) => installerPin(loader, catalogLoaderVersion(loader, target))));
}
