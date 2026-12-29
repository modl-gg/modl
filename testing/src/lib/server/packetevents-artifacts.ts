import type { ArtifactPin } from "../artifacts";
import { catalogVersion } from "../product";

export type PacketEventsPlatform = "spigot" | "velocity" | "bungeecord" | "fabric";

const CATALOG_ENTRY = "packetevents";
const CHECKSUM_TABLE = "testing/src/lib/server/packetevents-artifacts.ts";

const PACKETEVENTS_CHECKSUMS: Readonly<Record<string, Readonly<Record<PacketEventsPlatform, string>>>> = {
  "2.15.1": {
    spigot: "7574f06ce5bbe2fc6c342c220465eeba4bae95b1aa9765d7ae2c636f370ddd53",
    velocity: "c6e191886b41da2c3925346833e5f9925a6685b1b1b3fe76db643b20374fb073",
    bungeecord: "232c8a384eaf5f53f4737d1162409942d45cdbdfda7aba89c8aad5cc808f7f91",
    fabric: "fe4869ece1a49fd5c7bfb8cd5e384cd1c0b239648e75a002a9c80177e16f0057",
  },
};

export function packetEventsVersion(): string {
  return catalogVersion(CATALOG_ENTRY);
}

export function packetEventsPin(platform: PacketEventsPlatform): ArtifactPin {
  const version = packetEventsVersion();
  const sha256 = PACKETEVENTS_CHECKSUMS[version]?.[platform];
  if (sha256 === undefined) {
    throw new Error(`add checksums for PacketEvents ${version} (the ${CATALOG_ENTRY} entry of gradle/libs.versions.toml) to ${CHECKSUM_TABLE}`);
  }
  const file = `packetevents-${platform}-${version}.jar`;
  return { file, version, sha256, source: { kind: "url", url: `https://github.com/retrooper/packetevents/releases/download/v${version}/${file}` } };
}
