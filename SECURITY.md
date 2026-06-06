# Security Policy

## Reporting a vulnerability

Please **do not** open a public issue for security problems.

Use GitHub's private vulnerability reporting on this repository
(*Security → Report a vulnerability*). You can expect an acknowledgement within a week.

## Scope

Anything that violates the guarantees described in [docs/THREAT_MODEL.md](docs/THREAT_MODEL.md)
is in scope — in particular:

- recovering vault contents without the passphrase
- KDF/format downgrade or tampering that goes undetected
- plaintext secrets reaching disk (including temp files, logs, or crash dumps written by Stash)
- nonce reuse or other cryptographic misuse

Things the threat model explicitly excludes (malware on an unlocked machine, clipboard
managers, swap) are out of scope, but documentation gaps about them are welcome as issues.

## Supported versions

Pre-1.0: only the latest release receives fixes.
