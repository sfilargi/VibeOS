# Bouncy Castle Argon2 (for VibePass)

Owner 2026-12-23: Bitwarden password-protected exports use the account's KDF (sdk-internal
`bitwarden-exporters/src/export.rs`: `client.internal.get_kdf()`), and Argon2id is in neither AOSP's Bouncy
Castle nor anywhere else in the tree. Decision: "Add Argon2" from upstream Bouncy Castle, pinned source, no binaries.

AOSP ships Bouncy Castle **1.77** (`external/bouncycastle/bouncycastle.version`) without the Argon2 files. These
five files are copied **unchanged** from the same release, so they link against AOSP's copy
(`bouncycastle-unbundled`, in the original `org.bouncycastle` package) for everything else they use:

- upstream: https://github.com/bcgit/bc-java, tag `r1rv77`, commit `f1367f0b89962b29460eea381a12063fa7cd2428`,
  path `core/src/main/java/` (also pinned in `../../ref/sources.tsv` as `bouncycastle`)
- licence: MIT (`LICENSE.html`, upstream's file)

| file | sha256 |
|---|---|
| src/org/bouncycastle/crypto/generators/Argon2BytesGenerator.java | ef4caff8e7ea11447598cad3a3a12321440d8200a5cd24f82919025ab08b22f1 |
| src/org/bouncycastle/crypto/params/Argon2Parameters.java | d801315e02435fb8e7dae69e8c56d6c39049789432b1d3ae7ff03d9ef3872c95 |
| src/org/bouncycastle/crypto/digests/Blake2bDigest.java | e8edca40441cd4cead4c90d7eb8fe46c8e7896d7f063a23b0219ba3e84d6b302 |
| src/org/bouncycastle/crypto/PasswordConverter.java | ee9fffb5425da1a02bfe9d2ea2739a17397728ce4733e33f10c87efa36f7e174 |
| src/org/bouncycastle/crypto/CharToByteConverter.java | 1b580ac0dfe276edd1179ef02fe7f600acfebab0c885541a30e87e1c219adf89 |
| LICENSE.html | edbbb10380b1271998b867a2e36b1cbee226e03d438726e1a91f80c5dde11849 |

To update: move to the release AOSP's Bouncy Castle moves to, copy the same files from that tag, update the table.
`tests/run.sh` checks the RFC 9106 Argon2id test vector.
