# Architecture overview

Status: pre-alpha. This page separates what **exists today** from what is
**planned**. Nothing planned should be read as working.

## What exists today

```
Android app (Compose)                 The Keep (Go backend)
com.wyvernsystems.relay               backend/cmd/keep
status screen          --HTTP-->      GET /healthz -> "ok"
"Keep: online/offline"  (debug,       GET /version -> {"version": ...}
                        10.0.2.2)     listens on KEEP_ADDR
                                      (default 127.0.0.1:8090)
```

The only connection is a health check every 5 seconds from debug builds on
the emulator. Release builds have no backend address yet and show
"Keep: not configured".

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
| `backend/internal/auth` | Sign-in and tokens (proposed) |
| `backend/internal/squadrons` | Groups of users (proposed) |
| `backend/internal/frequencies` | Talk channels (proposed) |
| `backend/internal/firelink` | Real-time connection to clients (proposed) |
| `backend/internal/dragonsbreath` | Audio handling and relay (proposed) |
| `android/` | Android client (exists, skeleton) |
| `command-deck/` | To be decided (possibly an admin console) |
| `dungeon/` | To be decided |
| `sentinel/` | To be decided (possibly monitoring) |
| `deploy/` | Docker, Kubernetes and Terraform, unused until hosting is approved |

## Principles

- Smallest thing that works first; add infrastructure only when needed.
- Local development by default.
- Secrets never live in the repository.
