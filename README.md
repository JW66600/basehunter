# Base Hunter

A standalone, all-in-one Fabric client mod for Minecraft 26.2, built for base hunting on anarchy servers.
It needs only Fabric API. Mod Menu is optional.

## Download
1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.2 and put [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
2. Download `basehunter-x.y.z.jar` from the [latest release](https://github.com/JW66600/basehunter/releases/latest) and put it in your `mods` folder.
3. Start the game and press **X**.

**Updating:** when a new version is out, the menu shows an "Update" button in its top bar and you get a chat message. Click the button, download the new jar, and delete the old `basehunter-*.jar` from `mods` (keep only one).

Contains code adapted from [Meteor Client](https://github.com/MeteorDevelopment/meteor-client) (the 3D renderer, the render and packet hooks, and some inventory and color code), so this mod is licensed **GPL-3.0**.

## Controls
- **X** opens the menu (change it with `.guikey <key>`). It also opens from Mod Menu → Base Hunter → config.
  - Categories on the left, modules in the middle, settings of the selected module on the right.
  - Left-click a module card to toggle it (and show its settings). Right-click to only show its settings.
  - Drag the top bar to move the window. Type anywhere to search every module; Esc clears the search.
  - Keybind: click it, then press a key or mouse button (Esc cancels). Right-click or Backspace unbinds.
  - "Key mode" switches between Toggle and Hold (on only while held).
  - Right-click a slider to reset it. "Reset settings" restores defaults; "Reset all" also clears the keybind.
- Chat commands use the `.` prefix: `.help`, `.t <module>`, `.bind <module> <key|rmb|mmb|mouse4>`, `.unbind <module|all>`, `.hold <module>`, `.reset <module> [all]`, `.panic` / `.panic restore`, `.killfx`, `.coords`, `.set <module> <setting> <value>`,
  `.friend add <name>`, `.wp add <name>`, `.bh list|nearest|goto|resume|convert|stats|folder`.

## Modules
| Category | Modules |
|---|---|
| Base Hunting | Base Finder (structure filter, player traces, base/stash/farm/roof/spawner types, confidence, block ESP), Chunk Tracker (new/old chunks from liquids and palettes, recent activity), Search Pilot (spiral/grid autopilot), Player Radar, Sign Logger, Trail Follower, Event Radar (wither/dragon/thunder coord leaks), Portal Finder, Elytra Guard |
| Render | HUD, Nametags, Kill Effect, Hole ESP, Trajectories, ESP, Tracers, Storage ESP, Search (block finder), Map Preview (hover a map to see it), No Render, Free Look, Camera Clip, Block Selection, Break Indicators, Logout Spots, Fullbright, Xray, Freecam, Zoom, No Weather, Waypoints, Breadcrumbs |
| Movement | Elytra Fly, Flight, Speed, Boat Fly, No Fall, Velocity, Step, Spider, Jesus, High Jump, Air Jump, Glide, Blink, Auto Walk, Safe Walk, Parkour, Fast Ladder, Sneak, Auto Sprint, Inventory Move, No Slow, Anti Void, Timer, Long Jump |
| Combat | Auto Crystal (speed presets, hold-right-click mode, crystal lock), Auto Trap, Bow Aimbot, Kill Aura, Trigger Bot, Aim Assist, Criticals, Auto Totem (LiquidBounce-style offhand manager), Auto Armor, Auto Weapon, Surround, Hole Filler, Self Trap |
| Player | Armor Alert, Auto Mend, Auto Eat, Auto Log, Auto Respawn, Anti AFK, Auto Tool, Fast Place, Chest Stealer, Auto Replenish, Auto Fish, Auto Mine, Scaffold, No Break Delay, Speed Mine, Anti Hunger, Nuker, XCarry, Fake Player |
| Misc | Panic, Server Guard, Auto Reconnect, Spammer, Middle-Click Friend, Better Chat (timestamps, anti-spam) |

Finds are logged to `.minecraft/basehunter/<server>/`. Settings are saved in `config/basehunter.json`.

## Build
```
./gradlew build
```
The jar is written to `build/libs/`.

To publish a release, bump `mod-version` in `gradle/libs.versions.toml` (so the in-game update check sees it), commit, and push a tag like `v1.2.0`. GitHub Actions builds the jar and attaches it to the release.

## Note
Use this only on servers that allow hacked clients (anarchy servers). On normal servers you'll get banned.

## Base Finder

- **Scoring:** chunks are scored on player-made blocks. Each block type levels off, so one big wall can't fake a base. Variety, written signs, blocks on the nether roof and tamed, name-tagged or chested animals all add score.
- **Structure filter:** villages, trial chambers, ancient cities, strongholds, mineshafts, bastions, end cities, ruined portals, monuments, ruins and jungle temples are recognised by their signature blocks. The blocks they generate with are ignored, and a find a structure explains is withdrawn as a false alarm.
- **Grouping:** neighbouring chunks join into one base. The reported spot is the real centre of the blocks, including Y. Each find gets a type (stash, farm, roof base, portal, base, or "mega" for big ones) and a confidence percentage, and it updates when more of the base loads in.
- **Player traces:** signs a player was there, even without obvious blocks:
  - deepslate or basalt lying sideways (terrain always generates it upright);
  - spawners that were placed (no dungeon, mineshaft or fortress around them), activated (their timer moved, so someone was within 16 blocks) or lit with torches;
  - straight dug tunnels underground;
  - blocks removed since the server last loaded the chunk, read from the chunk's block palette;
  - villagers that have been traded with;
  - ender pearls hanging in stasis chambers.

  Finds can be typed spawner base, hidden base, tunnels, stasis or recent activity. Several of these ideas come from Trouser-Streak's ActivatedSpawnerDetector and NewerNewChunks.
- **Block ESP:** suspicious blocks are outlined through walls, with neighbours merged into one shape. Colours: storage orange, redstone white, valuables cyan, build grey, portals purple, traces pink.
- **Chunk Tracker:** new/old chunks come from strict liquid flow plus palette order (works on every 1.18+ chunk, not only ones with water). Chunks with recent block removals are shaded purple.
- **HUD:** lists the 3 nearest finds with a direction arrow and distance.
- **Smooth scanning:** scans are spread across ticks (`scan-budget-ms`) so the game doesn't stutter.
