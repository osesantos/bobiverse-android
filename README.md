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
| Vessel | `travel` (to a body or another star), `scan`, `print` (from BLUEPRINTS) |
| Device | every command its `available_commands` lists: movement, mining, transport (`collect`/`deposit` with stock rows), `repair`, AMI (`adopt`/`release` checklists, `launch`, `withdraw`, every directive), carriers (`attach` a device at the same location, `detach`), `compact`/`unfurl` (costly: offline for 30% of print time) |
| Settings | `taxi_on` / `taxi_off` on surge plates (a PATCH, offered by device type) |
| Infrastructure | autofactory `enqueue_print` / `dequeue_print` / `clear_queue`, hub `set_welcome_message` / `rename`, observatory `prospect` / `triangulate`, beacon `comment`, `decommission`, `replicate`, `change_owner`; vessel `teleport` / `transfer` |
| Asteroids and terraforming | `detect_object`, `detonate` (a vector charge; picks a found Kuiper object), terraformer `set_strength` / `set_direction`, `propulsor_mode`, `deflector_angle` (PATCH settings by device type) |
| Trading (GALAXY → SHOPS) | `buy` a trade at a shop; on your trade controller: `set_directive trade`, `create_trade` (escrow), `delete_trade` |
| Stations (GALAXY → STATIONS) | `accept_job` from a board, `complete_job`, `abandon_job` (reputation loss) |
| Megastructures (SYSTEM) | `contribute` your devices there (consumed), prefilled with the types still needed |
| NPC devices (SYSTEM → NEARBY) | replicant interface `research` (topics listed) and `upload`; equipment locker `retrieve` |

Irreversible ones (decommission, replicate, change_owner, teleport, transfer, research, upload, retrieve, clear_queue,
rename) need the target code typed. A device's popup reads its full status when it opens (print queue, upkeep, hub
grace, welcome message, attachments, link) and adds NETWORK for relays and hubs, TRAFFIC for beacons and RESEARCH for
interfaces.
| Missions | `resolve`, from a mission card |

The same safety rules as bobctl: **safe** commands show the exact request and wait for one confirm; **costly**
ones run the game's dry run first and show it; **irreversible** ones need the target code typed. A command is
sent once, never retried (not even a silent reconnect), and a double tap cannot send it twice. Commands go
through their own budget (50 a minute, bursts of 3); a 429 pauses them until Retry-After.

Printing is on BLUEPRINTS.

## Alerts and notifications

- **While the app is open:** alerting events raise a banner; BRIDGE lists the alerts of the **last 6 hours**, repeats
  merged ("arrived at HELKLEUS-BELT-1 ×3"), plus any hull below 35%.
- **While it is closed:** every 15 minutes (Android may stretch this under Doze) a background check reads your
  account and events and raises an Android notification for each new alert, at most 5 at a time plus a summary.
  Tapping one opens the right station. Nothing is ever notified twice, and installing never replays old events.
- **Off switch:** BRIDGE → LINK → *background alerts*. Off cancels the check, so the app makes no requests while closed.
- Alerting events: impact warnings, device trouble (hub destroyed, devices halted, teleport failed), missions found
  or completed, your vessel arriving, sites depleted, new messages.

## Inbox

COMMS → INBOX lists your messages newest first; the unread count (from the API's `X-Replicant-Space-Unread-Count`
header, so it costs nothing) shows on the tab and as ✉ in the title bar. Opening an unread message marks it read.

## Safety

- **Commands only on purpose**: every send passes a review screen; see Commands.
- **Background work only for alerts**, behind the off switch.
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

SYSTEM shows inbound asteroids as ☄ bodies: impact target and time, likelihood, thrust against what is needed, and your
non-vessel devices there that the impact would destroy. A Kuiper belt lists the objects detect_object found, with the
time left in their 24-hour window. A body with a terraform monitor gets a TERRAFORM panel from the latest
`terraform.status` event: each attribute with its trend and +24 projection, warnings, anomaly and what drives them.

GALAXY (formerly TRADE) is the last station: SHOPS (the relay network's directory, a shop's trades with BUY, or REMOVE on your own),
STATIONS (the twelve colony stations, influence and your reputation, the job board when a replicant is there, your job
with its deadline and the cooldown) and MEGA (the all-time contributors). A megastructure's body in SYSTEM shows its
progress and needs per device type.

Fixes and FTL (before M8):
- After a send the app refreshes every 3 s for 45 s, reading events past their cache. The fleet is read again as soon as a new device event arrives, or when a travel or print should have ended, instead
  of waiting for the cache (60 s for devices), so arrivals and progress match.
- SYSTEM (third tab) opens the system your first replicant is in; back lists every star you have something in.
- Places are picked with `< >` steppers: `location` and, on a planet, `lagrange` (L4 by default, `—` for the
  planet itself). A replicant's travel and the ferry route add a `system` row, starting at the current system and
  stepping out nearest first. Device travel, shuttle, delivery, consolidate, salvage and detonate stay in the system.
- Every other pick (resource and site for mining, repair target, research topic, scenario, recall…) is the same
  `name: < value >` stepper row. Device checklists (adopt/release), collect's amounts and free text stay as they are.
- FTL: `activate` a relay at L4/L5, `link_slingshot` to an empty matrix here, teleport picks slingshots here (with
  their capacity against the 80% needed) and empty matrices elsewhere; transfer picks empty matrices here.
- FLEET has a RELAY section per star with a relay or hub, listing your devices there to inspect and command.

Simulations and social (M8): a replicant interface (SYSTEM → NEARBY) offers `simulate` (pick the scenario, with its
entry cost and time limit, and your replicant there) and `abandon_simulation` (your running ones); both irreversible.
GALAXY → SIMS lists your runs and the scenario leaderboards (tap for the top ten), AWARDS ticks the achievements you
have by category and shows your reputation, PEOPLE searches the replicant directory and opens public profiles. Your
own profile is `edit_profile` in the vessel menu.

BobNet (COMMS → BOBNET): reads the chat log off your first deployed relay or hub, newest at the bottom (it opens scrolled to the newest and follows new lines), filtered by
channel (#general, #trade and any the relay has seen). SEND opens the `message` command filled in (safe: one confirm),
sent through your replicant. Without an active relay it says so. The log re-reads with the live refresh.
