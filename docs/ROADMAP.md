# Roadmap

WYVERN // RELAY is pre-alpha. This roadmap is a plan, not a status report:
an item is only done when it has been built and verified.

Work happens in small iterations. Each one has a clear "done when" check and
ends with a signed commit.

## Phase 1: Foundation (finishing now)

- [x] Repository, license, signed commits
- [x] Backend module with `/healthz` (The Keep)
- [x] Android Compose app skeleton builds (`assembleDebug`)
- [x] Engineering rules (`AGENTS.md`)
- [x] Architecture overview (`docs/architecture/overview.md`)
- [x] AI-assistance disclosure (`docs/AI_ASSISTANCE.md`)
- [x] Android emulator available locally (Medium Phone, API 37)

## Phase 2: Walking skeleton

Goal: the app and the backend talk to each other, and every push is
built automatically.

| # | Iteration | Done when | Status |
| --- | --- | --- | --- |
| 2.1 | Backend tests: Go tests for `/healthz` | `go test ./...` passes | Done |
| 2.2 | Backend config: `KEEP_ADDR` env var, default `127.0.0.1:8090` unchanged | Server starts with defaults and with overrides | Done |
| 2.3 | App shows backend status: "Keep: online/offline" calling `/healthz` (emulator reaches the PC at `10.0.2.2`) | Seen on the emulator with the backend running and stopped | Done |
| 2.4 | CI: GitHub Actions builds and tests backend and Android on each push (free for public repos) | Workflow passes on GitHub. **Ask first** before adding | Not started |
| 2.5 | Versioning: app shows `versionName` (0.1.0); backend serves `GET /version` (set with `-ldflags "-X main.version=..."`) | Version visible in app and from `/version` | Done |

Note: Android 17 (API 37) blocks local network access by default, and the
emulator's route to the PC counts. Debug builds declare and ask for
`ACCESS_LOCAL_NETWORK` (shown as "nearby devices"); release builds don't.

## Phase 3: Channels and identity (no audio yet)

Goal: users can see and join talk channels ("frequencies").

| # | Iteration | Done when | Status |
| --- | --- | --- | --- |
| 3.1 | Data model: user, squadron (one built-in, "Wyvern"), frequency (Alpha, Bravo, Command), in memory | Unit tests pass | Done |
| 3.2 | Dev-only sign-in: display name in, random bearer token out (`internal/auth`) | Token required on protected endpoints; tests pass | Done |
| 3.3 | Frequencies API: `GET /v1/frequencies`, `POST /v1/frequencies/{id}/join` and `/leave` | Tests pass; callable from the app | Done |
| 3.4 | App screens: sign-in and frequency list with join / leave; expired session returns to sign-in | Works on the emulator against the local backend | Done |

Known limits, on purpose for now: no passwords, tokens and memberships are
lost on restart, one squadron only, no way to create frequencies. The app
keeps the token in memory only.

## Phase 4: Working walkie-talkie

Goal: press and hold to talk; everyone tuned to the frequency hears it, and
everyone sees who is talking, live.

Status: **done**. All five iterations are built and tested, and were checked on
the Android emulator against test radios on the same PC. Not yet tried
between two real phones.

| # | Iteration | Done when |
| --- | --- | --- |
| 4.1 | Live updates (Firelink): one WebSocket per device; member counts and "who's tuned in" update instantly, no Refresh | Tests pass; two clients see each other's changes |
| 4.2 | Floor control (Dragon's Breath): one talker per frequency, 60 s talk limit, released on let-go or disconnect | Tests cover grant, deny, release, timeout, disconnect |
| 4.3 | Audio relay: talker's audio frames forwarded to everyone else tuned in | Tests show frames reach listeners and not the talker or other frequencies |
| 4.4 | App: channel screen, hold-to-talk button, talker indicator, busy tone when someone else has the floor | Works on the emulator against the local backend |
| 4.5 | App: microphone capture and playback | Audio frames flow both ways on the emulator |

Audio format for this phase: uncompressed 16 kHz mono (about 256 kbit/s).
That is fine on Wi-Fi and keeps the first version simple. Compression (Opus)
comes in Phase 6. Audio goes over the same WebSocket as everything else, not
WebRTC; WebRTC is only worth its complexity if latency or networks demand it.

## Phase 5: Reliable and persistent

| # | Iteration | From idea |
| --- | --- | --- |
| 5.1 | Auto-reconnect after Wi-Fi drops or server restarts, with backoff | 6 |
| 5.2 | Saved data: small SQLite database for users, frequencies, memberships | 5 |
| 5.3 | Real sign-in: passwords or passkeys; tokens survive restarts | 4 |

## Phase 6: Field use

| # | Iteration | From idea |
| --- | --- | --- |
| 6.1 | Hardware PTT: volume key or Bluetooth headset button | 7 |
| 6.2 | Opus compression (about 10x less data) | |
| 6.3 | Message history: replay the last few transmissions on a frequency | 8 |
| 6.4 | Keep listening with the screen off (Android foreground service) | |

## Phase 7: Tooling and operations

| # | Iteration | From idea |
| --- | --- | --- |
| 7.1 | GitHub Actions: tests and builds on every push, badge in README. **Ask first** | 9 |
| 7.2 | Docker: one command starts the backend. **Ask first** | 10 |
| 7.3 | Sentinel: Prometheus metrics, local Grafana dashboard (users online, talk time, latency) | 11 |
| 7.4 | Dungeon: simulator of fake users that join and talk, for load tests | 12 |

## Phase 8: Hardening (before anyone outside the project uses it)

- TLS everywhere, rate limiting
- Hosting choice and cost estimate. **Ask first**: no paid infrastructure
  without explicit approval
- Privacy review: what is stored, for how long

## Open decisions

- Database choice is SQLite unless hosting needs change it (Phase 5)
- What `command-deck` will be (see the architecture overview)
