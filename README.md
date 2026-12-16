# Base Hunter

A standalone, all-in-one Fabric client mod for Minecraft 26.2, built for base hunting on anarchy servers.
It needs only Fabric API. Mod Menu is optional.

## Download
1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.2 and put [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
2. Download `basehunter-x.y.z.jar` from the [latest release](https://github.com/JW66600/basehunter/releases/latest) and put it in your `mods` folder.
3. Start the game and press **X**.

**Updating:** when a new version is out, a popup offers to install it. Press **Update**, keep playing, and the new version is in next time you start Minecraft. The old jar is removed for you.

Contains code adapted from [Meteor Client](https://github.com/MeteorDevelopment/meteor-client) (the 3D renderer, the render and packet hooks, and some inventory and color code), so this mod is licensed **GPL-3.0**.

## Controls
- **X** opens the menu (change it with `.guikey <key>`). It also opens from Mod Menu → Base Hunter → config.
  - Categories on the left, modules in the middle, settings of the selected module on the right.
  - Left-click a module card to toggle it (and show its settings). Right-click to only show its settings.
  - Drag the top bar to move the window; drag the bottom-right corner to resize it. Position and size are saved.
  - Type anywhere to search every module; Esc clears the search.
  - Middle-click a module to add it to **Favorites**. **Enabled** lists everything that's on.
  - **Edit HUD** opens the HUD editor. **Keybinds** lists every module that has a key.
  - Search also finds modules by their settings (try "range" or "color").
  - The **Menu** module (Misc) sets the accent colour, opacity, blur, animation speed, click sounds and the open key.
  - Keybind: click it, then press a key or mouse button (Esc cancels). Right-click or Backspace unbinds.
  - "Key mode" switches between Toggle and Hold (on only while held).
  - Right-click a slider to reset it. "Reset settings" restores defaults; "Reset all" also clears the keybind.
- **HUD editor** (Edit HUD button or `.hud`): drag elements to move them, drag the corner handle or scroll to resize,
  right-click for settings. Elements snap to screen edges, the centre and each other (hold Shift to place freely).
  Arrow keys nudge, R resets, Delete hides. The panel on the left turns elements on and off.
- **Base Map** (M, or `.map`): every chunk you've searched on this server, saved between sessions.
  Scroll to zoom, drag to pan, right-click to drop a waypoint, middle-click to copy coords. Click the legend to hide layers.
  **Find hotspots** looks through your history for old-chunk islands inside new terrain, old-chunk trails and clusters of
  recent activity, ranks them, and lists them. Click one to jump there; right-click it to make a waypoint.
  Chunk Tracker also draws remembered new/old chunks from earlier sessions, fainter (`show-history`).
  **Save PNG** writes an image of the whole map (chunks, your route, finds) to `basehunter/<server>/exports`.
  **To Xaero** adds your finds to Xaero's Minimap as a "BaseHunter" waypoint set (they appear after you rejoin). Also `.export [png|xaero]`.
- **Emotes**: hold **B** for the emote wheel, point at one and let go (tap B to stop). Twerk is real crouching, so
  everyone sees it. Other Base Hunter players see all your emotes on any server: the emote is sent through an unused
  bit of the skin-layer settings the server already shares, so normal players see nothing odd. Also `.emote <name>` / `.emote stop`.
  32 emotes over two wheel pages, including PvP taunts (crouch spam, L, GG, sit, cry, bring it, victory, check watch) (scroll, Tab or right-click to switch). Shift+click several to build a combo, then let go
  to play them in a row (`combo-seconds` each), or `.emote combo wave dab floss`. Dances have a beat and some emotes have
  sounds; only you hear them (`sounds`).
  **Sync:** everyone doing the same emote moves in time (`sync-emotes`), and **J** (`join-key`) joins the nearest player emoting, in sync.
- **Inventory sort**: press **R** in any inventory to sort it (chests, shulkers and your own inventory), **G** with a chest
  open to quick-stack everything the chest already has. Uses normal clicks, one move every `move-delay` ticks, waits
  for the cursor to come back empty, and if the server resets your inventory it slows down and then stops instead of fighting it.
- **Waypoints** show as light beams with the name and distance on screen, and point from the screen edge when behind you.
- **Elytra HUD**: durability, flight time left (counts Unbreaking), rockets, speed and height, with a warning before it breaks.
- **Mace** (Combat): everything for mace PvP.
  - **Auto mace**: hit something while you're falling (more than 1.5 blocks, not gliding) and it switches to your best
    mace first, then back. Density for big falls, Breach against full armour on short falls.
  - **Auto smash**: swings for you when you're falling onto a target in reach (`min-fall`).
  - **Shield breaker**: if they're blocking, the hit goes in with an axe to disable the shield.
  - **Elytra mace** (`elytra-mace`, or bind `toggle-key`), two modes:
    - **Auto** (default): the full combo for you: rockets up into the sky, swaps to the chestplate and drops while
      turning to lock on, swaps the elytra back on and rockets down at where they're *going to be*, then right before
      impact swaps to the chestplate, pulls out the mace and hits. Then it goes again (`repeat`).
    - **Assist**: you fly and move your camera. It pulls your aim onto them (`aim-strength`, `aim-fov`), and when your
      dive is going to hit it swaps to the chestplate, pulls out the mace and smashes, then puts the elytra back on.
    - **Hits moving players**: it tracks their speed and aims ahead (`predict-movement`), measures reach from your
      eyes to their hitbox like the server does, and swaps `swap-lead` ticks before impact (the server needs at
      least 2 to stop your glide, or the smash doesn't count).
    - **Doesn't kill you**: it only swaps to the chestplate when your path really goes through them. If a dive is going
      to miss (they moved, they died, they logged), it puts the elytra back on and pulls up instead of hitting the
      ground in a chestplate (`miss-safety`). Tested with real fall damage: no damage taken, even when the target
      vanished mid-dive.
    - Picks targets by `target-priority` (closest, crosshair, lowest health), skips targets under a roof
      (`skip-covered-targets`) and players who are flying (`skip-flying-targets`).
    - `fly-height` (10–300 blocks) sets how high it goes before coming down; `smoothness` sets how smooth the camera
      turns are; `mace-draw-distance` pulls the mace out early.
    - **Wind Burst combo** (`wind-burst-combo`): with a Wind Burst mace the smash launches you back up, so it goes
      straight back down at them (elytra + rocket if they moved, or just falls on them) and repeats until they're dead.
      `return-speed` (1–10) sets how fast it flies back; `max-combo` caps hits in a row before it climbs again.
    - Render: a box on the target, where the hit will land, and your flight path.
    - Needs an elytra and a chestplate (one worn, one in your inventory) and a mace in your hotbar; Auto also needs rockets.
  - **Wind charge jump**: on the ground next to a target, fires a wind charge at your feet to launch up for a smash.
  - Targets players by default (never friends); turn on `mobs` for hostile mobs.
  - **Mace HUD**: fall distance, SMASH READY, predicted damage with your best mace, what elytra mace is doing,
    the target's health and distance, the combo count and your last hit.
- **Death Screen** (Visuals): replaces the vanilla death screen. 12 styles (`style`, or Random for a different one each death):
  - **Wasted**: GTA style. The world drains to grey, a black band slides in and WASTED fades in red.
  - **You Died**: dark and slow, the red title creeps in.
  - **Glitch**: FATAL ERROR with RGB split, scanlines and tearing.
  - **Cinematic**: letterbox bars, ELIMINATED and a killer card.
  - **Game Over**: arcade, with a CONTINUE? countdown and your score.
  - **Minimal**: clean, just "You died".
  - **K.O.**: fighting-game knockout: impact flash, screen shake, speed lines, "<KILLER> WINS".
  - **Mission Failed**: military debrief panel, a radio line types itself out.
  - **Flatline**: a heart monitor beeps along, then goes flat with one long tone.
  - **Shattered**: your screen cracks from the point of impact.
  - **Blackout**: your eyes close, open a crack, then shut as your heartbeat slows.
  - **Comic**: halftone dots, a comic burst and a tilted BONK!
  - **Death cam** (`death-cam`): cuts to a shot of your body, then drifts slowly up and back like GTA.
    `death-cam-distance` and `death-cam-time` set how far and how slow.
  - Shows who killed you, their health and what they hit you with (`show-killer`), and where you died, how long you
    were alive and your kills that life (`show-stats`). Press R or Space to respawn (`respawn-key`).
  - Each style has its own sound; `custom-title` puts your own text in place of WASTED etc.
- **Kill streak HUD**: streak, best streak and K/D, with "Double Kill", "Rampage"... callouts. Kill Effect has kill sounds.
- **Updating**: when a new version is out, a popup offers to install it. Press **Update**, then restart Minecraft.
  You can also open it with `.update` or the update button in the menu.
- Profiles: `.config save <name>`, `.config load <name>`, `.config list`.
- Chat commands use the `.` prefix: `.help`, `.t <module>`, `.bind <module> <key|rmb|mmb|mouse4>`, `.unbind <module|all>`, `.hold <module>`, `.reset <module> [all]`, `.panic` / `.panic restore`, `.killfx`, `.coords`, `.set <module> <setting> <value>`,
  `.friend add <name>`, `.wp add <name>`, `.bh list|nearest|goto|resume|convert|stats|folder`.

## Modules
| Category | Modules |
|---|---|
| Base Hunting | Base Map (search history map, saved per server), Base Finder (structure filter, player traces, base/stash/farm/roof/spawner types, confidence, block ESP), Chunk Tracker (new/old chunks from liquids and palettes, recent activity), Search Pilot (spiral/grid autopilot), Player Radar, Sign Logger, Trail Follower, Event Radar (wither/dragon/thunder coord leaks), Portal Finder, Elytra Guard |
| Visuals | Crosshair (styles, dynamic gap, target colour, cooldown bar), Shulker Preview (hover a shulker to see inside), Nametags, Kill Effect (drag to hell cinematic + Lightning, Firework, Blood Burst, Soul Ascend, Shatter, Black Hole, Tornado, Confetti, Meteor, Ascension, Random), Hole ESP, Trajectories, ESP, Tracers, Map Preview (hover a map to see it), No Render, Free Look, Camera Clip, Block Selection, Break Indicators, Logout Spots, Fullbright, Xray, Freecam, Zoom, No Weather, Breadcrumbs |
| World | Storage ESP, Search (block finder), Waypoints, Light Overlay (mob spawn spots), Chunk Borders (chunk and region borders) |
| HUD | Watermark, Module List, Coordinates, Base Stats, Minimap (new/old chunks, finds, players), Target HUD, Armor HUD, Potion Effects, Status Indicators, Notifications, FPS, Speed (with graph), Ping, TPS (with lag warning), CPS, Reach Display, Keystrokes, Inventory HUD, Item Counter, Clock, Server Info, Compass, Nearby Players, Block Info, Chunk Info, Storage Counter. Style (accent, background, corners) is set in the HUD module. |
| Movement | Elytra Fly, Flight, Speed, Boat Fly, No Fall, Velocity, Step, Spider, Jesus, High Jump, Air Jump, Glide, Blink, Auto Walk, Safe Walk, Parkour, Fast Ladder, Sneak, Auto Sprint, Inventory Move, No Slow, Anti Void, Timer, Long Jump |
| Combat | Hit Effects (particles, sound, hit marker, damage numbers), Hitboxes (reach colouring, look vectors, reach ring), Auto Crystal (speed presets, hold-right-click mode, crystal lock), Auto Trap, Bow Aimbot, Kill Aura, Trigger Bot, Aim Assist, Criticals, Auto Totem (LiquidBounce-style offhand manager), Auto Armor, Auto Weapon, Surround, Hole Filler, Self Trap |
| Player | Armor Alert, Auto Mend, Auto Eat, Auto Log, Auto Respawn, Anti AFK, Auto Tool, Fast Place, Chest Stealer, Auto Replenish, Auto Fish, Auto Mine, Scaffold, No Break Delay, Speed Mine, Anti Hunger, Nuker, XCarry, Fake Player |
| Misc | Emotes (twerk, wave, dab, floss, disco, cheer, clap, head bang, chicken, jumping jacks, T-pose, zombie, salute, facepalm, shrug, air swim), Menu (look of this menu), Quick Actions (keybinds for pearl, XP, offhand totem/gapple, drop stack, waypoint, copy coords, perspective), Panic, Server Guard, Auto Reconnect, Spammer, Middle-Click Friend, Better Chat (timestamps, anti-spam) |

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
- **Certain blocks:** blocks no world generator places (shulker boxes, ender chests, concrete, beacons, observers and so on, checked against Trouser-Streak's never-natural list). `certain-count` of them in one chunk (2 by default) is a find on its own, whatever the score.
- **More traces (from Trouser-Streak's BaseFinder):** builds above Y 270, bedrock where it can't generate, lit nether portals (ruined portals generate unlit), upward bubble columns (soul sand elevators), item frames outside the End, boats, and animal pens (12+ farm animals in one chunk).
- **Marking from free cam:** in free cam, aim at a find and click. Left click = good base (green), middle click = base but destroyed (orange), right click = not a base (removed). Clicking the same button again removes the mark. Left or middle click with no find in sight marks the block you're looking at as your own find. Clicks in free cam never reach your real body. Turn it off with Freecam > `mark-bases`.
- **Reviewing your marks:** type `.marks`, or press M (or click "Marked bases") on the base map. You get a list of every spot you marked, with a good / destroyed / not-a-base bar at the top. You can filter by verdict, show this dimension or all of them, and sort newest or nearest first. On each row you can change the verdict, open it on the base map, add or remove a waypoint, delete it, or click the coordinates to copy them. Marks also show in their colours on the base map and minimap. When you leave free cam, chat sums up what you marked.
- **Learning from your marks:** a spot you marked "not a base" is never reported again (`hide-not-a-base`). Block types that keep showing up in rejected finds count for less (35% less each time); confirmed bases give it back (`learn-from-marks`).
- **Saved between sessions:** finds and marks are saved per server in `.minecraft/basehunter/<server>/finds.db` and `marks.db`, so they're still there after a restart.
- **Block ESP:** suspicious blocks are outlined through walls, with neighbours merged into one shape. Colours: storage orange, redstone white, valuables cyan, build grey, portals purple, traces pink.
- **Chunk Tracker:** new/old chunks come from strict liquid flow plus palette order (works on every 1.18+ chunk, not only ones with water). Chunks with recent block removals are shaded purple.
- **HUD:** lists the 3 nearest finds with a direction arrow and distance.
- **Smooth scanning:** scans are spread across ticks (`scan-budget-ms`) so the game doesn't stutter.

## Hidden Bases
Base Finder looks for buildings. **Hidden Bases** looks for the bases that aren't buildings: one ender chest in a hole,
an obsidian box with a shulker in it, a chest buried in stone, a dug-out room under a mountain.

- **What it reads:** every block of every chunk your game has loaded. It can't see unloaded chunks or anything past your
  render distance, and it never claims to.
- **Evidence:** ender chests and placed shulker boxes (never natural), chests, trapped chests, barrels, hoppers, furnaces,
  crafting tables, anvils, brewing stands, enchanting tables, beacons, respawn anchors and other utility blocks; obsidian
  with no lava or water next to it (lava meeting water is skipped); containers walled in on every side or boxed in
  obsidian; building blocks deep underground; anything on the nether roof; and dug spaces: box-shaped rooms (flat floor,
  flat ceiling, straight walls), straight 1-2 wide tunnels and straight shafts. Natural caves don't have those shapes.
- **Locations:** evidence within `group-distance` blocks becomes one location with real X Y Z coordinates. Each block type
  counts less the more there is of it, so 200 obsidian isn't 200 times one.
- **Suspicion:** every location gets a score and a tier: **low** (could easily be natural or someone passing through),
  **medium** (a player was here), **high** (several independent signs) or **very high** (strong, varied evidence). A lone
  ender chest is medium. A shulker boxed in obsidian 30 blocks down is very high. A lone crafting table or furnace is nothing.
- **Natural look-alikes:** villages, dungeons, mineshafts, strongholds, trial chambers, ancient cities, ruined portals,
  bastions, end cities, monuments, ruins and temples are recognised by their signature blocks, and the blocks they generate
  with are discounted. Single chests in sand near sea level (buried treasure) and waterlogged chests (shipwrecks) are discounted.
  Ender chests and shulkers are never discounted.
- **Evidence shown, not hidden:** each report lists why: "1 ender chest (never generates naturally); container walled in on
  every side; underground, about 28 blocks below the surface; medium: a player was definitely here; not necessarily a base".
- **Saved:** reports go to the Base Map and to `basehunter/<server>/hidden-bases.csv` (time, tier, score, type, dimension,
  X Y Z, evidence). Nearby locations update one entry instead of making duplicates (`merge-radius`).
- **Filters:** turn ender chests, obsidian, storage, utility and underground evidence on or off in the module's Filters
  group. `.hidden [ender|obsidian|storage|utility|underground] [low|medium|high|veryhigh]` lists the matching locations.
- **Other base-hunting tools:** Coord Watcher logs coordinates leaked in chat, on signs and in book titles. Trail Follower's
  **elytra autopilot** takes off, holds height over the terrain ahead and fires rockets so it can follow a trail by itself.
