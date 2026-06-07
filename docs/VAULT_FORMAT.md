# Stash Vault File Format (version 1)

A vault is a single binary file, default `~/.stash/vault.stash`. All multi-byte integers are
**big-endian**.

## Layout

| Offset | Size | Field | Value (v1) |
|---:|---:|---|---|
| 0 | 6 | Magic | ASCII `STASH\0` (`53 54 41 53 48 00`) |
| 6 | 2 | Format version (u16) | `1` |
| 8 | 1 | KDF id (u8) | `1` = Argon2id; `2` = Argon2id + keyfile (SHA-256 of the keyfile as the RFC 9106 secret input) |
| 9 | 1 | AEAD id (u8) | `1` = AES-256-GCM |
| 10 | 1 | Argon2 version (u8) | `0x13` |
| 11 | 4 | Argon2 memory, KiB (u32) | default `65536` |
| 15 | 4 | Argon2 iterations (u32) | default `3` |
| 19 | 1 | Argon2 parallelism (u8) | default `1` |
| 20 | 1 | Salt length (u8) | `16` |
| 21 | 16 | Salt | random per key |
| 37 | 1 | Nonce length (u8) | `12` |
| 38 | 12 | GCM nonce | random per save |
| 50 | 4 | Ciphertext length (u32) | N |
| 54 | N | Ciphertext + 16-byte GCM tag | |

## Authentication (AAD)

Bytes **0–49 inclusive** (everything before the ciphertext-length field) are passed to
AES-GCM as associated data. Consequences:

- the magic, format version, and all KDF parameters are tamper-evident;
- an attacker cannot lower the Argon2 cost ("downgrade") or alter the salt/nonce without
  decryption failing;
- a wrong passphrase and a tampered file are indistinguishable (both fail the tag check) —
  the CLI says so explicitly.

## Key derivation

`key = Argon2id(passphrase, salt, m, t, p)`, 32-byte output, used as the AES-256 key. With
KDF id `2`, the SHA-256 digest of the keyfile is additionally supplied as the Argon2 secret
(pepper) input; the KDF id byte is covered by the AAD, so converting a keyfile vault header
to id `1` is tamper-evident rather than a downgrade.
Parameters are read from the header, so future defaults can rise while old vaults stay
readable. `stash change-passphrase` generates a fresh salt (hence a fresh key) and re-encrypts.

## Payload

The plaintext is UTF-8 JSON describing the vault (environments → entries). It carries its own
`schemaVersion` field, versioned **independently** of the binary framing above: framing changes
bump the u16 at offset 6; payload-structure changes bump `schemaVersion`. Entry objects carry a
`type` tag (`env`, `cred`, `note`, `file`, `ssh`); tags are append-only. Binary entry content
(files, private keys) is embedded as base64. Readers ignore unknown JSON fields.

## Write protocol

1. Serialize payload → encrypt with a **fresh random nonce** under the current key.
2. Write to `<vault>.tmp`, created `rw-------`, then `fsync`.
3. Copy the existing vault to `<vault>.bak`.
4. `rename(2)` the temp file over the vault (atomic within the same directory).

A crash at any step leaves a valid previous vault (possibly plus a stale `.tmp`, which is
ignored and overwritten on the next save).

## Versioning policy

Readers MUST refuse unknown format versions, KDF ids, and AEAD ids (the registries exist so
e.g. XChaCha20-Poly1305 could become AEAD id 2 in a future major version). Readers MUST refuse
a payload `schemaVersion` greater than they support.
