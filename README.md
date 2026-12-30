# Bobiverse (Android)

A standalone companion for [Replicant Space](https://replicant.space): your fleet, the galaxy and
the event feed on your phone, in the look of [bobctl](https://github.com/osesantos/bobiverse), the terminal
command center it is ported from.

| Station | What it shows |
|---|---|
| **BRIDGE** | Each replicant: where it is (or which surge it is on), hull, task with countdown, stock there. Alerts, total stock, link status. |
| **FLEET** | Replicants and their devices, host first then by type: activity, location, hull gauge, resource, directive (`↳ CONTROLLER` on adopted devices), cargo, task. |
| **STARMAP** | Every star ever listed, at its real position (pinch to zoom, drag to pan), nearest first with light-year distances. A surge draws a dashed route with your `▲` moving along it. Explored stars open their system. |
| **COMMS** | The newest events as sentences; tap one for its full details. |
| **SYSTEM** | The orbit line (log scale), every body's details loaded on open: facts, resources, sites, devices and stock there. |

## Commands

Tap **⋯** on a vessel or device in FLEET, or **TRAVEL HERE** on a star (STARMAP) or a body (SYSTEM). The phone
sends the same commands as bobctl, built from the same catalogue: `app/src/main/assets/commands.json` is
bobctl's `internal/commands/testdata/commands.json`. To pick up new commands, regenerate it in bobctl
(`go test ./internal/commands -run Golden -update`) and copy it here; a test checks every example request.

| Today | Commands |
|---|---|
| Vessel | `travel` (to a body or another star), `scan` |
| Device | `deploy`, `stow`, `recall`, `start_mining`, `retarget`, `deactivate`, `travel`, `scan`, `search`, `repair` (only those its `available_commands` lists) |

The same safety rules as bobctl: **safe** commands show the exact request and wait for one confirm; **costly**
ones run the game's dry run first and show it; **irreversible** ones need the target code typed. A command is
sent once, never retried (not even a silent reconnect), and a double tap cannot send it twice. Commands go
through their own budget (50 a minute, bursts of 3); a 429 pauses them until Retry-After.

AMI controllers, missions and transport, and printing come in later milestones.

## Alerts

While the app is open, these raise a banner and land in BRIDGE's alert list: impact warnings, device trouble
(hub destroyed, devices halted, teleport failed, any hull below 35%), missions found or completed, your vessel
arriving, sites depleted, new messages. Opening the app never replays old events.

There is no background work: when the app is not visible it makes no requests at all.

## Safety

- **Commands only on purpose**: every send passes a review screen; see Commands.
- **Your API key** is encrypted with an AES key held by the Android Keystore; only the ciphertext is stored,
  and it is excluded from backups and device transfers. It is never logged.
- **Rate limits.** Every read shares one budget: 100 a minute (the API allows 120), bursts of 10. A 429 pauses
  every read until its Retry-After. Responses are cached with bobctl's lifetimes.
- **Tests never reach the real API**: every test client goes through a loopback-only guard.

## Install on a phone (sideload)

```
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open **Bobiverse** and paste your API key.

## Build and test

```
./gradlew testDebugUnitTest   # JVM + Robolectric/Compose tests
./gradlew lintDebug
```

Needs JDK 21 (see `mise.toml`) and the Android SDK (`local.properties` → `sdk.dir`).

The data layer is tested against bobctl's own fixtures and event catalogue, so both clients read the API alike.
