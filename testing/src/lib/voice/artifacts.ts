import type { ArtifactPin } from "../artifacts";

function modrinthPin(file: string, version: string, path: string, sha256: string): ArtifactPin {
  return { file, version, sha256, source: { kind: "url", url: `https://cdn.modrinth.com/data/${path}` } };
}

const SVC = "9eGKb6K1/versions";
const PLASMO = "1bZhdhsH/versions";

export const VOICE_ARTIFACTS = {
  svcBukkit: modrinthPin("voicechat-bukkit-2.6.28.jar", "2.6.28", `${SVC}/D1HSyonS/voicechat-bukkit-2.6.28.jar`,
    "0765ea4edcd45e244fd2aa2f96d5ccaebb29494903e7186f39ea300d575718bc"),
  svcVelocity: modrinthPin("voicechat-velocity-2.6.26.jar", "2.6.26", `${SVC}/Ue35nhwF/voicechat-velocity-2.6.26.jar`,
    "6b5cddd2242470d3d329c296ac84a70489f1a26497b7e5ddb732036fae416249"),
  svcBungeecord: modrinthPin("voicechat-bungeecord-2.6.26.jar", "2.6.26", `${SVC}/Zwsb4NNF/voicechat-bungeecord-2.6.26.jar`,
    "0b14186f474baf7439f7cd2db22331d7daf74937d6d74d67ceee58a592b06549"),
  svcFabric264: modrinthPin("voicechat-fabric-2.6.28+26.4.jar", "2.6.28", `${SVC}/jIagR3Ed/voicechat-fabric-2.6.28%2B26.4.jar`,
    "544df9062b39cb77524712b53a39a6bf7e17f30991c8fd090c1e0758b52abda7"),
  svcNeoforge264: modrinthPin("voicechat-neoforge-2.6.28+26.4.jar", "2.6.28", `${SVC}/jiwfevUx/voicechat-neoforge-2.6.28%2B26.4.jar`,
    "55baeb41063311530f9601d07b3ccd5cb40ca1408a6f81437d55790c5913bbcd"),
  svcForge1201: modrinthPin("voicechat-forge-1.20.1-2.6.28.jar", "2.6.28", `${SVC}/mAMFHnLd/voicechat-forge-1.20.1-2.6.28.jar`,
    "05ecf5d963fc1e47eda0e9da2eb02e69a8410a2c0266c1248e5c36886d123638"),
  plasmoPaper: modrinthPin("PlasmoVoice-Paper-2.2.1.jar", "2.2.1", `${PLASMO}/tnYp3ewD/PlasmoVoice-Paper-2.2.1.jar`,
    "378f085c641c119f7acc237fe573dcfe0ffa526f12d501bd24b32c309e49c0e4"),
  plasmoVelocity: modrinthPin("PlasmoVoice-Velocity-2.2.1.jar", "2.2.1", `${PLASMO}/qfgAd0MK/PlasmoVoice-Velocity-2.2.1.jar`,
    "57d60e3c73a891889074bbcef9fd92e9171f7ae63e17dce6a7e5d0b7a8dddb59"),
  plasmoBungeecord: modrinthPin("PlasmoVoice-BungeeCord-2.2.1.jar", "2.2.1", `${PLASMO}/dkeK3loo/PlasmoVoice-BungeeCord-2.2.1.jar`,
    "d7517385ff3c5fe973062b0459ab8a71a23f154966798d57e4325ef749370584"),
  plasmoFabric264: modrinthPin("plasmovoice-fabric-26.4-2.2.1.jar", "2.2.1", `${PLASMO}/bh1YIAbU/plasmovoice-fabric-26.4-2.2.1.jar`,
    "0c3273d5e5813b3065f6154d565c91253b3d774803f38718c14acc8378c55fc3"),
  plasmoNeoforge264: modrinthPin("plasmovoice-neoforge-26.4-2.2.1.jar", "2.2.1", `${PLASMO}/gAcnXXPN/plasmovoice-neoforge-26.4-2.2.1.jar`,
    "a0308d56cf686e3ed1906374e874950770b2e2e404a25acec264585e51dfcff7"),
  plasmoForge1201: modrinthPin("plasmovoice-forge-1.20.1-2.1.17.jar", "2.1.17", `${PLASMO}/KoHwlbDf/plasmovoice-forge-1.20.1-2.1.17.jar`,
    "2f2ae3a5856b44b460e72030a95318fc3657ae4c24ee3f3e16bcb5cbaa42e20d"),
} as const satisfies Record<string, ArtifactPin>;
