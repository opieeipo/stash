# Contributing to Stash

Thanks for your interest! A few ground rules keep a security tool reviewable:

## Principles

1. **Boring crypto only.** Argon2id, AES-GCM, `SecureRandom` — via Bouncy Castle's lightweight
   API and the JDK. No homegrown primitives, no exotic modes, no new crypto dependencies
   without prior discussion in an issue.
2. **`stash-core` stays small.** The core module is the auditable surface: no CLI, UI, logging,
   or network dependencies. Anything user-facing belongs in `stash-cli`.
3. **The vault format and `--json` output are contracts.** Changes to either need a format/schema
   version bump and an explicit discussion. Never change existing JSON type tags or exit codes.
4. **Never commit secrets.** No real vaults, keys, or `.env` files — tests generate throwaway
   vaults in temp directories. CI fails the build if a vault-like file is committed.

## Workflow

```console
$ ./gradlew build          # compile + all tests
```

- Java 21, Gradle wrapper included (`./gradlew`).
- Add tests for what you change: round-trip tests for format changes, known-answer vectors for
  anything crypto-adjacent, CLI integration tests for command behavior.
- Keep PRs focused; security-relevant changes get extra scrutiny by design.

## Reporting bugs

Use GitHub issues — except vulnerabilities, which go through
[private reporting](SECURITY.md).
