# Release policy and release keys

`<version>.properties` states the policy of one release: `critical`, `minUpgradeFrom`, optional `requires.host`, `requires.launcher`, and `revokedKeys` (comma-separated key ids, only for a recovery release).

Before a release, run every scenario tier once (`npm run cli -- matrix` in `testing/`) without `--continue`, `--only`, or `--lines`. Fix what fails, then run only that again with `--failed`.

The `modl-dist` files of a build outside a tag are unsigned, are uploaded even when that build's tests fail, and are deleted after 3 days (14 for a tag); never publish or install them as a release.

## Cutting a release

1. On `main`, `modl.version` in `gradle.properties` is the version to release, `releases/<version>.properties` exists, and the last build is green.
2. Publish the wiki: copy `wiki/` into a fresh clone of `modl-gg/modl.wiki.git`, commit, and push.
3. Push the tag `v<version>` on that `main` commit. The tag alone builds, signs, and publishes the Docker image and the GitHub release, so push it only when everything is ready. It skips the checks when one build on `main` already ran all of them on that commit. The commit that adds `releases/<version>.properties` gets such a build by itself. To tag a later commit without running the checks again, start the Build workflow on `main` by hand first.
4. Right after, set `modl.version` on `main` to the next prerelease and add its properties file. Until then every later build fails, because the version is already published.
5. Paste `listings/` into the marketplace pages and upload the jars (`listings/README.md`).

## Release keys

`libs/update-protocol/src/main/resources/gg/modl/update/release-keys.txt` lists the Ed25519 public keys every build trusts, one `<role> <base64 public key>` per line. A key id is the first 16 hex characters of the SHA-256 of the DER public key; `./gradlew :libs:update-protocol:verifyReleaseKeys` prints each id with its role.

| Role | Where the private key lives | May |
|---|---|---|
| `signing` (exactly 1 for a release) | GitHub secret `MODL_RELEASE_SIGNING_KEY`, environment `release-signing` | sign releases |
| `recovery` (1 or 2) | offline only, never in CI or on a networked machine | sign releases and revoke keys |

- A release's `revokedKeys` count only when a recovery key other than the revoked key signed the release; with a signing signature alone, installs verify the release and ignore its revocations.
- A recovery key is revoked only by a release that another recovery key signed. With one recovery key, it is replaced only by shipping a build with a new key file.
- A key a release revokes no longer counts as one of its signers, and a release whose every signer it revokes is refused.
- Installs keep honored revocations in `updates/revoked-keys.json`, each with the recovery keys that made it count (`revocations[]`, beside the plain `keys` list older readers use), and never trust those keys again. A recorded revocation of a recovery key counts only when another recovery key of the running build made it, so a plain entry an older modl wrote after a signing-key-only release never removes a recovery key.
- A recorded revocation refuses new installs, downloads, and pending updates. A committed version, and the version a rollback returns to, still start and run commands: they are checked against the keys built into the running jar and their pinned SHA-256.
- The build fails (`verifyReleaseKeys`) on a line without a valid role, a key that is not Ed25519, no recovery key, or too many keys of a role. `verifyReleaseEnvelope` refuses a release that the listed signing key did not sign, that a revoked key signed, that carries a listed key's signature that does not verify, or whose revocations would be ignored.

## Recovery release (stolen or lost signing key)

1. On the offline machine, create a new signing key: `openssl genpkey -algorithm ed25519 -out signing.pem`.
2. In `release-keys.txt`, replace the old `signing` line with `signing <openssl pkey -in signing.pem -pubout -outform DER | base64>`.
3. In `releases/<version>.properties`, set `revokedKeys=<old signing key id>`.
4. Put the new private key into the secret `MODL_RELEASE_SIGNING_KEY`, then tag the release.
5. The `sign` job stops: the release revokes a key and has no recovery signature. Download `manifest.json` from the run's `modl-manifest` artifact (kept 14 days, the deadline for the next steps).
6. On the offline machine, sign exactly those bytes: `openssl pkeyutl -sign -rawin -inkey recovery.pem -in manifest.json | base64 -w0`, and take the key id: `openssl pkey -in recovery.pem -pubout -outform DER | sha256sum | cut -c1-16`.
7. Set the variable `MODL_RELEASE_RECOVERY_SIGNATURE` of the `release-signing` environment to `<key id> <signature>` and re-run the failed jobs. The `sign` job checks the signature against the manifest and the listed recovery key and adds it to `signatures.txt`; `./gradlew releaseEnvelope` then puts it in the envelope's legacy `keyId` and `signature` fields (so rc.1 still reads the release) and keeps the signing signature in `signatures`.
8. Delete the variable once the release is published.

Installs record the revocation when they verify the recovery release, and from then on refuse releases signed only by the old key. Discovery reads only the newest release, so an install that does not check while the recovery release is the newest never sees the revocation; it reports the next release as signed with a key it does not know and needs the new jar by hand, and until then it still trusts the old key.

## rc.1 compatibility shims

`rc1-compat.txt` lists everything that exists only so `3.0.0-rc.1` can still read releases, punishment details, and recovery signatures, or so that 3.0.0 still reads the AI usage counters and ticket assignments rc.1 stored and still opens the invitation links it sent; when rc.1 is retired, remove every listed item together with the list. Each line is a repository path alone (the whole file is a shim) or a path, one space, and text that must occur in that file (the shim inside it). `./gradlew verifyCompatibilityShims` (part of `check`) reads every `releases/<name>-compat.txt` and fails when a listed path or text is gone, and when a file git sees mentions the name (`rc1`, `Rc1`, or `RC1`, in its path or its text) without being listed. CI runs the Java build whenever a changed file mentions the name in any case, wherever it lives.
