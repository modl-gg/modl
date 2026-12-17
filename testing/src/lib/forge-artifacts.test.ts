import assert from "node:assert/strict";
import test from "node:test";
import { catalogLoaderVersion, checksummedInstallers } from "./forge-artifacts";
import { FORGE_FAMILY_LOADERS, MOD_TARGETS } from "./mod-targets";

for (const loader of FORGE_FAMILY_LOADERS) {
  await test(`the ${loader} installer checksums name exactly the pinned loader builds`, () => {
    const pinned = MOD_TARGETS[loader].map((target) => catalogLoaderVersion(loader, target)).sort();
    assert.deepEqual(checksummedInstallers(loader).sort(), pinned);
  });
}
