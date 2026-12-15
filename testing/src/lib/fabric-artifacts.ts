import type { ArtifactPin } from "./artifacts";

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
  fabricApi1_20_1: modrinthPin("fabric-api-0.92.13+1.20.1.jar", "0.92.13+1.20.1", "P7dR8mSH/versions/yrEIcolH/fabric-api-0.92.13%2B1.20.1.jar",
    "a3800ddf4f17e659702a3dd3df7cf8422d7362be257bbe56770b530487f682ca"),
  fabricApi1_21_1: modrinthPin("fabric-api-0.116.19+1.21.1.jar", "0.116.19+1.21.1", "P7dR8mSH/versions/xAFIszFy/fabric-api-0.116.19%2B1.21.1.jar",
    "45eaea339da225d036151f1781566fd57359679f565e4677e040e448617db86d"),
  fabricApi1_21_4: modrinthPin("fabric-api-0.119.4+1.21.4.jar", "0.119.4+1.21.4", "P7dR8mSH/versions/p96k10UR/fabric-api-0.119.4%2B1.21.4.jar",
    "d183bacb845167f09264c2f90322b7ecffe8826debda6f60e597889264bef4af"),
  fabricApi1_21_5: modrinthPin("fabric-api-0.128.2+1.21.5.jar", "0.128.2+1.21.5", "P7dR8mSH/versions/kKEGlsne/fabric-api-0.128.2%2B1.21.5.jar",
    "a82fd00827206e911936ed1e0ceaec6eb55d061ca5d3c5d63c7f0031426d29ae"),
  fabricApi1_21_11: modrinthPin("fabric-api-0.141.7+1.21.11.jar", "0.141.7+1.21.11", "P7dR8mSH/versions/aBAd8A8F/fabric-api-0.141.7%2B1.21.11.jar",
    "63bcf20cf433fd6eade427be0303827b0b84c2bc48669a40037276c5e339c6be"),
  fabricApi26_2: modrinthPin("fabric-api-0.161.2+26.2.jar", "0.161.2+26.2", "P7dR8mSH/versions/DObWGuFb/fabric-api-0.161.2%2B26.2.jar",
    "4bedc5106b3d27aa77f55a2c496249279e8051ce206935a7e30dba2c9bac040f"),
  fabricApi26_3: modrinthPin("fabric-api-0.169.4+26.3.jar", "0.169.4+26.3", "P7dR8mSH/versions/wlxCP3za/fabric-api-0.169.4%2B26.3.jar",
    "543fe0bcae4c7a43d49e711460523e3c4f6253a7c668a9f9b09288e90053d475"),
  fabricApi26_4: modrinthPin("fabric-api-0.169.4+26.4.jar", "0.169.4+26.4", "P7dR8mSH/versions/7GNp109z/fabric-api-0.169.4%2B26.4.jar",
    "789eaeb483dc47eb26946550e3df675c44051d92f7c5d1658a585e9c5fcc29a7"),
  fabricProxyLite1_20_1: modrinthPin("FabricProxy-Lite-2.6.0.jar", "2.6.0", "8dI2tmqs/versions/XJmDAnj5/FabricProxy-Lite-2.6.0.jar",
    "d4719179353d790453061c14b4148994ff431ac57a126555b3009ce9a748d6c7"),
  fabricProxyLite1_21_1: modrinthPin("FabricProxy-Lite-2.10.1.jar", "2.10.1", "8dI2tmqs/versions/KqB3UA0q/FabricProxy-Lite-2.10.1.jar",
    "36737b62c7a5dfb679ac3fac6a7db10f9a423317fba19574bc4d472b4711c742"),
  fabricProxyLite1_21_11: modrinthPin("FabricProxy-Lite-2.11.0.jar", "2.11.0", "8dI2tmqs/versions/nR8AIdvx/FabricProxy-Lite-2.11.0.jar",
    "ebc7abeaf6c03ac619c701ebb332de6966c6d83edfabf02434720c8fc3d03cdc"),
  fabricProxyLite26_2: modrinthPin("FabricProxy-Lite-2.12.0.jar", "2.12.0", "8dI2tmqs/versions/CsEpiziv/FabricProxy-Lite-2.12.0.jar",
    "dca0d05685afaa25d554372ad118d90b6b27f85ded93e6db0b85d822aa29342a"),
  fabricProxyLite26_4: modrinthPin("FabricProxy-Lite-2.13.0.jar", "2.13.0", "8dI2tmqs/versions/ghr5GlmJ/FabricProxy-Lite-2.13.0.jar",
    "d368370e4507b4df50487996e3bec3323667a3654f2221aa3af2e058cd0dd571"),
  packeteventsFabric: modrinthPin("packetevents-fabric-2.15.1.jar", "2.15.1", "HYKaKraK/versions/7ruRgOfA/packetevents-fabric-2.15.1.jar",
    "fe4869ece1a49fd5c7bfb8cd5e384cd1c0b239648e75a002a9c80177e16f0057"),
  viafabric26: modrinthPin("ViaFabric-0.4.22+203-26.x.jar", "0.4.22+203-26.x", "YlKdE5VK/versions/wNLPnJK1/ViaFabric-0.4.22%2B203-26.x.jar",
    "281f5a8f5743d9e597b6a3b0155d36e08be431ee30fcb8fdea8b2fc50a13a9c8"),
  viabackwardsFabric: modrinthPin("ViaBackwards-5.13.0.jar", "5.13.0", "NpvuJQoq/versions/jY013QYE/ViaBackwards-5.13.0.jar",
    "e4917afcbce7035c4fa8ae1e719ad1230f1827325f9fe2adc4aae1404092dc35"),
} as const satisfies Record<string, ArtifactPin>;
