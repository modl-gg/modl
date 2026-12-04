# libby

Vendored copy of [AlessioDP/libby](https://github.com/AlessioDP/libby), branch `gradle`, commit `19f6aca` (upstream has no release of this line). MIT, see [`LICENSE`](LICENSE). The plugin uses it to download and load its libraries from Maven Central.

Local changes:

- Removed transitive dependency resolution.
- Removed JSON configuration (`configureFromJSON`, the `configuration` package).
- Removed snapshot resolution (the `maven-metadata.xml` parser), every repository except Maven Central (`addMavenLocal`, `addSonatype`, `addJCenter`, `addJitPack`, and their constants), `RepositoryResolutionMode`, isolated loading through the manager (`Library` `isolatedLoad`/`loaderId`, the global and per-id isolated class loaders), and hex checksums (`Library.Builder.checksum(String)`, `Util.hexStringToByteArray`).
- A library with direct URLs (`Library.Builder.url`, the plugin's bundled proto) resolves only to them, never to a repository.
- `RelocationHelper` is `Closeable`; `retainOnly` closes the relocation tools' class loader, and a later relocation opens a new one.
- Relocation tooling: ASM 9.11.1 (upstream 9.10.1), `jar-relocator` 1.7.
- `download.ArtifactDownloader`, also used for the embedded server's libraries: streams to a temporary file while hashing, verifies SHA-256, refuses a body larger than the expected size (before reading it when its announced length is larger), moves into place atomically, retries 3 times per URL with backoff (`RetryPolicy`; a body that ends before its announced length counts as a network failure), disconnects failed exchanges, stops on interrupt, and disables URL caches so `jar:` URLs do not pin a replaced plugin jar.
- `Library.Builder.size(long)` caps a library's download at its pinned size; the relocation tools and the Java agent carry their sizes.
- A cached library is reused only while it matches its checksum; relocated copies are keyed by checksum and relocations, written through a forced temporary file and an atomic move, and reused only while they match the SHA-256 recorded beside them (`<relocated>.sha256`), else relocated again.
- `ClassLoaderHelper` reaches `sun.misc.Unsafe` only by reflection, so libby compiles with `--release 8`.
- `LibraryManager.retainOnly(Collection<Library>)` deletes every other file in the library directory except the relocation tooling and the Java agent (`ClassLoaderHelper.AGENT_LIBRARIES`).

Build: `./gradlew -p libs/libby build`. The root build includes it as `:libs:libby:libby-*`.
