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

| # | Iteration | Done when |
| --- | --- | --- |
| 3.1 | Data model: user, squadron (group), frequency (channel), in memory | Unit tests pass |
| 3.2 | Dev-only sign-in: device registers with a display name, gets a token | Token required on protected endpoints; tests pass |
| 3.3 | Frequencies API: list, join, leave | Tests pass; callable from the app |
| 3.4 | App screens: sign-in and channel list | Works on the emulator against the local backend |

## Phase 4: Push-to-talk audio

Goal: press and hold to talk; everyone on the frequency hears it.

| # | Iteration | Done when |
| --- | --- | --- |
| 4.1 | Real-time connection: WebSocket between app and backend | Connects, reconnects, and shows state in the app |
| 4.2 | Floor control: only one talker per frequency at a time | Tests cover grant, release, and contention |
| 4.3 | Capture and playback: mic capture, Opus encode/decode | Local loopback works on a device |
| 4.4 | Relay: backend forwards audio to frequency members | Two emulators or devices hear each other |
| 4.5 | PTT button UX: hold-to-talk, talk/receive indicators | Usable on a real phone |

## Phase 5: Hardening (before anyone outside the project uses it)

- TLS everywhere, real authentication, rate limiting
- Persistent storage (decision needed)
- Hosting choice and cost estimate. **Ask first**: no paid infrastructure
  without explicit approval
- Background audio and Android foreground service rules
- Privacy review: what is stored, for how long

## Open decisions

- Audio transport: plain WebSocket relay first (simplest), WebRTC later if
  latency or NAT traversal needs it
- Database for Phase 5
- What `command-deck`, `dungeon` and `sentinel` will be (see the
  architecture overview)
