# Stash Threat Model

Stash protects **secrets at rest on a developer machine**. This document states exactly what
that means — and what it does not. Overclaiming is worse than honesty.

## Protected against (in scope)

| Threat | Mitigation |
|---|---|
| Vault file theft (stolen laptop, leaked backup, synced to cloud) | Argon2id (64 MiB, t=3, p=1, 16-byte salt) → AES-256-GCM with a 256-bit key. Brute force is gated by the memory-hard KDF and your passphrase strength. |
| Tampering with the vault file | GCM authentication tag covers the ciphertext **and** the header (format version, KDF params, nonce) as associated data. Any modification — including a KDF-parameter downgrade — fails decryption. |
| Torn/corrupted writes | Atomic save: write temp file → fsync → rename; previous version kept as `.bak`. |
| Other local users reading the vault | Created with `rw-------` (vault) and `rwx------` (`~/.stash`) on POSIX systems. |
| Accidental `git commit` of secrets | Secrets exist on disk only inside the encrypted vault; the repo's `.gitignore` and CI reject vault-like files. |
| Passphrase leaking via process listings | The passphrase is never accepted as a command-line argument — only stdin, `$STASH_PASSPHRASE` (discouraged, see below), or an interactive no-echo prompt. |

## NOT protected against (out of scope)

| Threat | Why |
|---|---|
| Malware / keyloggers on your machine | Anything that can read your keystrokes or memory while you unlock the vault wins. No local secret store can prevent this. |
| A root/admin adversary | Same. |
| Memory scraping while a command runs | Plaintext exists in process memory during a command. We zero key material promptly (see below), but cannot make the window zero. |
| Swap / hibernation files | The JVM does not `mlock` memory. Plaintext may be paged to disk by the OS. Use full-disk encryption (you should anyway). |
| Secrets handed to children by design | `stash run` puts variables in a child's environment; `stash export` hands them to your shell. That is the feature. The child/shell may leak them (e.g. `/proc/<pid>/environ`, shell history for things you paste). |
| Clipboard managers | `--copy` auto-clears after 20 s (only if the clipboard still holds our value), but clipboard *managers* keep history we cannot reach. Disable history for sensitive use, or prefer `stash run`. |
| ssh-agent memory | `stash ssh load` pipes the key to `ssh-add -` — it reaches the agent's memory, never disk. From there the agent's own threat model applies (agent forwarding, root). Use `--ttl` to bound exposure. |
| Weak master passphrase | Argon2id slows brute force; it cannot save "hunter2". Use `stash gen --passphrase`. |
| Dependency compromise | Mitigated, not eliminated: two runtime dependencies in core (Bouncy Castle, Jackson), versions pinned, Dependabot enabled. |

## Honest notes on JVM memory hygiene

The master passphrase and the derived AES key are kept in `char[]`/`byte[]` wrappers and
zeroed after use. On a JVM this is **best effort**:

- the GC may copy arrays during compaction, leaving stale copies;
- JIT-compiled code may spill values to registers/stack we can't reach;
- `javax.crypto` key objects hold internal copies that are not reliably destroyable.

Zeroing narrows the exposure window and defeats naive heap dumps; it is not a guarantee.
A typical CLI invocation lives for well under a second, which bounds the window in practice.

Secret *values stored in the vault* (passwords, env var values) additionally pass through the
JSON (de)serializer as immutable strings while a command runs. The defended boundary is the
encrypted file at rest, not process memory during execution.

## `$STASH_PASSPHRASE`

Supported for automation, **discouraged**: environment variables can be visible via
`/proc/<pid>/environ` to same-user processes, are inherited by every child process, and tend
to end up in shell profiles. Prefer `--passphrase-stdin`. The GUI facade uses stdin.

## Cryptographic choices

- **Argon2id** (RFC 9106), the OWASP-recommended memory-hard KDF; id-variant resists both
  side-channel and GPU attacks. Parameters are stored in the header and authenticated, so they
  can be raised in future versions without breaking old vaults.
- **AES-256-GCM** via the JDK provider (hardware-accelerated, ubiquitously reviewed).
- **Nonces**: 96-bit, freshly random per save, never reused with the same key; the NIST
  SP 800-38D random-nonce bound (~2^32 messages/key) is unreachable for a local vault. Changing
  the passphrase rotates salt and key entirely.
- **No homegrown crypto.** Implementation is verified against the Argon2 reference
  implementation's known-answer vectors in CI.
