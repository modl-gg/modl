import assert from "node:assert/strict";
import test from "node:test";
import { absoluteLibraryPaths } from "./forge-servers";

await test("every library path of the loader's unix_args.txt points into the mounted install", () => {
  const unixArguments = [
    "-DlibraryDirectory=libraries",
    "-p libraries/cpw/mods/bootstraplauncher/2.0.2/bootstraplauncher-2.0.2.jar:libraries/net/minecraftforge/fmlloader/1.20.1-47.4.29/fmlloader-1.20.1-47.4.29.jar",
    "-DlegacyClassPath=libraries/org/ow2/asm/asm/9.7/asm-9.7.jar:libraries/com/google/guava/guava/31.1-jre/guava-31.1-jre.jar",
    "-classpath libraries/net/neoforged/fancymodloader/loader/13.0.0/loader-13.0.0.jar",
    "cpw.mods.bootstraplauncher.BootstrapLauncher",
    "--fml.forgeVersion 47.4.29",
  ].join("\n");
  assert.equal(
    absoluteLibraryPaths(unixArguments, "/server"),
    [
      "-DlibraryDirectory=/server/libraries",
      "-p /server/libraries/cpw/mods/bootstraplauncher/2.0.2/bootstraplauncher-2.0.2.jar:/server/libraries/net/minecraftforge/fmlloader/1.20.1-47.4.29/fmlloader-1.20.1-47.4.29.jar",
      "-DlegacyClassPath=/server/libraries/org/ow2/asm/asm/9.7/asm-9.7.jar:/server/libraries/com/google/guava/guava/31.1-jre/guava-31.1-jre.jar",
      "-classpath /server/libraries/net/neoforged/fancymodloader/loader/13.0.0/loader-13.0.0.jar",
      "cpw.mods.bootstraplauncher.BootstrapLauncher",
      "--fml.forgeVersion 47.4.29",
    ].join("\n"),
  );
});

await test("a path that only contains the word libraries further in is left alone", () => {
  assert.equal(absoluteLibraryPaths("-Dfoo=/opt/libraries/x.jar", "/server"), "-Dfoo=/opt/libraries/x.jar");
});
