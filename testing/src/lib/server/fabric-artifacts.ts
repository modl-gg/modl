import type { ArtifactPin } from "../artifacts";
import { MOD_TARGETS } from "./mod-targets";
import { catalogVersion } from "../product";

const CHECKSUM_TABLE = "testing/src/lib/server/fabric-artifacts.ts";

function modrinthPin(file: string, version: string, path: string, sha256: string): ArtifactPin {
  return { file, version, sha256, source: { kind: "url", url: `https://cdn.modrinth.com/data/${path}` } };
}

export const FABRIC_ARTIFACTS = {
  fabricInstaller: {
    file: "fabric-installer-1.1.2.jar",
    version: "1.1.2",
    sha256: "61e035bf7bf70153e127440ce34de47c9036f0a2d0c65d1529454bd35ceefe4f",
    source: { kind: "url", url: "https://maven.fabricmc.net/net/fabricmc/fabric-installer/1.1.2/fabric-installer-1.1.2.jar" },
  },
  viafabric26: modrinthPin("ViaFabric-0.4.22+203-26.x.jar", "0.4.22+203-26.x", "YlKdE5VK/versions/wNLPnJK1/ViaFabric-0.4.22%2B203-26.x.jar",
    "281f5a8f5743d9e597b6a3b0155d36e08be431ee30fcb8fdea8b2fc50a13a9c8"),
  viabackwardsFabric: modrinthPin("ViaBackwards-5.13.0-fabric.jar", "5.13.0", "NpvuJQoq/versions/jY013QYE/ViaBackwards-5.13.0.jar",
    "e4917afcbce7035c4fa8ae1e719ad1230f1827325f9fe2adc4aae1404092dc35"),
} as const satisfies Record<string, ArtifactPin>;

const FABRIC_API_CHECKSUMS: Readonly<Record<string, string>> = {
  "0.92.13+1.20.1": "a3800ddf4f17e659702a3dd3df7cf8422d7362be257bbe56770b530487f682ca",
  "0.116.19+1.21.1": "45eaea339da225d036151f1781566fd57359679f565e4677e040e448617db86d",
  "0.119.4+1.21.4": "d183bacb845167f09264c2f90322b7ecffe8826debda6f60e597889264bef4af",
  "0.128.2+1.21.5": "a82fd00827206e911936ed1e0ceaec6eb55d061ca5d3c5d63c7f0031426d29ae",
  "0.141.7+1.21.11": "63bcf20cf433fd6eade427be0303827b0b84c2bc48669a40037276c5e339c6be",
  "0.161.2+26.2": "4bedc5106b3d27aa77f55a2c496249279e8051ce206935a7e30dba2c9bac040f",
  "0.169.4+26.3": "543fe0bcae4c7a43d49e711460523e3c4f6253a7c668a9f9b09288e90053d475",
  "0.169.4+26.4": "789eaeb483dc47eb26946550e3df675c44051d92f7c5d1658a585e9c5fcc29a7",
};

export function fabricApiPin(version: string): ArtifactPin {
  const sha256 = FABRIC_API_CHECKSUMS[version];
  if (sha256 === undefined) throw new Error(`add the checksum for Fabric API ${version} to ${CHECKSUM_TABLE}`);
  const file = `fabric-api-${version}.jar`;
  const encoded = encodeURIComponent(version);
  return {
    file,
    version,
    sha256,
    source: { kind: "url", url: `https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/${encoded}/fabric-api-${encoded}.jar` },
  };
}

export function catalogFabricApi(minecraft: string): ArtifactPin {
  return fabricApiPin(catalogVersion(`fabric-api-${minecraft.replaceAll(".", "-")}`));
}

function proxyLitePin(version: string, modrinthVersion: string, sha256: string): ArtifactPin {
  const file = `FabricProxy-Lite-${version}.jar`;
  return modrinthPin(file, version, `8dI2tmqs/versions/${modrinthVersion}/${file}`, sha256);
}

const PROXY_LITE_2_6_0 = proxyLitePin("2.6.0", "XJmDAnj5", "d4719179353d790453061c14b4148994ff431ac57a126555b3009ce9a748d6c7");
const PROXY_LITE_2_10_1 = proxyLitePin("2.10.1", "KqB3UA0q", "36737b62c7a5dfb679ac3fac6a7db10f9a423317fba19574bc4d472b4711c742");
const PROXY_LITE_2_11_0 = proxyLitePin("2.11.0", "nR8AIdvx", "ebc7abeaf6c03ac619c701ebb332de6966c6d83edfabf02434720c8fc3d03cdc");
const PROXY_LITE_2_12_0 = proxyLitePin("2.12.0", "CsEpiziv", "dca0d05685afaa25d554372ad118d90b6b27f85ded93e6db0b85d822aa29342a");
const PROXY_LITE_2_13_0 = proxyLitePin("2.13.0", "ghr5GlmJ", "d368370e4507b4df50487996e3bec3323667a3654f2221aa3af2e058cd0dd571");

function coveringEveryTarget(pins: Readonly<Record<string, ArtifactPin>>): Readonly<Record<string, ArtifactPin>> {
  const targets = MOD_TARGETS.fabric.map((target) => target.minecraft);
  const missing = targets.filter((minecraft) => !Object.hasOwn(pins, minecraft));
  const stale = Object.keys(pins).filter((minecraft) => !targets.includes(minecraft));
  if (missing.length > 0 || stale.length > 0) {
    throw new Error(
      `${CHECKSUM_TABLE} must name the FabricProxy-Lite build of exactly the Fabric targets: missing ${missing.join(", ") || "none"}, not a target ${stale.join(", ") || "none"}`,
    );
  }
  return pins;
}

const PROXY_LITE_BY_MINECRAFT = coveringEveryTarget({
  "1.20.1": PROXY_LITE_2_6_0,
  "1.21.1": PROXY_LITE_2_10_1,
  "1.21.4": PROXY_LITE_2_10_1,
  "1.21.11": PROXY_LITE_2_11_0,
  "26.2": PROXY_LITE_2_12_0,
  "26.3": PROXY_LITE_2_12_0,
  "26.4": PROXY_LITE_2_13_0,
});

export function fabricProxyLite(minecraft: string): ArtifactPin {
  const pin = PROXY_LITE_BY_MINECRAFT[minecraft];
  if (pin === undefined) throw new Error(`${CHECKSUM_TABLE} names no FabricProxy-Lite build for Minecraft ${minecraft}`);
  return pin;
}

export function fabricTargetArtifacts(): ArtifactPin[] {
  return MOD_TARGETS.fabric.flatMap((target) => [catalogFabricApi(target.minecraft), fabricProxyLite(target.minecraft)]);
}
