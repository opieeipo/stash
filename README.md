<p align="center">
  <img src="docs/assets/logo.png" alt="Stash" width="260">
</p>

# Stash

**A local-first, encrypted manager for development environments.**

Developers juggle multiple environments — work staging, the personal VPS, that client's
Kubernetes cluster — and each one drags along environment variables, credentials, SSH keys,
kubeconfigs, and "how do I get in again?" notes. Existing tools each solve one slice
(`pass` for passwords, `direnv` for env vars, SOPS for files, Doppler for teams-in-the-cloud).
Stash makes the **environment** the first-class unit and keeps everything in **one encrypted
file on your machine**.

> ⚠️ **Status: alpha.** The vault format is stable, the crypto is deliberately boring
> (Argon2id + AES-256-GCM), but this project has not yet had an independent security audit.
> Read the [threat model](docs/THREAT_MODEL.md) before trusting it with production secrets.

## What goes in an environment

| Thing | Command |
|---|---|
| Environment variables (secret or not) | `stash set staging DB_URL=...` |
| Credentials (user/password + fields) | `stash cred add staging registry --user robot` |
| Secure notes | `stash note add staging runbook "..."` |
| Config files (kubeconfig, .npmrc, certs) | `stash file add staging kube --path ~/.kube/config` |
| SSH keys (generate, import, agent) | `stash ssh gen staging deploy` |

Plus a password/passphrase generator: `stash gen`, `stash gen --passphrase`, and clipboard
copy with auto-clear: `stash get staging API_KEY --copy`.

## Quickstart

```console
$ stash init
New master passphrase: ********

# Or with a second factor: a keyfile on a USB stick. The passphrase alone
# can then never open the vault — and losing every copy of the keyfile
# makes the vault permanently undecryptable. Keep a backup copy.
$ stash init --keyfile /Volumes/USBSTICK/stash.key
$ stash env list --keyfile /Volumes/USBSTICK/stash.key   # or export STASH_KEYFILE=...

$ stash env create staging --desc "Client staging cluster"
$ stash set staging DB_URL=postgres://staging-db:5432/app
$ stash set staging DB_PASSWORD=s3cr3t --secret

# Inject into a one-off process — secrets never touch disk or your shell
$ stash run -e staging -- npm start

# Or load into the current shell
$ eval "$(stash export staging)"

# Generate a password / diceware passphrase
$ stash gen --length 32
$ stash gen --passphrase --words 6

# SSH keys: generate in the vault, hand to ssh-agent on demand — never on disk
$ stash ssh gen staging deploy --comment deploy@staging   # prints the public key
$ stash ssh load staging deploy --ttl 3600                # ssh-add for an hour
$ stash ssh export staging deploy >> remote:~/.ssh/authorized_keys

# Config files, encrypted at rest
$ stash file add staging kube --path ~/.kube/config
$ stash file get staging kube --out /tmp/kube.yaml        # written mode 600

# Copy a secret without ever displaying it; clipboard clears itself in 20s
$ stash get staging DB_PASSWORD --copy
$ stash cred get staging registry --copy
```

Everything lives in `~/.stash/vault.stash` — one Argon2id + AES-256-GCM encrypted file with
`600` permissions. Copy it anywhere; it is useless without your passphrase. `stash backup` /
`stash restore` move the encrypted file around, and every save keeps a `.bak` of the previous
version.

## Screenshots

<p align="center">
  <img src="docs/assets/screenshot-main.png" alt="Stash main window — environments with variables, credentials, notes, files, and SSH keys" width="720">
</p>
<p align="center">
  <img src="docs/assets/screenshot-unlock.png" alt="Stash unlock screen — vault file, optional keyfile second factor, passphrase" width="420">
</p>

## Install

**macOS (Homebrew):**

```console
brew tap opieeipo/stash
brew install opiestash        # CLI — installs the `stash` command
brew install --cask stash-gui # desktop app (Apple Silicon, signed + notarized)
```

> Heads-up: plain `brew install stash` installs an unrelated VPN tool that owns that name
> in homebrew/cask — hence `opiestash`. The command you get is still `stash`.

**Windows (Scoop):**

```console
scoop bucket add stash https://github.com/opieeipo/scoop-stash
scoop install stash                           # CLI (needs Java 21+, e.g. scoop install java/temurin-lts-jdk)
```

Or grab the [latest release](https://github.com/opieeipo/stash/releases/latest) directly:

| What | File | Needs |
|---|---|---|
| **CLI** | `stash-<version>-all.jar` | Java 21+ (`java -jar stash-*.jar`, alias it as `stash`) |
| **GUI** (macOS) | `Stash-GUI-<version>-macOS-arm64.dmg` | Nothing — Java runtime bundled |
| **GUI** (Windows) | `Stash-GUI-<version>-windows-x64.msi` | Nothing — Java runtime bundled |
| **GUI** (Linux) | `Stash-GUI-<version>-linux-amd64.deb` | Nothing — Java runtime bundled |

The GUI installers ship the CLI inside them. The installers are currently **unsigned**: on
macOS, right-click → Open the first time (Gatekeeper); on Windows, click through SmartScreen.

Or build from source (Java 21+):

```console
$ git clone https://github.com/opieeipo/stash && cd stash
$ ./gradlew build              # CLI jar in stash-cli/build/libs/
$ ./gradlew :stash-gui:run     # desktop app
```

Native CLI binaries (GraalVM, no Java needed) are planned.

## Scripting & GUI integration

Every command supports `--json` for machine-readable output and `--passphrase-stdin` to read
the master passphrase from stdin (never pass it as an argument — argv is visible to other
processes). Exit codes are a stable contract:

| Code | Meaning |
|---|---|
| 0 | OK |
| 1 | error |
| 2 | usage error |
| 3 | wrong passphrase / corrupted vault |
| 4 | vault not found |
| 5 | environment/entry not found |

The desktop GUI is exactly such a client: a JavaFX facade that drives this CLI as a
subprocess — it links no crypto and never opens the vault file itself.

## Desktop GUI

```console
$ ./gradlew :stash-gui:run
```

Unlock (or create) a vault, then manage environments, variables, credentials, notes, files,
and SSH keys visually. Secrets stay masked until you click *Reveal*; *Copy* uses the system
clipboard with a 20-second auto-clear; SSH keys can be generated and loaded straight into
your ssh-agent. The GUI finds the CLI via `-Dstash.cli.jar` / `$STASH_CLI_JAR`, `stash` on
PATH, or the dev build automatically.

## Security

- **At rest:** Argon2id (64 MiB, t=3) key derivation → AES-256-GCM. The file header (format
  version, KDF parameters) is bound into the GCM authentication tag, so parameter-downgrade
  tampering is detected.
- **Optional second factor:** a keyfile (`--keyfile`) mixed into key derivation as the Argon2
  secret input — something you know *plus* something you have. FIDO2 hardware keys
  (`hmac-secret`) are on the roadmap.
- **In use:** the master passphrase and derived key are held in zeroable buffers with a
  process-lifetime measured in milliseconds. JVM zeroing is best-effort; the
  [threat model](docs/THREAT_MODEL.md) is honest about what that does and doesn't buy you.
- **On disk:** vault and backups are created with `rw-------`; writes are atomic
  (temp file + rename) with automatic `.bak`.

Found a vulnerability? See [SECURITY.md](SECURITY.md). Format details:
[docs/VAULT_FORMAT.md](docs/VAULT_FORMAT.md).

## Project layout

- `stash-core` — domain model, crypto, vault format. No CLI/UI dependencies; this is the
  auditable surface.
- `stash-cli` — picocli command tree over the core.
- `stash-gui` — JavaFX desktop app. Depends on **neither** module above: it shells out to the
  CLI (`--json`, passphrase via stdin), so the crypto surface stays in one place.

## License

[Apache-2.0](LICENSE)
