# MrErro4O4s Auto suite

> **Made by [MrError4O4](https://github.com/Mr-Error4O4fr).**
> Much of the code was written with the help of **Claude Code**, Anthropic's AI coding tool.

A client-side mod for Minecraft 26.4 and 26.4.1 on Fabric, Forge or NeoForge that does the small inventory chores for you:
it puts on armor, eats,
refills your hotbar and picks the right tool.

> [!WARNING]
> Many servers forbid this kind of automation, **even if their anticheat reports nothing**. Use it only where it is
> allowed. There is no guarantee against kicks or bans. You use it at your own risk.

## Features

| Module | Does |
| --- | --- |
| **Auto Armor** | Equips the best armor from hotbar and inventory (vanilla damage curve, enchantments, durability). Swaps a nearly used-up elytra for a fresher one while you stand on the ground. Otherwise never touches a worn elytra, pumpkin or head, or a Curse of Binding piece. |
| **Auto Eat** | Eats the best food once hunger is low enough (no wasted nutrition), sooner when health is low. Swaps food in from the inventory and back. Optional: a golden apple when health is critical. |
| **Auto Refill** | Refills a used-up stack in the hotbar or offhand (totems, torches, rockets) from the inventory, preferring an exact copy and never another potion. Swaps a nearly broken tool for a fresh one before it breaks. |
| **Auto Tool** | Switches to the best tool while mining and the best sword while fighting, then back. Without a sword, a hit draws the best axe. |

All modules are passive in Creative and Spectator, and they never act on the same slots at once.

**Only click when standing still** (on by default): inventory clicks (refills, armor swaps, food fetched from the
inventory) wait until you let go of the movement keys and stop sprinting. Anticheats can reject inventory clicks made
while walking, since that is impossible with a real open inventory. Hotbar slot switching never waits.

## Installation

You need Minecraft 26.4 or 26.4.1 and Java 25. Pick your mod loader and put the files into your `mods/` folder. The
mod's jars are on this repository's [Releases](https://github.com/Mr-Error4O4fr/auto-suite/releases) page; each one only
works on its own loader, and the same jar works on both Minecraft versions. For Minecraft 26.3 take release
[1.2.0](https://github.com/Mr-Error4O4fr/auto-suite/releases/tag/v1.2.0).

| Loader | Jar of this mod | Also needed |
| --- | --- | --- |
| [Fabric](https://fabricmc.net/use/installer/) | `mrerro4o4s-auto-suite-fabric-<version>-mc<minecraft>.jar` | [Fabric API](https://modrinth.com/mod/fabric-api), [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin) 1.13.13 or newer |
| [Forge](https://files.minecraftforge.net/) 67 (26.4) or 68 (26.4.1) | `mrerro4o4s-auto-suite-forge-<version>-mc<minecraft>.jar` | nothing, Kotlin is inside the jar |
| [NeoForge](https://neoforged.net/) (still in beta for these versions) | `mrerro4o4s-auto-suite-neoforge-<version>-mc<minecraft>.jar` | [Kotlin for Forge](https://modrinth.com/mod/kotlin-for-forge) 6.6.0 or newer |

This mod replaces `autoarmor`, `autoeat`, `autorefill`, `autotoolswitcher` and `automationcore`. Those are Fabric mods,
and Fabric refuses to start if one of them is installed too.

## Usage

- Every module is **on** after installing.
- Keybinds are unbound by default (*Options > Controls > MrErro4O4s Auto suite*): one per module, "Toggle everything"
  and "Toggle only click when standing still".
- `/autosuite` shows what is on, `/autosuite <armor|eat|refill|tool|all|still>` toggles,
  `/autosuite reload` re-reads the config file.
- `/autosuite config` (or the "Open settings" keybind) opens the settings screen, no other mod needed.

## Settings

All options can be changed in the settings screen. They are stored in `config/mrerro4o4s-auto-suite.json`, created on
first start. The most useful ones:

| Option | Default | What it does |
| --- | --- | --- |
| `onlyClickWhenStill` | on | Inventory clicks wait until you stand still |
| `nearlyBrokenDurability` | 5 | Uses left at which a tool counts as nearly broken |
| `armor.actionDelayTicks` | 0 | Pause after each click. 0 puts everything on in one tick; raise it if a server snaps armor back |
| `armor.swapWornElytra` | on | Replace a nearly used-up elytra while standing on the ground |
| `armor.elytraMinDurability` | 30 | Uses left at which the elytra is replaced |
| `eat.thresholdMode` | `AUTO_DETECT` | Eat when nothing is wasted, or `FIXED`: when `eat.hungerThreshold` points are missing |
| `eat.lowHealthThreshold` | 10 | At this health or below, eat until full |
| `eat.blacklist` | golden apples and others | Food that is never eaten automatically |
| `eat.emergencyGoldenApple` | **off** | Eat a golden apple when health is critical, even with a full hunger bar |
| `eat.emergencyHealth` | 6 | Health points for that (6 = three hearts) |
| `refill.refillOffhand` | on | Also refill the offhand |
| `tool.axeAsFallbackWeapon` | on | Hit with an axe if the hotbar has no usable sword |
| `tool.restoreDelayTicks` | 5 | Ticks before switching back to your previous slot |

All options with their explanations are in
[`SuiteConfig.kt`](src/client/kotlin/com/examplemrerro4o4s/auto/suite/client/config/SuiteConfig.kt).

## Performance

Very light. Measured on Fabric with Minecraft 26.3, around the mod's tick handlers over 3,400 client ticks on a desktop
PC, standing around and running armor, refill, eating, mining and combat tests: **0.03 ms per tick on average**, 99 % of
ticks below 0.1 ms, a few single ticks up to about 4 ms. A tick lasts 50 ms. The mod has no threads of its own and does
nothing during rendering. These numbers were taken before offhand refill, elytra swap, axe fallback, golden apple and
the settings screen were added, and have not been measured again.

## Privacy and safety

The mod talks only to the Minecraft server you are playing on, through normal game actions. It makes no web requests,
has no telemetry and no update check. The only file it writes is its own config (and lines in the game log).

## Tested with

GrimAC 2.3.75 (experimental checks on) on local Purpur 26.4 and 26.4.1 servers, with an automated in-game test of 22
scenarios, 5 runs each, without and with 100 ms added ping, on all three loaders. Both Minecraft versions were tested
with the same jars:

| Loader | On 26.4 | On 26.4.1 |
| --- | --- | --- |
| Fabric | Fabric Loader 0.20.1, Fabric API 0.169.4 | Fabric Loader 0.20.1, Fabric API 0.170.1 |
| Forge | 67.0.8 | 68.0.2 |
| NeoForge | 26.4.0.34-beta with Kotlin for Forge 6.6.0 | 26.4.1.5-beta with Kotlin for Forge 6.6.0 |

Correct end state on the server, no alerts and no setbacks in any of them. On each loader and version the settings
screen was checked in English and German, and so were the `/autosuite` commands, a saved key binding and Creative mode.
These tests run the built jar in a development client. The Forge and NeoForge jars were also started in normal Prism
Launcher instances on both versions, where they joined the server and put on armor.

Other anticheats and server setups are **not** tested. Clicking several armor pieces in one tick is faster than a human
can do, so another anticheat may well object: raise `armor.actionDelayTicks` there.

## Known limitations

- Inventory clicks wait while you walk, sprint or sneak; GrimAC rejects such clicks.
- On Forge and NeoForge, Auto Eat cannot work if "Use Item" is bound together with Shift, Ctrl or Alt (from reading
  the loaders' code, not tried out).
- A meal cannot be faster than the 32 ticks the server counts.
- While you move, a popped totem is only replaced once you stop: that refill is an inventory click. The same applies
  to a golden apple fetched from the inventory; one in the hotbar is eaten at once.
- A slot emptied while a screen is open is not refilled: it looks the same as moving the item by hand.
- The first hit with a fallback axe still counts with the previous item's damage.
- A nearly broken tool is never picked, even if Auto Refill is off and nothing replaces it.
- The automated tests do not cover a running Baritone, swapping out worn tools, a refill that the server reverts, or
  switching off in the middle of a meal.

## Building

With JDK 25: `./gradlew build` builds all three loaders. The jars are written to `build/libs/` (Fabric),
`forge/build/libs/` and `neoforge/build/libs/`. The first build downloads and prepares Minecraft for each loader and
takes several minutes.

## Code layout

```
src/client/             everything the three loaders share
  AutoSuite.kt            module list, tick loop, error isolation
  Controls.kt             keybinds + /autosuite command
  config/                 SuiteConfig (all settings) + ConfigManager (JSON load/save) + SettingsScreen
  core/                   Module base class, HotbarLock, Slots (slot math + clicks), ItemStats, Baritone bridge
  modules/                AutoArmor (+ArmorScoring), AutoEat, AutoRefill, AutoTool (+ToolSelector)
  mixin/ (java)           MultiPlayerGameMode hooks for Auto Tool, carried-item sync accessor
src/fabric/             Fabric entrypoint and Platform (config folder, installed mods)
forge/                  the same two files for Forge, plus its metadata
neoforge/               the same two files for NeoForge, plus its metadata
```

## Deutsch

Client-Mod für Minecraft 26.4 und 26.4.1 (Fabric, Forge und NeoForge) von **MrError4O4**, größtenteils mit Hilfe von **Claude Code** (KI von
Anthropic) entstanden. Er legt Rüstung an, isst, füllt Hotbar und Zweithand nach und wählt das passende Werkzeug. Die
Einstellungen öffnet `/autosuite config`. Er verbindet
sich nur mit dem Minecraft-Server, auf dem du spielst (keine Telemetrie, keine Webanfragen). Auf vielen Servern ist
solche Automatik verboten, auch wenn das Anticheat nichts meldet. Benutzung auf eigene Gefahr.

## License

Copyright (C) 2026 MrError4O4. [GNU AGPL-3.0](LICENSE) (version 3 only). If you pass on a modified version, you have
to publish its source too. The software comes without any warranty.
