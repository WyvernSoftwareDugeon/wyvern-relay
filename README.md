<p align="center">
  <img src="docs/images/banner.svg" alt="WYVERN // RELAY. Every signal. Every distance." width="100%">
</p>

<p align="center">
  <img alt="Status: pre-alpha" src="https://img.shields.io/badge/status-pre--alpha-orange">
  <img alt="App version 0.3.0" src="https://img.shields.io/badge/app-0.3.0-4f7cff">
  <img alt="Backend: Go 1.27" src="https://img.shields.io/badge/backend-Go%201.27-00ADD8?logo=go&amp;logoColor=white">
  <img alt="Android: Kotlin and Jetpack Compose" src="https://img.shields.io/badge/android-Kotlin%20%2B%20Compose-7F52FF?logo=kotlin&amp;logoColor=white">
  <img alt="Android API 26 to 37" src="https://img.shields.io/badge/Android%20API-26%E2%80%9337-3DDC84?logo=android&amp;logoColor=white">
  <img alt="Commits signed" src="https://img.shields.io/badge/commits-signed-2ea44f">
  <img alt="License: all rights reserved" src="https://img.shields.io/badge/license-all%20rights%20reserved-lightgrey">
</p>

A push-to-talk communications platform by Wyvern Systems Group LLC: press and
hold to talk, and everyone on your channel hears you.

> [!WARNING]
> **Pre-alpha.** Push-to-talk works between devices on the same network:
> tune in to a frequency, hold the button, and everyone else tuned in hears
> you. Sign-in is development-only, all data lives in memory, there is no
> encryption yet, and audio is uncompressed. Do not use this for real
> communication.

## Screenshots

Real screenshots from the Android emulator (API 37), app 0.2.0, talking to a
local backend. Screenshots of the 0.3.0 talk screen are still to come.

<table>
  <tr>
    <td align="center"><img src="docs/images/signin.png" alt="Sign-in screen: display name field and Sign in button, with Keep: online" width="250"></td>
    <td align="center"><img src="docs/images/frequencies.png" alt="Frequency list in light mode: Alpha joined with 3 members, Bravo and Command with Join buttons" width="250"></td>
    <td align="center"><img src="docs/images/frequencies-dark.png" alt="The same frequency list in dark mode" width="250"></td>
  </tr>
  <tr>
    <td align="center"><b>Sign in</b><br><sub>Pick a display name (dev only)</sub></td>
    <td align="center"><b>Frequencies</b><br><sub>Join or leave, live member counts</sub></td>
    <td align="center"><b>Dark mode</b><br><sub>Follows the system theme</sub></td>
  </tr>
</table>

## What works today

| Area | Works now | Not yet |
| --- | --- | --- |
| Backend (The Keep) | Dev sign-in, frequencies, live WebSocket connection, one-talker-at-a-time floor control with a 60 s limit, audio relay, tests | Real accounts, storage, TLS, compression |
| Android app | Sign-in, live frequency list, talk screen with hold-to-talk button, "who's talking" banner, busy tone, microphone and speaker | Auto-reconnect, hardware PTT key, listening with the screen off |
| Infrastructure | Runs on one PC, local only | Hosting, CI |

Everything in the "Works now" column has automated tests and was checked on
the Android emulator, talking to test radios on the same PC. It has not yet
been tried between two real phones.

### Using push-to-talk

1. Sign in with a display name.
2. Tap **Tune in** on a frequency.
3. **Hold** the big button to talk and let go to listen. If someone else is
   talking, the button shows **BUSY** and you hear a busy tone.
4. A transmission ends after 60 seconds, so one person can't hold the
   channel.

## How it fits together

**Today:**

```mermaid
flowchart LR
    subgraph Phone["Android app (Kotlin, Compose)"]
        S[Sign-in]
        F[Frequency list]
        C[Talk screen<br/>mic + speaker]
    end
    subgraph Keep["The Keep (Go backend)"]
        R[HTTP routes]
        L[Firelink<br/>live connections]
        D[Dragon's Breath<br/>floor control]
        A[(auth<br/>dev tokens)]
        Q[(frequencies<br/>+ squadrons)]
    end
    S -- "POST /v1/session" --> R
    F -- "WebSocket /v1/live" --> L
    C -- "WebSocket: control + audio" --> L
    R --> A
    R --> Q
    L --> D
    L --> Q
```

<sub>Debug builds reach the PC at `10.0.2.2:8090`. All data is in memory.</sub>

**How a push-to-talk press flows (built in Phase 4):**

```mermaid
sequenceDiagram
    participant T as Talker's phone
    participant K as The Keep
    participant L as Listeners on the frequency
    T->>K: Hold button: request the floor
    K-->>T: Floor granted (only one talker at a time)
    K-->>L: "Pilot is talking"
    loop While the button is held
        T->>K: Audio frames (20 ms, 16 kHz PCM)
        K->>L: Relay audio frames
    end
    T->>K: Release button
    K-->>L: Floor free
```

See the [architecture overview](docs/architecture/overview.md) for what is
built and what is planned.

## Repository layout

| Path | What it is |
| --- | --- |
| [`backend/`](backend) | Go backend. `cmd/keep` is the server; `internal/` holds auth, squadrons, frequencies, `firelink` (live connections) and `dragonsbreath` (floor control) |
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
It also asks for the **microphone**, which is only recorded while you hold
the talk button. Then the header shows **Keep: online · Live: connected**.

To try talking between two devices, run a second emulator or a phone on the
same network. A phone needs the backend on an address it can reach, for
example `$env:KEEP_ADDR = "0.0.0.0:8090"`, and the app's backend address
changed to match. That opens the server to your network, so only do it on a
network you trust.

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
| `GET /v1/live` | WebSocket for live updates, floor control and audio |

The live protocol is documented at the top of
[`backend/internal/firelink/hub.go`](backend/internal/firelink/hub.go). In
short: the device sends `tune`, `floor_request` and `floor_release` as JSON,
and sends audio as binary frames (16 kHz mono 16-bit PCM, 20 ms each) only
while it holds the floor. The Keep sends `frequencies`, `state` (who's tuned
in, who's talking), `floor_granted`, `floor_denied` and `floor_revoked`, and
relays the talker's audio to everyone else tuned in.

Tokens are lost when the backend restarts; the app then asks you to sign in
again.

## Roadmap

| Phase | What it delivers | Status |
| --- | --- | --- |
| 1. Foundation | Repo, signed commits, backend and app skeletons, engineering rules | ✅ Done |
| 2. Walking skeleton | App and backend talk; tests; versioning | ✅ Done (CI still to come) |
| 3. Channels and sign-in | Dev sign-in, frequencies, join and leave | ✅ Done |
| 4. Working walkie-talkie | Live updates, one talker at a time, push-to-talk voice | ✅ Done (emulator-tested) |
| 5. Reliable and persistent | Auto-reconnect, saved data, real sign-in | 🔜 Next |
| 6. Field use | Hardware PTT key, compressed audio, message history, screen-off listening | ⬜ Later |
| 7. Tooling | CI, Docker, Sentinel metrics, Dungeon load simulator | ⬜ Later |
| 8. Hardening | TLS, rate limits, hosting decision | ⬜ Later |

Details: [docs/ROADMAP.md](docs/ROADMAP.md)

## Contributing and AI assistance

Engineering rules for people and AI coding assistants are in
[AGENTS.md](AGENTS.md). Parts of this project are written with AI help; see
[docs/AI_ASSISTANCE.md](docs/AI_ASSISTANCE.md). All commits are signed.

## License

Copyright © 2026 Wyvern Systems Group LLC. All rights reserved. The source is
published for viewing only; see [LICENSE](LICENSE).
