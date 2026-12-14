# Reckon (pre-alpha)

> **Status: pre-alpha (`0.1.0-pre-alpha`).** Expect false positives, false negatives, and breaking changes between builds.

Reckon is a client-only Fabric mod for Minecraft **1.21.11** that watches the players your client can already see and shows a HUD line when their movement (or a combat proxy) looks suspicious.

It is a **detector, not an anti-cheat you can rely on for enforcement**:

- It runs entirely on your client and never contacts a server, reports a player, or takes any automatic action.
- Every finding is labelled **SUSPICIOUS** or **EXPERIMENTAL**. None of them is proof of cheating.
- It is inspired by the kind of checks server-side anticheats such as [Grim](https://github.com/GrimAnticheat/Grim) use, but it does **not** contain Grim code and cannot run Grim's prediction engine. A client only receives finished position updates for other players, not their movement packets.

## Requirements

| | |
|---|---|
| Minecraft | 1.21.11 (Java Edition) |
| Loader | Fabric Loader 0.20.1 or newer |
| Dependency | Fabric API `0.141.7+1.21.11` (or another build for 1.21.11) |
| Java | 21 |
| Side | Client only. Do not install it on a server. |

## Install

1. Install Fabric Loader 0.20.1 or newer for Minecraft 1.21.11.
2. Put Fabric API and `reckon-0.1.0-pre-alpha.jar` in your `.minecraft/mods` folder.
3. Launch the game and join a world or server.
4. Check the server's rules. Many servers allow client-only mods, but some do not; Reckon does not change what you send to the server.

No server plugin or server-side installation is needed.

## Use

- The HUD sits in the top-left. With no findings it shows `Reckon - watching N players`, where N includes you.
- Findings stay on the HUD for 15 seconds (up to five most recent).
- Press **J** (rebindable under Controls → Reckon) to hide or show the HUD. Detection and logging continue while hidden.
- Every flagged event is appended to `logs/reckon.log` inside your game directory with the timestamp, player, check, measured value, coordinates, and dimension.

Example log line:

```
2026-12-14 23:20:00 SUSPICIOUS Steve [Speed] speed 12.0 b/s (limit 9.0) at 120.5, 64.0, -33.2 (minecraft:overworld)
```

## Checks

| Check | Label | What has to happen | Main exemptions |
|---|---|---|---|
| **Speed** | SUSPICIOUS | On-foot horizontal speed stays over the limit for 1 second, after 1 second of grace, while every tick in the window is eligible. Base limit is 9.0 blocks/s, increased 20% per Speed effect level. | Vehicles, elytra, riptide, flying, water/lava, powder snow, climbing, cobwebs/berry bushes, scaffolding, ice, slime, honey, soul sand/soil, levitation, swimming, creative/spectator, unloaded chunks |
| **Hover** | SUSPICIOUS | Airborne without support for 2 seconds, with less than 0.08 blocks of vertical movement over the last second. | Same base exemptions as above, plus levitation, slow falling, water/lava, climbing, and standing on a block |
| **Jesus** | SUSPICIOUS | At the surface of a water block, unsupported, for at least 1.5 seconds, moving faster than 4.0 blocks/s over the last second, with vertical drift under 0.25 blocks over 0.75 seconds. | Boats/vehicles, swimming/riptide, creative/spectator, Frost Walker boots, Dolphin's Grace, ice, waterlogged blocks, climbing, powder snow, lava |
| **Clip** | SUSPICIOUS | The player's shrunken bounding box overlaps a solid block collision shape for 10 consecutive ticks. | Spectator, creative, passengers, gliding, riptide, sleeping, powder snow, scaffolding, unloaded chunks |
| **Reach** | EXPERIMENTAL | A direct player melee hit (vanilla damage event with attacker and direct source equal) lands more than 5.0 blocks from the attacker's eye to the victim's hitbox. | Spear items and spear damage type, projectiles, indirect damage, removed/spectator attackers |
| **Multi-target** | EXPERIMENTAL | The same attacker directly hits two or more different victims within 5 ticks, and at least one of those hits is beyond 4.0 blocks (outside vanilla sweep range). | Close multi-hits are treated as a normal sweep; multi-target is throttled per attacker |

Cooldowns are 5 seconds per player and check. Teleport-sized jumps (more than 4 blocks in one client tick), tick gaps, respawns, dimension changes, and world changes reset the relevant tracking.

## What Reckon cannot see

These are not implemented because another client cannot observe them reliably:

- Aimbot and aim assist, autoclicker, most kill aura that uses normal reach and aim, anti-knockback, NoFall, X-ray, freecam, inventory walk, auto-totem, and scaffold/block-placement cheats.
- Whether an attack was "legit" beyond distance and target count. Reach and multi-target only catch blatant cases and need the server to send vanilla damage events.
- Anything on a server that hides, rewrites, or does not broadcast player positions or damage events (modded servers, some plugins, Geyser/Bedrock players).

## Known false-positive sources

- **Server lag or stalls** can freeze players in place, which looks like hovering. There is no packet-level update tracking in this version to tell the two apart (marked with a `shortcut:` comment in `SampleFactory`).
- Remote positions are interpolated and can be a tick or more behind the server. The thresholds are deliberately generous; subtle cheating will be missed.
- Ghost blocks (client and server disagreeing about the world) can look like clipping.
- A server plugin that changes movement, reach, or knockback can produce findings that are normal on that server.

Treat findings as "worth a look", not as grounds for a ban or harassment.

## Build from source

Requires JDK 21. The Gradle wrapper, Loom 1.16.1, and Fabric's official mappings for 1.21.11 are pinned in the project.

```bash
./gradlew test          # 20 pure-logic tests, no Minecraft runtime needed
./gradlew build         # jar in build/libs/reckon-0.1.0-pre-alpha.jar
./gradlew runClient     # dev client; needs a display
```

## Project layout

- `src/main/java/dev/breezy/reckon/MovementEngine.java` — pure speed/hover/Jesus/clip checks, no Minecraft classes.
- `src/main/java/dev/breezy/reckon/CombatEngine.java` — pure reach/multi-target proxies.
- `src/client/java/dev/breezy/reckon/SampleFactory.java` — turns a client-visible player into a sample and decides exemptions.
- `src/client/java/dev/breezy/reckon/ReckonClient.java` — per-tick tracker, keybind, HUD, damage-event handling.
- `src/client/java/dev/breezy/reckon/mixin/client/DamageEventMixin.java` — captures vanilla damage events for the combat proxies.
- `src/client/java/dev/breezy/reckon/AlertCenter.java` — recent findings for the HUD and the local log file.

## License

MIT. See [LICENSE](LICENSE). Reckon is not affiliated with Mojang, Microsoft, Fabric, or GrimAnticheat.
