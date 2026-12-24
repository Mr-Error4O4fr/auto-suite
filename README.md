# MrErro4O4s Auto suite

> **Made by [MrError4O4](https://github.com/Mr-Error4O4fr).**
> Much of the code was written with the help of **Claude Code**, Anthropic's AI coding tool.

A client-side Fabric mod for Minecraft 26.3 that does the small inventory chores for you: it puts on armor, eats,
refills your hotbar and picks the right tool.

> [!WARNING]
> Many servers forbid this kind of automation, **even if their anticheat reports nothing**. Use it only where it is
> allowed. There is no guarantee against kicks or bans. You use it at your own risk.

## Features

| Module | Does |
| --- | --- |
| **Auto Armor** | Equips the best armor from hotbar and inventory (vanilla damage curve, enchantments, durability). Never touches a worn elytra, pumpkin or head, or a Curse of Binding piece. |
| **Auto Eat** | Eats the best food once hunger is low enough (no wasted nutrition), sooner when health is low. Swaps food in from the inventory and back. |
| **Auto Refill** | Refills a used-up hotbar stack from the inventory, and swaps a nearly broken tool for a fresh copy before it breaks. |
| **Auto Tool** | Switches to the best tool while mining and the best sword while fighting, then back. |

All modules are passive in Creative and Spectator, and they never act on the same slots at once.

**Only click when standing still** (on by default): inventory clicks (refills, armor swaps, food fetched from the
inventory) wait until you let go of the movement keys and stop sprinting. Anticheats can reject inventory clicks made
while walking, since that is impossible with a real open inventory. Hotbar slot switching never waits.

## Installation

1. Install [Fabric](https://fabricmc.net/use/installer/) for Minecraft 26.3 (needs Java 25).
2. Put these into your `mods/` folder:
   - [Fabric API](https://modrinth.com/mod/fabric-api)
   - [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin) 1.13.13 or newer
   - the jar from this repository's [Releases](https://github.com/Mr-Error4O4fr/auto-suite/releases)
3. Fabric refuses to start if a mod with the ID `autoarmor`, `autoeat`, `autorefill`, `autotoolswitcher` or
   `automationcore` is installed too: this mod replaces them.

## Usage

- Every module is **on** after installing.
- Keybinds are unbound by default (*Options > Controls > MrErro4O4s Auto suite*): one per module, "Toggle everything"
  and "Toggle only click when standing still".
- `/autosuite` shows what is on, `/autosuite <armor|eat|refill|tool|all|still>` toggles,
  `/autosuite reload` re-reads the config file.

## Settings

`config/mrerro4o4s-auto-suite.json`, created on first start. The most useful options:

| Option | Default | What it does |
| --- | --- | --- |
| `onlyClickWhenStill` | on | Inventory clicks wait until you stand still |
| `nearlyBrokenDurability` | 5 | Uses left at which a tool counts as nearly broken |
| `armor.actionDelayTicks` | 0 | Pause after each click. 0 puts everything on in one tick; raise it if a server snaps armor back |
| `eat.thresholdMode` | `AUTO_DETECT` | Eat when nothing is wasted, or `FIXED`: when `eat.hungerThreshold` points are missing |
| `eat.lowHealthThreshold` | 10 | At this health or below, eat until full |
| `eat.blacklist` | golden apples and others | Food that is never eaten automatically |
| `tool.restoreDelayTicks` | 5 | Ticks before switching back to your previous slot |

All options with their explanations are in
[`SuiteConfig.kt`](src/client/kotlin/com/examplemrerro4o4s/auto/suite/client/config/SuiteConfig.kt).

## Performance

Very light. Measured around the mod's tick handlers over 3,400 client ticks on a desktop PC, standing around and
running armor, refill, eating, mining and combat tests: **0.03 ms per tick on average**, 99 % of ticks below 0.1 ms,
a few single ticks up to about 4 ms. A tick lasts 50 ms. The mod has no threads of its own and does nothing during
rendering.

## Privacy and safety

The mod talks only to the Minecraft server you are playing on, through normal game actions. It makes no web requests,
has no telemetry and no update check. The only file it writes is its own config (and lines in the game log).

## Tested with

GrimAC 2.3.75 (experimental checks on) on a local Purpur 26.3 server: no alerts and no setbacks. Other anticheats and
server setups are **not** tested. Clicking several armor pieces in one tick is faster than a human can do, so another
anticheat may well object: raise `armor.actionDelayTicks` there.

## Known limitations

- Inventory clicks wait while you walk, sprint or sneak; GrimAC rejects such clicks.
- A meal cannot be faster than the 32 ticks the server counts.
- A nearly broken tool is never picked, even if Auto Refill is off and nothing replaces it.
- The automated tests do not cover a running Baritone, swapping out worn tools, or switching off in the middle of a meal.

## Building

With JDK 25: `./gradlew build`. The jar is written to `build/libs/`.

## Code layout

```
client/
  AutoSuite.kt        entrypoint, module list, tick loop, error isolation
  Controls.kt         keybinds + /autosuite command
  config/             SuiteConfig (all settings) + ConfigManager (JSON load/save)
  core/               Module base class, HotbarLock, Slots (slot math + clicks), ItemStats, Baritone bridge
  modules/            AutoArmor (+ArmorScoring), AutoEat, AutoRefill, AutoTool (+ToolSelector)
  mixin/ (java)       MultiPlayerGameMode hooks for Auto Tool, carried-item sync accessor
```

## Deutsch

Client-Mod für Minecraft 26.3 (Fabric) von **MrError4O4**, größtenteils mit Hilfe von **Claude Code** (KI von
Anthropic) entstanden. Er legt Rüstung an, isst, füllt die Hotbar nach und wählt das passende Werkzeug. Er verbindet
sich nur mit dem Minecraft-Server, auf dem du spielst (keine Telemetrie, keine Webanfragen). Auf vielen Servern ist
solche Automatik verboten, auch wenn das Anticheat nichts meldet. Benutzung auf eigene Gefahr.

## License

Copyright (C) 2026 MrError4O4. [GNU AGPL-3.0](LICENSE) (version 3 only). If you pass on a modified version, you have
to publish its source too. The software comes without any warranty.
