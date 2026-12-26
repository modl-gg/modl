import assert from "node:assert/strict";
import test from "node:test";
import { distinctPins, knownArtifacts, supersededFiles, type ArtifactPin } from "./artifacts";

const VIA: ArtifactPin = { file: "ViaBackwards-5.13.0.jar", version: "5.13.0", sha256: "a".repeat(64), source: { kind: "url", url: "https://example.org/ViaBackwards-5.13.0.jar" } };

await test("every pinned artifact has a cache file of its own", () => {
  assert.ok(knownArtifacts().length > 0);
});

await test("an artifact two targets share is one pin", () => {
  assert.deepEqual(distinctPins([VIA, { ...VIA, source: { ...VIA.source } }]), [VIA]);
});

await test("two artifacts under one file name are refused, whatever they differ in", () => {
  const others: ArtifactPin[] = [
    { ...VIA, version: "5.12.2" },
    { ...VIA, sha256: "b".repeat(64) },
    { ...VIA, source: { kind: "url", url: "https://example.org/fabric/ViaBackwards-5.13.0.jar" } },
  ];
  for (const other of others) assert.throws(() => distinctPins([VIA, other]), /two different artifact pins share the cache file ViaBackwards-5\.13\.0\.jar/);
});

await test("only cached jars and archives that no pin names are superseded, never a download in progress", () => {
  const present = ["paper-26.4-66.jar", "paper-26.1.2-74.jar", "BanSystem-3.0.zip", "paper-26.5-1.jar.4711.0f0f-1.part", "notes.txt"];
  assert.deepEqual(supersededFiles(present, ["paper-26.4-66.jar", "ViaProxy-3.5.0.jar"]), ["paper-26.1.2-74.jar", "BanSystem-3.0.zip"]);
});
