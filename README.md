# 🎮 SizeChange

Change any player's size on the fly — permanently or for a set duration — with region and per-world control (its own regions, WorldGuard's, or both) and database persistence. Built on Paper's native `Attribute.SCALE`, so there's no resource pack or client mod required.

---

## 🎯 Use Cases

- Roleplay servers with different races and sizes
- Mini-games with size-based mechanics (giants vs. ants, shrink challenges, etc.)
- PvP arenas that normalize every player to the same size
- Timed events and rewards (temporary giant/mini effects)
- Rank/VIP perks tied to a bigger size in specific zones

## 🚀 Features

### 📏 Dynamic Player Scaling
- Change player size from **0.0625x to 16x**, no reconnect required
- **Permanent** sizes persist across sessions; **temporary** sizes auto-revert when they expire
- Commanded size changes (`set`, `reset`, `clear`) **smoothly animate** over ~0.8s with an ease-out curve instead of snapping instantly, with a configurable **sound + particle** on every change — toggle either one off, and pick your own sound/particle, via `ANIMATION`/`EFFECTS` in `setting.yml`; region-driven and automatic changes always stay instant and silent either way, so neither ever adds recurring cost
- Two drawn **particle animations** — `HELIX` (twin strands spiralling up the player) and `AURA` (rings rising and pulsing outward) — that scale with the player's size and follow them as they move, plus the classic one-shot `BURST`. Pick the style and its length from the config GUI
- Runs on vanilla `Attribute.SCALE` — nothing to install client-side

### 🗺️ Region & World Control
- **Own region system** — mark two corners, name it, done. No other plugin needed
- **WorldGuard, optional** — use its regions too, switch it on or off live, or **import** the ones you want and stop depending on it
- **DENY-REGION** — forces everyone back to normal size (1.0x) while inside
- **SIZE-REGION** — forces a specific size per region
- **DENY-WORLD** — forces normal size (1.0x) while in the world
- **SIZE-WORLD** — forces a specific size while in the world
- Worlds behave exactly like regions: visual-only while inside, never written to the database, restored on leaving. A region the player is standing in always takes precedence over the world
- A player's active temporary size is preserved across a region/world visit and resumes with the correct time remaining when they leave
- `sizechange.bypass` lets staff ignore region/world enforcement entirely

### ⚔️ PvP Combat Tag
- Two players damage each other → **both** are "in combat" for a configurable time (default 15s); every fresh hit refreshes it
- While tagged, size is forced to a configurable value (default 1.0x) — visual-only, restored when the tag ends, and it **outranks region/world overrides**
- Per-region exclusions: if either player is inside an excluded region on the hit, nobody is tagged
- Independent **action bar**, **boss bar** (configurable colour/overlay) and **chat** feedback — toggle each on its own
- `sizechange.bypass` players are never tagged; `/sizechange combat <check|clear> <player>` for staff

### 💾 Flexible Database
- **SQLite** by default — zero setup, ideal for most servers
- **MongoDB** support for networks and multi-server setups
- No libraries to install: Gson and SQLite ship with the server, and the MongoDB driver is downloaded at startup only if you select MongoDB

### ⚡ Performance
- Fully asynchronous database reads/writes — no main-thread I/O
- Changes are saved the moment they happen, and failed writes are retried — no periodic scan of all players
- One lightweight task for the whole plugin instead of one per player
- Folia-native scheduling: each player is handled on their own region thread
- Temporary sizes and their expirations survive server restarts
- Thread-safe caches throughout

### 🛠️ Admin Experience
- Brigadier-powered command with tab completion everywhere and clickable replies
- **One command, one menu:** `/sizechange`. Click a player, region or world, click a size, done — nothing to save, no YAML, no reload
- **Modules:** players, regions, worlds, combat, effects. Right click turns a module on or off (all but players)
- Making a region takes no commands to remember: *New region*, click two corners, type a name, choose the size
- Every menu is configurable in `menu.yml` — title, rows, frame, slots, materials, names and lore
- Fully customizable messages — MiniMessage tags, hex colors (`&#RRGGBB`), and legacy `&`/`§` codes all supported
- A ready-to-copy **DeluxeMenus template** (`deluxemenu_template.yml`, generated on first run) — a self-service size picker players can open themselves, no permissions needed (requires the separate, optional DeluxeMenus plugin)
- **PlaceholderAPI** support (optional) — `%sizechange_size%`, `%sizechange_temporary_remaining%`, … for scoreboards, tab, holograms, etc.

## 📋 Commands

The only command is **`/sizechange`**. Everything has tab completion, an
unfinished command answers with its usage, and most replies have a clickable next step.

| Command | Description | Permission |
|---|---|---|
| `/sizechange` | The menu, with everything | `sizechange.config` (only the players: `sizechange.list`) |
| `/sizechange set <player> <size> [duration]` | Set a size (`0.0625`–`16.0`), for ever or for a while | `sizechange.permanent.set` / `sizechange.temporary.set` |
| `/sizechange reset <player>` | Back to normal | `sizechange.permanent.reset` |
| `/sizechange wand` | Mark the two corners of a new region | `sizechange.region` |
| `/sizechange create [name]` | Create it; asks for the name if you leave it out | `sizechange.region` |
| `/sizechange reload` | Reload every file | `sizechange.reload` |
| — | Ignore region and world sizes, and combat tags | `sizechange.bypass` |

All of them also need `sizechange.help`, the permission for `/sizechange` itself.

**Advanced commands.** The console always has these; players only with `COMMANDS.ADVANCED: true` in `setting.yml`:
`extend <player> <duration>`, `clear <player>` (temporary size), `view <player>`, `combat <check|clear> <player>`, `info`
and `region ...`. The older long forms (`permanent set`, `temporary clear`, ...) still work from the console.

### 🗺️ Regions

1. `/sizechange` → Regions → **New region** (or `/sizechange wand`)
2. Left click one corner, right click the other
3. Click **[Create region]** in chat and type a name (**[Full height]** first, if you want it from bottom to top)
4. Choose the size

The rest are advanced commands, see above:

| Command | Description |
|---|---|
| `/sizechange region size <name> <size\|deny\|none>` | Change the size. Works for WorldGuard's regions too |
| `/sizechange region redefine <name>` | Move it to the corners you have marked |
| `/sizechange region priority <name> <number>` | If regions overlap, the highest one that has a size wins |
| `/sizechange region delete <name>` | Delete, after a confirmation |
| `/sizechange region info <name>` · `here` · `list [page]` | Look at them |
| `/sizechange region import <names...\|*>` | Copy the regions you choose, or all, from WorldGuard |
| `/sizechange region worldguard <on\|off>` | Whether WorldGuard's regions count |

**Leaving WorldGuard:** `/sizechange region import spawn arena`, then `/sizechange region worldguard off`. Boxes and polygons are copied with
their priority and keep the size they had. WorldGuard's originals are never modified, so its protection flags keep
working. An imported region replaces the original for sizes only; importing it again never overwrites your changes.

Duration formats: `s` (seconds), `m` (minutes), `h` (hours), `d` (days) — e.g. `30s`, `5m`, `2h`, `1d`.

> All permissions default to `op`, except `sizechange.bypass` which defaults to `false`. Assign them explicitly with your permissions plugin (LuckPerms, etc.) if you don't want every OP to have full access.

## ⚙️ Requirements

- **Minecraft:** 1.21.4 or newer, including 26.x — the same jar for every version
- **Server:** Paper, Purpur, Pufferfish or Folia — not Spigot
- **Java:** whatever your server needs (21 for 1.21.x, 25 for 26.x)
- **WorldGuard + WorldEdit:** optional, only if you want to use or import its regions. Use the build made for your Minecraft version. On Folia, WorldGuard exists only for 1.21.11 and newer (7.0.16+, experimental)
- **Database:** none required by default (SQLite); MongoDB 4.0+ only if you opt into it
- **PlaceholderAPI:** optional — the expansion registers itself automatically when it's installed

## 📦 Installation

1. Download `SizeChange.jar` (or build it — see [Build](#build) below)
2. Drop it into your `plugins/` folder
3. *(Optional)* Install **WorldGuard** and **WorldEdit** if you want to use or import their regions
4. Start the server once to generate `setting.yml`, `message.yml`, `menu.yml`, and an optional `deluxemenu_template.yml`
5. *(Optional)* Set `DATABASE.TYPE` to `MONGODB` in `setting.yml` if you're running a network
6. Restart or `/sizechange reload`

---

# 🔧 Technical Documentation

The following is aimed at whoever administers the plugin at a low level or wants to edit the source code.

## ⚙️ Configuration

All three config files (`setting.yml`, `message.yml`, `menu.yml`) **auto-update on their own** when you drop in a
new plugin version: on startup, any key a newer version introduced that your existing file doesn't have yet gets
added automatically (with its default value) — including a new key added *inside* a section you already have (e.g.
if a future update adds a new option under `ANIMATION`), not just entirely new top-level sections. Anything you've
already set is never touched or overwritten. The one exception is `DENY-REGION`/`SIZE-REGION`/`DENY-WORLD`/`SIZE-WORLD`:
those hold your own region and world names, not a fixed schema, so they're only ever filled in if the whole section
is missing — an update can't tell "a new key this version added" apart from "an entry you deliberately deleted," so
it never edits them once they exist. (They ship empty, so an update can never silently start forcing a size in a
world you didn't configure.)

### `setting.yml` - Main Configuration

```yaml
# The parts of the plugin. Turning one off keeps its settings.
MODULES:
  REGIONS: true
  WORLDS: true
  COMBAT: true
  EFFECTS: true

# true gives players the advanced commands too.
COMMANDS:
  ADVANCED: false

# TYPE must be exactly "SQLITE" or "MONGODB" — anything else falls back to
# SQLite with a console warning.
DATABASE:
  TYPE: "SQLITE"

  SQLITE:                    # used only when TYPE is "SQLITE"
    FILE: "database/players.db"  # subfolder + the .db-wal/.db-shm files are created automatically

  MONGODB:                   # used only when TYPE is "MONGODB"
    URI: "mongodb://localhost:27017"
    DATABASE: "size_plugin"
    COLLECTION: "players"

# Smooth size transition for permanent set/reset and temporary set/clear
# (~0.8s, ease-out). Set to false for an instant change instead.
ANIMATION:
  ENABLED: true

# Sound + particle played once when a command actually changes a player's size.
# Sound and particle are independent — each has its own ENABLED toggle. NAME must
# be a valid org.bukkit.Sound / org.bukkit.Particle name.
EFFECTS:
  SOUND:
    ENABLED: true
    NAME: "ENTITY_SLIME_SQUISH"
  PARTICLE:
    ENABLED: true
    NAME: "FLAME"     # bright single-point particles read best; POOF looks faint
    STYLE: "HELIX"    # HELIX, AURA or BURST
    DURATION: 50      # ticks; HELIX/AURA only

# PvP combat tag. Both players are tagged for DURATION seconds on a mutual hit
# (each hit refreshes it); size is forced to SIZE while tagged, outranking any
# region/world override, and restored when it ends. No tag if either player is
# in an EXCLUDED-REGIONS region on the hit. sizechange.bypass players are exempt.
COMBAT:
  DURATION: 15
  SIZE: 1.0
  EXCLUDED-REGIONS: []
  DISPLAY:               # each independent
    ACTIONBAR: true
    BOSSBAR: true
    CHAT: true
  BOSSBAR:
    COLOR: "YELLOW"      # PINK, BLUE, RED, GREEN, YELLOW, PURPLE, WHITE
    OVERLAY: "NOTCHED_10" # PROGRESS, NOTCHED_6/10/12/20

# Whether WorldGuard's regions count too. The plugin's own always do.
REGIONS:
  WORLDGUARD: true

# Region names, own or WorldGuard's. Size is forced to 1.0 (normal) while a player is
# standing inside any of these — their permanent/temporary size isn't lost,
# just hidden until they leave. Manageable in-game via /sizechange.
DENY-REGION:
  - "spawn"
  - "pvp_arena"

# Region name -> forced size, same behavior as DENY-REGION above
# but with a specific value per region instead of always 1.0.
SIZE-REGION:
  mini_game: 0.3   # Players shrink
  giant_zone: 3.0  # Players grow

# World names. Size forced to 1.0 (normal) while a player is in the world —
# same visual-only behavior as DENY-REGION, but world-wide. A region the
# player stands in still takes precedence. Ships empty; manageable in-game
# via /sizechange.
DENY-WORLD:
  - "world_nether"

# World name -> forced size, same behavior as DENY-WORLD but with a specific
# value per world instead of always 1.0. Ships empty.
SIZE-WORLD:
  minigames_lobby: 0.5
```

### `message.yml` - Customizable Messages

Every text of the plugin, grouped by topic, with comments. MiniMessage tags (including click and hover), `&#RRGGBB` and
`&` codes work. The default palette is white for values, gray for text and yellow for accents. `prefix` goes in front of
single-line messages; lists are sent exactly as written, and an empty text silences the message. The placeholders of each
message are the ones its default text uses; region messages also have `{arg}`, the name ready to use inside a click action.

### `regions.yml` - Own Regions

Written by `/sizechange region`; if you edit it by hand, run `/sizechange reload`. It only says **where** each region is. The size stays in
`setting.yml` under `DENY-REGION` / `SIZE-REGION`, by name, the same as for WorldGuard's regions.

```yaml
regions:
- name: arena
  world: world
  priority: 0
  min: 100 60 100
  max: 140 90 140
- name: lake            # polygons come from WorldGuard imports
  world: world
  priority: 5
  min-y: 40
  max-y: 80
  points:
  - 0 0
  - 30 4
  - 12 25
```

An entry that cannot be read is skipped with a warning but kept in the file, and a file with a syntax error is never
overwritten.

### `menu.yml` - Menus

You never need to edit it: it only changes how the menus look. The file explains every option:

- **Items** have `slot` (`-1` hides it), `material`, `name`, `lore` and optionally `glow`.
- **Menus** have `title`, `rows` and `frame` (`full`, `bottom` or `none`). Lists fill whatever the frame leaves free.
- **`common`** is shared by all of them: frame, back / close / page buttons, click sound, the on / off texts and the
  click hints.
- **`size-editor`** takes as many `buttons` as you like (`set: 2.0` is a size, `add: 0.5` a step), and the `durations`.

| Screen | Section |
|---|---|
| `/sizechange` | `main` |
| Players, regions, worlds | `players`, `regions`, `worlds` |
| Choose a size | `size-editor` |
| Delete a region | `confirm-delete` |
| Combat | `combat`, `excluded-regions` |
| Effects | `effects`, `pick-sound`, `pick-particle` |

The region and world lists show everything that exists, the ones with a size first. Size `1.0` is stored in `DENY-REGION` /
`DENY-WORLD`, any other in `SIZE-REGION` / `SIZE-WORLD`. A world with a dot in its name can only have size `1.0`.

`menu-version` is the layout version. A `menu.yml` from an older layout is renamed to `menu-old.yml` and a new one is
created; copy over any change you had made. `message.yml` works the same way (`message-version`).

### `deluxemenu_template.yml` - Self-Service Size Picker (optional)

Generated in `plugins/SizeChange/` on first run, alongside the other config files — but unlike them, SizeChange
never reads it. It's a ready-made menu in DeluxeMenus' own format, meant to be copied into
`plugins/DeluxeMenus/menus/` if you have that plugin installed (it's a separate, optional dependency — not
required by SizeChange). It gives regular players a GUI with preset permanent/temporary sizes they can apply to
themselves.

Every button runs `/sizechange ...` prefixed with `[console]`, which executes it as console and **skips
SizeChange's own permission checks** — that's what lets a player without `sizechange.permanent.set`/
`sizechange.temporary.set` use the menu on themselves. Do **not** grant players those real permissions thinking
they need them for the menu — they don't, and if they have them they can also run `/sizechange` manually against
any other player, not just themselves. Leave those permissions at their default (`op`); the menu buttons work
regardless, because console execution bypasses the check entirely.

One item, `permanent_vip_giant`, shows a different kind of gate: a **DeluxeMenus click requirement** (not a
SizeChange permission) on a made-up node like `sizechange.menu.vip`, handed out via your rank plugin. The item is
always visible; clicking it checks the requirement — with the permission, `left_click_commands` run and the resize
happens; without it, `deny_commands` run instead (just a message) and the resize command never executes. Use this
pattern for any preset you want to reserve for a specific rank. Note: DeluxeMenus' `has permission` requirement
type needs **Vault** installed — without it, this specific button's gate won't work even though the rest of the
menu will.

### PlaceholderAPI (optional)

If PlaceholderAPI is installed, an expansion registers itself on startup (no `/papi ecloud` download — it ships
inside the plugin). All placeholders read live in-memory state, so the size ones only resolve for **online**
players (an offline player gives an empty string; the booleans still answer):

| Placeholder | Value |
|---|---|
| `%sizechange_size%` | current visible size, 2 decimals (`%sizechange_size_raw%` for full precision) |
| `%sizechange_permanent_size%` | the player's real permanent size (ignores an active temp or a region/world override) |
| `%sizechange_temporary_active%` | `true` / `false` |
| `%sizechange_temporary_size%` | the temp size, or empty |
| `%sizechange_temporary_remaining%` | e.g. `4m 12s`, or empty |
| `%sizechange_temporary_remaining_seconds%` | integer seconds, or `0` |
| `%sizechange_override_active%` | `true` while a DENY/SIZE region or world is forcing the player's size |
| `%sizechange_combat_tagged%` | `true` / `false` |
| `%sizechange_combat_remaining%` | seconds left on the combat tag, or `0` |

---

## 🔧 Technical Features

### Data Persistence

- **Write-through**: every change is written to the database immediately. If a write fails it is kept in memory
  and retried every minute, and once more on shutdown, which waits for queued writes.
- **The saved size never comes from the player's scale attribute**, which can be showing an override, a temporary
  size or an animation frame. As a consequence, a scale set by another plugin or by `/attribute` is not adopted
  as the player's permanent size.
- **A failed read is never treated as "new player"**: that player's data is left untouched until they rejoin.
- **On connect**: restores the saved permanent size; if they had an active temporary size that hadn't expired, it's
  restored with the remaining time calculated from its saved expiration.
- **Temporary sizes**: persist across server restarts as long as they haven't expired.

### Optimized Performance

- **Asynchronous operations**: DB reads/writes without blocking the main thread.
- **One repeating task** (`PlayerTicker`, every 10 ticks) drives all expirations and the combat countdown. It does
  a few map lookups per online player and touches a player only when something is due for them, or while there are own
  regions to look up: a scan of the regions of that player's world, two comparisons each for most of them.
- **In-memory data**: menus, commands and placeholders read online players from memory, never from the database.
- **Particles** are sent only to players within 32 blocks, looked up once per frame.
- **Scoped animation**: `SizeAnimator` runs a short (~16 tick / 0.8s, ease-out) repeating task only for
  command-triggered size changes (`set`, `reset`, `clear`) — toggleable via `ANIMATION.ENABLED`
  in `setting.yml`. Region crossings, automatic temporary-size expiration, and the join-time restore all
  keep calling `SizeManager.setSize()` directly (instant, no task) regardless of that setting — those can fire far
  more often than a player types a command, so they never animate even when the toggle is on.
- **Scoped effects**: same command-triggered changes also play a sound and/or particle once per change.
  `EFFECTS.SOUND` and `EFFECTS.PARTICLE` in `setting.yml` are fully independent — each has its own `ENABLED` toggle
  and `NAME`, and the whole `EFFECTS` block is independent of `ANIMATION.ENABLED`, so any combination works (smooth
  motion + only a particle, instant snap + only a sound, nothing at all, …). An invalid `NAME` logs a console
  warning and is skipped rather than crashing anything. An older single-toggle `EFFECTS` block
  (`ENABLED` + string `SOUND`/`PARTICLE`) is migrated to the new shape automatically on first load, preserving both
  the on/off state and any custom names.

### Particle Animations

`ParticleAnimator` draws the particle half of an effect. `EFFECTS.PARTICLE.STYLE` picks the shape and
`EFFECTS.PARTICLE.DURATION` its length in ticks (default 50 = 2.5s):

| Style | Shape |
|---|---|
| `HELIX` *(default)* | The full double spiral (2 strands, ~2.5 turns) redrawn every other tick — spinning, radius pinched at the feet and head so it reads as a cocoon |
| `AURA` | Four full rings at staggered heights, each looping feet→head and widest at chest height, the whole set spinning |
| `BURST` | The original one-shot puff, kept so an existing `setting.yml` keeps behaving the same |

`HELIX`/`AURA` run as a per-player repeating task that **redraws the entire shape every other tick** (~68 / ~88
points) rather than tracing it with a few particles, and a `sin` envelope over the run makes it bloom out of
the player, hold, then draw back in. It re-reads the player's location each frame so it follows them, and
scales with the target size (clamped to `0.35`–`4.0`, so a 16x giant doesn't paint a 30-block helix). The
task self-terminates when the player goes offline; `SizeAnimator.cancel()` deliberately does **not** touch it
(that method fires mid-`animateTo`, right after the effect starts).

Every point is spawned with `count=1`, zero offset and zero `extra` — Bukkit's usual `count`+offset form
scatters particles randomly in a box and `extra` launches them, which is what made the old effect spray. With
count 1 and no speed a particle stays exactly where placed. Particles that need a data object (`DUST`,
`BLOCK`, `ITEM`, …) get a sensible default so every entry in the picker menu is usable. Bright single-point
particles (`FLAME`, `END_ROD`, `SOUL_FIRE_FLAME`, `ELECTRIC_SPARK`, coloured `DUST`) read best; `POOF`/`CLOUD`
look faint.

### Regions & Worlds

- **One entry point** (`RegionManager`): merges own regions (`RegionStore`) and WorldGuard's (`WorldGuardHook`), highest
  priority first. An own region hides WorldGuard's region of the same name in the same world.
- **Own regions** are looked up by `PlayerTicker` every 10 ticks, so entering or leaving one shows within half a second,
  however the player got there.
- **WorldGuard regions** are reported by a WorldGuard session `Handler`, instantly. On Folia they are also looked up every
  10 ticks, because Folia fires no event for some short teleports.
- **World changes and respawns**: `PlayerListener` handles `EntityAddToWorldEvent` and refreshes the player 2 ticks
  later. (`PlayerChangedWorldEvent` is never fired on Folia.)
- **Precedence** (`OverrideManager`): **combat tag → region → world → temporary → permanent**.
  Each level only applies when nothing above it does; the visible size is always the topmost active one.
- **Applied on join**: if the player is already inside a DENY/SIZE region *or* world when they join, it's
  applied 3 seconds after join (`OverrideManager.refresh`).
- **Caches**: `DENY-REGION`/`SIZE-REGION` (RegionManager) and `DENY-WORLD`/`SIZE-WORLD`
  (WorldManager) are cached in memory and reloaded with `/sizechange reload` (which also reloads
  `setting.yml`, `message.yml` and `menu.yml`).
- **Automatic restore on exit**: retrieves the saved size (permanent or temporary with remaining time) and
  reapplies it — unless a lower-precedence override (a world, when leaving a region) still applies.
- **No persistence**: size changes caused by regions or worlds are never written to the database.
- **Expiration inside a region/world**: if a temporary size expires while the player is still inside a
  DENY/SIZE region or world, the forced size stays in effect instead of immediately restoring the original.

### PvP Combat Tag

- **Trigger**: `EntityDamageByEntityEvent` at `MONITOR` / `ignoreCancelled` — only a hit that actually landed
  (not cancelled by a PvP flag or protection plugin) counts. The damager is resolved through a projectile to
  its player shooter. `CombatListener` → `CombatTagManager.onPvpHit(attacker, victim)`.
- **Both players** get tagged for `COMBAT.DURATION` seconds; each new hit re-stamps the expiry. `COMBAT.SIZE`
  is applied by `OverrideManager`, at the top of the precedence chain.
- **Exclusions** are checked only when the hit lands: if either player is in a `COMBAT.EXCLUDED-REGIONS`
  region, neither is tagged. A tag already running is *not* cancelled by walking into an excluded region.
- **`PlayerTicker`** drives the countdown: updates the action bar / boss bar for each tagged player and,
  when a timer hits zero, calls `OverrideManager.refresh` to restore the real size (region/world
  still in effect, active temp with remaining time, or permanent).
- **Displays** (`COMBAT.DISPLAY.ACTIONBAR` / `BOSSBAR` / `CHAT`) are independent; the boss bar colour/overlay
  come from `COMBAT.BOSSBAR`. All text is `message.yml` (`combat-*` keys, `{seconds}` placeholder).
- `sizechange.bypass` players are never tagged. On quit the tag is dropped; tags do not survive a relog.

---

## 📊 Database Comparison

| Database    | Requires external server | Recommended for            | Advantages                                  |
|-------------|---------------------------|----------------------------|----------------------------------------------|
| **SQLite**  | No                        | Most servers                | Simple, fast, no extra configuration          |
| **MongoDB** | Yes                       | Networks / large servers    | Scalable, shareable across multiple servers   |

**Recommendation:** use **SQLite** unless you already run a network with a shared MongoDB.

---

## 📖 Full Examples

### Example 1: Survival Server with VIPs

```yaml
# setting.yml
DATABASE:
  TYPE: "SQLITE"

SIZE-REGION:
  vip_lounge: 1.5
```

```bash
/sizechange set VIPPlayer1 1.2
/sizechange set VIPPlayer2 1.2
```

### Example 2: Mini-Game "Giant vs. Ants"

```bash
/sizechange set GiantPlayer 5.0 10m
/sizechange set Player1 0.2 10m
/sizechange set Player2 0.2 10m
```

### Example 3: Balanced PvP Zone

```yaml
# setting.yml
DENY-REGION:
  - "pvp_arena"  # Everyone forced to 1.0 size inside the PvP zone
```

---

## 🔄 How It Works

### Permanent Size Change

```
1. Run: /sizechange set Player1 2.0
2. Changes the Attribute.SCALE attribute
3. Saves to the DB asynchronously
4. Persists across sessions
```

### Temporary Size

```
1. Run: /sizechange set Player1 3.0 10m
2. Keeps the permanent size as the one to go back to
3. Applies the temporary size (3.0)
4. Stores the expiration time
5. The state (permanent size, temporary size, expiration) is saved to the DB right away
6. If they reconnect before it expires: the temporary size is restored with the remaining time
7. On expiration: automatically restores the original size
   (or keeps the forced size if the player is still inside a DENY/SIZE region)
```

### Regions

```
Player enters "mini_game" (SIZE-REGION: 0.3)
  → Changes to 0.3x

Player leaves "mini_game"
  → If they had an active temporary size, restores it with the recalculated remaining time
  → Otherwise, restores the permanent size
  → (If they're now in a DENY/SIZE world, that world's forced size applies instead)
  → Does NOT modify the database
```

### Worlds

```
Player teleports into a DENY-WORLD / SIZE-WORLD
  → EntityAddToWorldEvent → refresh 2 ticks later
  → No relevant region here → world's forced size applied (visual only)

Player leaves the world
  → Recompute → no override left → restore temporary (with remaining time) or permanent size
  → Never touches the database
```

---

## 🚨 Troubleshooting

### Plugin doesn't start

```
✅ Check that the server is Paper, Purpur, Pufferfish or Folia 1.21.4+
✅ Check the Java version (21 for 1.21.x, 25 for 26.x)
✅ Check the console logs
```

### Database won't connect

```
✅ Check the configuration in setting.yml
✅ If it's MongoDB: verify the server is running and the URI is correct
✅ If it's SQLite: verify write permissions in the plugin's folder
```

### Sizes don't persist

```
✅ Check that TYPE in setting.yml is correct (SQLITE or MONGODB)
✅ Check that the file/collection is being created
✅ Check for connection errors in the console
```

---

## 🔧 Development

### Project Structure

```
src/main/java/dev/anhuar/
├── SizeChange.java             # Plugin's main class
├── SizeChangeLoader.java       # Downloads the MongoDB driver when it is selected
├── command/
│   ├── SizeCommand.java         # /sizechange
│   ├── RegionCommand.java       # /sizechange wand, create and region
│   └── Arguments.java           # Shared arguments, completion and usage answers
├── db/
│   ├── DatabaseThreads.java    # Per-player ordered DB threads
│   ├── Database.java           # Persistence interface
│   ├── SQLiteDB.java            # SQLite implementation
│   └── MongoDB.java             # MongoDB implementation
├── handler/
│   ├── CommandHandler.java
│   ├── ListenerHandler.java
│   └── ManagerHandler.java
├── listener/
│   ├── PlayerListener.java      # Join/quit/respawn/world change
│   └── CombatListener.java      # EntityDamageByEntity -> combat tag
├── hook/
│   ├── RegionHook.java          # Regions of another plugin; does nothing without WorldGuard
│   ├── WorldGuardHook.java      # The only class that uses WorldGuard
│   └── PlaceholderHook.java     # PlaceholderAPI expansion (%sizechange_...%)
├── manager/
│   ├── PlayerDataManager.java   # Permanent sizes, saving and retries
│   ├── Module.java              # What can be turned on or off
│   ├── SizeManager.java         # Reads/writes Attribute.SCALE (instant)
│   ├── SizeAnimator.java        # Smooth ~0.8s interpolation, command-triggered changes only
│   ├── ParticleAnimator.java    # Drawn particle shapes (HELIX / AURA / BURST)
│   ├── OverrideManager.java     # Decides the visible size (combat/region/world/temp/permanent)
│   ├── PlayerTicker.java        # The single repeating task
│   ├── AttributeModifierManager.java # Modifiers saved by older versions (no command any more)
│   ├── RegionManager.java       # Own + WorldGuard regions, and the size each one forces
│   ├── RegionStore.java         # Own regions, regions.yml
│   ├── SelectionManager.java    # Region wand and marked corners
│   ├── WorldManager.java        # DENY-WORLD / SIZE-WORLD cache
│   ├── CombatTagManager.java    # PvP combat tags, countdown, bossbar/actionbar
│   └── TemporarySizeManager.java # Temporary sizes and their expiration
├── menu/
│   ├── MenuHolder.java          # What each slot does; blocks taking items
│   ├── MenuView.java            # Draws a screen from menu.yml; every menu is built with it
│   ├── MenuItemFactory.java     # Builds an ItemStack from menu.yml
│   ├── ChatInputManager.java    # Text typed in chat (with "cancel")
│   ├── MainMenu.java            # /sizechange, the modules
│   ├── RulesMenu.java           # Regions, worlds, regions without combat
│   ├── SizeMenu.java            # Choose a size with buttons
│   ├── PickerMenu.java          # Choose from a list, with search
│   ├── SettingsMenu.java        # Combat and effects
│   └── PlayerListMenu.java      # Online players and their sizes
├── model/
│   ├── PlayerData.java
│   ├── Region.java              # Own region: box or polygon
│   └── TemporarySizeData.java
└── util/
    ├── ColorUtil.java
    ├── ConfigUtil.java
    ├── MessageUtil.java
    └── Tasks.java               # All scheduling (Paper + Folia)
```

### Build

```bash
./gradlew clean shadowJar
# JAR at: build/libs/SizeChange-1.0-SNAPSHOT.jar
```

### Tests

```bash
./gradlew test
```

The tests (JUnit 5) cover the pure logic that doesn't depend on the server: duration
parsing and formatting (`DurationUtil`) and temporary size state (`PlayerData`,
`TemporarySizeData`, `Region`), plus the SQLite storage, `regions.yml` and the default messages. Logic that touches the Bukkit or WorldGuard API isn't covered
and requires testing on a real server.

Stack: `paper-api` `1.21.4` (no server internals, so one jar runs on every later version), Java 21 (toolchain),
WorldGuard/WorldEdit and PlaceholderAPI `compileOnly`, Lombok. Gson and the SQLite driver ship with the server;
`SizeChangeLoader` downloads the MongoDB driver.

For Folia compatibility, never use `Bukkit.getScheduler()`: go through `Tasks`, and touch a player only on that
player's thread.


---

## ✨ Advanced Features

### Auto-Cleanup

- All in-memory data of a player is cleared when a player disconnects.

### Error Handling

- If WorldGuard isn't installed: only the plugin's own regions are used, everything else works.
- If the database connection fails (10s timeout): the plugin disables itself with a clear console error.

### Thread-Safety

- Shared state is held in `ConcurrentHashMap`s of immutable values, readable from any thread.
- Every interaction with a player runs on the thread that owns them: the main thread, or their region's on Folia.

---

## License

This project is licensed under the [GPL-3.0 License](LICENSE).

---

**Author:** Anhuar Dev
