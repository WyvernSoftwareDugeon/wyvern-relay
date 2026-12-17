# Architecture overview

Status: pre-alpha. This page separates what **exists today** from what is
**planned**. Nothing planned should be read as working.

## What exists today

```
Android app (Compose)                 The Keep (Go backend, backend/cmd/keep)
com.wyvernsystems.relay               listens on KEEP_ADDR (default 127.0.0.1:8090)
                                      
status header    ---GET /healthz--->  health + version
sign-in screen   ---POST /v1/session  internal/auth: dev tokens (memory)
frequency list   ---GET/POST /v1/frequencies...
                                      internal/frequencies: channels and
                                      members (memory); internal/squadrons
```

Debug builds on the emulator reach the PC at `10.0.2.2` over plain HTTP.
Release builds have no backend address yet and show "Keep: not configured".
Sign-in is development-only: a display name gets a random token, with no
password. Everything is in memory and resets when the server restarts.

## Planned shape

```
 Android app  --HTTPS (REST)-->  The Keep  --->  storage (later)
  hold-to-talk                    auth, squadrons, frequencies
              <==WebSocket====>   floor control, audio relay
                (control + audio)
```

- **Client (`android/`)**: sign-in, frequency list, hold-to-talk button.
  Captures mic audio, encodes it (Opus), and sends it while the button is
  held. Plays audio received from others.
- **The Keep (`backend/cmd/keep`)**: the single server process. Starts as one
  binary running locally; no cloud infrastructure until it is needed and
  approved.
- **Floor control**: one talker per frequency at a time. The server grants
  and releases the floor; clients show who is talking.
- **Audio relay**: the server forwards audio frames from the talker to the
  other members of the frequency. A plain WebSocket relay comes first because
  it is the simplest thing that works; WebRTC is an option later.

## Component folders

Roles marked *proposed* are best guesses from the folder names and still need
to be confirmed.

| Folder | Role |
| --- | --- |
| `backend/cmd/keep` | The Keep: the backend server (exists) |
| `backend/internal/auth` | Dev sign-in and tokens (exists) |
| `backend/internal/squadrons` | Groups that own frequencies (exists, one built-in) |
| `backend/internal/frequencies` | Talk channels and members (exists) |
| `backend/internal/firelink` | Live WebSocket connections: updates, floor messages, audio relay (exists) |
| `backend/internal/dragonsbreath` | Floor control: one talker per frequency, 60 s limit (exists) |
| `android/` | Android client (exists: sign-in, frequencies, push-to-talk) |
| `command-deck/` | To be decided (possibly an admin console) |
| `dungeon/` | To be decided |
| `sentinel/` | To be decided (possibly monitoring) |
| `deploy/` | Docker, Kubernetes and Terraform, unused until hosting is approved |

## Principles

- Smallest thing that works first; add infrastructure only when needed.
- Local development by default.
- Secrets never live in the repository.
