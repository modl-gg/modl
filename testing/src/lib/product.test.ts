import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { PANEL_JAVA_VERSION } from "./server/java-runtime";
import { ROOT_GRADLE_PROPERTIES } from "./paths";
import { gradleProperty, serverJavaVersion } from "./product";

await test("the Java of the panel is the server Java of the build", () => {
  const line = readFileSync(ROOT_GRADLE_PROPERTIES, "utf8").split("\n").find((property) => property.startsWith("modl.serverJava="));
  assert.equal(line, `modl.serverJava=${String(serverJavaVersion())}`);
  assert.ok(Number.isInteger(serverJavaVersion()));
  assert.equal(PANEL_JAVA_VERSION, serverJavaVersion());
});

await test("a property the build does not have is named in the error", () => {
  assert.throws(() => gradleProperty("modl.absent"), /modl\.absent is missing from /);
});
