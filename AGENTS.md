# Engineering rules for WYVERN // RELAY

These rules apply to everyone who changes this repository, people and AI coding
assistants alike. If a rule here conflicts with a request, stop and ask.

## Project status

Pre-alpha. Nothing is operational yet. Never describe a feature as working
unless it is built, tested, and verified on a real build.

## Layout

| Path | What it is |
| --- | --- |
| `backend/` | Go services. `cmd/keep` is the server entry point (health check on `127.0.0.1:8090`). |
| `android/` | Android app, Kotlin + Jetpack Compose, package `com.wyvernsystems.relay`, minSdk 26. |
| `command-deck/`, `dungeon/`, `sentinel/` | Reserved component folders, empty for now. |
| `deploy/` | Docker, Kubernetes and Terraform, empty for now. |
| `docs/` | Architecture and project documentation. |

## Change safety

- **Safe to change:** local code, docs and tests; local builds; local commits.
- **Ask first:** pushing, merging, force pushing, deleting branches or files
  others may rely on, publishing anything, changing GitHub or account settings,
  and anything that costs money or creates cloud infrastructure.
- Make one small change at a time and explain it in plain language.

## Git

- Every commit must be signed (SSH signing is set up locally).
- Use Conventional Commit messages: `feat(scope): ...`, `fix(scope): ...`,
  `chore: ...`, `docs: ...`.
- Keep commits focused on one change.

## Secrets and credentials

- Never commit secrets: passwords, API keys, tokens, signing keys, keystores
  (`*.jks`, `*.keystore`), `.env` files, or `android/local.properties`.
- Use local, ignored files or environment variables for secrets.
- Check a diff for secrets before committing.

## Infrastructure and cost

- Prefer local development. Do not add paid services, cloud resources or new
  infrastructure without explicit approval.
- Do not add a dependency unless it is needed; say why when adding one.

## Building and testing

- Backend: `cd backend; go build ./...; go test ./...`
- Android: `cd android; .\gradlew.bat assembleDebug` (unit tests: `.\gradlew.bat test`)
- Report what was actually run and its result. If a check could not be run,
  say so.

## AI assistance

AI coding assistants may be used in this project. A person reviews and
approves every change before it is pushed. AI-assisted commits carry a
`Co-Authored-By` trailer.
