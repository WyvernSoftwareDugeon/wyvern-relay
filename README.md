# WYVERN // RELAY

**Every signal. Every distance.**

A push-to-talk communications platform by Wyvern Systems Group LLC: press and
hold to talk, and everyone on your channel hears you.

> **Status: pre-alpha.** There is **no audio yet**. Today you can sign in with
> a display name, see talk channels ("frequencies"), and join or leave them.
> Push-to-talk audio is the next phase. Sign-in is development-only and all
> data lives in memory, so do not use this for real communication.

## What works today

| Area | Works now | Not yet |
| --- | --- | --- |
| Backend (The Keep) | Health check, version, dev sign-in, list / join / leave frequencies, tests | Audio, real accounts, storage, TLS |
| Android app | Backend status, sign-in, frequency list with join / leave | Push-to-talk button, audio, background use |
| Infrastructure | Runs on one PC, local only | Hosting, CI |

Everything in the "Works now" column has automated tests and was checked on
the Android emulator.

## How it fits together

```
 Android app  ──HTTP (debug: 10.0.2.2)──▶  The Keep (Go)
 sign-in, frequencies                       dev sign-in tokens
                                            frequencies (in memory)
```

See the [architecture overview](docs/architecture/overview.md) for what is
built and what is planned.

## Repository layout

| Path | What it is |
| --- | --- |
| [`backend/`](backend) | Go backend. `cmd/keep` is the server; `internal/` holds auth, squadrons and frequencies |
| [`android/`](android) | Android app: Kotlin, Jetpack Compose, minSdk 26, targetSdk 37 |
| [`docs/`](docs) | Roadmap, architecture, AI-assistance note |
| `command-deck/`, `dungeon/`, `sentinel/`, `deploy/` | Reserved for later components, empty for now |

## Run it locally

### Requirements

- Go 1.27 or newer
- Android Studio with an Android 17 (API 37) emulator
- Windows, macOS or Linux (commands below are PowerShell)

### 1. Start the backend

```powershell
cd backend
go run ./cmd/keep
```

It listens on `127.0.0.1:8090` (local only). To use another address, set
`KEEP_ADDR` first, for example `$env:KEEP_ADDR = "127.0.0.1:9000"`.

Quick check, in a second window:

```powershell
Invoke-WebRequest http://127.0.0.1:8090/healthz -UseBasicParsing
```

### 2. Run the app on the emulator

Open `android/` in Android Studio and press Run, or from the command line:

```powershell
cd android
.\gradlew.bat installDebug
```

On first launch the app asks to find **nearby devices**. Allow it: Android 17
treats the emulator's route to your PC (`10.0.2.2`) as the local network.
Then the header shows **Keep: online**, and you can sign in and join
frequencies.

## Tests

```powershell
cd backend; go test ./...
```

```powershell
cd android; .\gradlew.bat testDebugUnitTest
```

## API (development)

All `/v1` routes except sign-in need `Authorization: Bearer <token>`.

| Method and path | Purpose |
| --- | --- |
| `GET /healthz` | Returns `ok` |
| `GET /version` | `{"version": "..."}` |
| `POST /v1/session` | Body `{"displayName": "..."}`, returns `{"token", "user"}` |
| `GET /v1/me` | The signed-in user |
| `GET /v1/frequencies` | All frequencies with member count and whether you joined |
| `POST /v1/frequencies/{id}/join` | Join a frequency |
| `POST /v1/frequencies/{id}/leave` | Leave a frequency |

Tokens are lost when the backend restarts; the app then asks you to sign in
again.

## Roadmap

1. **Foundation**: done
2. **Walking skeleton**: app and backend talk; CI still to come
3. **Channels and sign-in**: done (development sign-in)
4. **Push-to-talk audio**: next
5. **Hardening**: real auth, TLS, storage, hosting

Details: [docs/ROADMAP.md](docs/ROADMAP.md)

## Contributing and AI assistance

Engineering rules for people and AI coding assistants are in
[AGENTS.md](AGENTS.md). Parts of this project are written with AI help; see
[docs/AI_ASSISTANCE.md](docs/AI_ASSISTANCE.md). All commits are signed.

## License

Copyright © 2026 Wyvern Systems Group LLC. All rights reserved. The source is
published for viewing only; see [LICENSE](LICENSE).
