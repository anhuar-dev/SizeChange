# 🎮 SizeChange

Change any player's size on the fly — permanently or for a set duration — with region and per-world control (its own regions, WorldGuard's, or both) and database persistence. Built on Paper's native `Attribute.SCALE`, so there's no resource pack or client mod required.

---

## 🎯 Use Cases

- Roleplay servers with different races and sizes
- Mini-games with size-based mechanics (giants vs. ants, shrink challenges, etc.)
- PvP arenas that normalize every player to the same size
- Timed events and rewards (temporary giant/mini effects)
- Rank/VIP perks tied to a bigger size in specific zones

---

## 🚀 Features

### 📏 Dynamic Player Scaling
- Change player size from **0.0625x to 16x**, no reconnect required
- **Permanent** sizes persist across sessions; **temporary** sizes auto-revert when they expire
- Commanded size changes (`set`, `reset`, `clear`) **smoothly animate** over ~0.8s with an ease-out curve instead of snapping instantly, with a configurable **sound + particle** on every change — toggle either one off, and pick your own sound/particle, via `ANIMATION`/`EFFECTS` in `setting.yml`; region-driven and automatic changes always stay instant and silent either way, so neither ever adds recurring cost
- Two drawn **particle animations** — `HELIX` (twin strands spiralling up the player) and `AURA` (rings rising and pulsing outward) — that scale with the player's size and follow them as they move, plus the classic one-shot `BURST`. Style and length are picked from the config GUI
- Runs on vanilla `Attribute.SCALE` — nothing to install client-side

### 🗺️ Region & World Control
- **Own region system** — mark two corners, name it, done. No other plugin needed
- **WorldGuard, optional** — use its regions too, switch it on or off live, or **import** the ones you want and stop depending on it
- **DENY-REGION** — forces everyone back to normal size (1.0x) while inside
- **SIZE-REGION** — forces a specific size per region
- **DENY-WORLD** / **SIZE-WORLD** — same, but for a whole world; a region the player stands in takes precedence
- A player's active temporary size is preserved across a region/world visit and resumes with the correct time remaining when they leave
- `sizechange.bypass` lets staff ignore region/world enforcement entirely

### ⚔️ PvP Combat Tag
- Mutual PvP damage tags **both** players for a configurable time (default 15s), refreshed on every hit
- Size forced to a configurable value while tagged (default 1.0x), restored when it ends — **outranks region/world overrides**
- Per-region exclusions, plus independent **action bar / boss bar / chat** feedback (boss bar colour + overlay configurable)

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
- **PlaceholderAPI** support (optional, auto-registers) — `%sizechange_size%`, `%sizechange_temporary_remaining%`, `%sizechange_override_active%`, … for scoreboards, tab and holograms

---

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

---

## ⚙️ Requirements

- **Minecraft:** 1.21.4 or newer, including 26.x — the same jar for every version
- **Server:** Paper, Purpur, Pufferfish or Folia — not Spigot
- **Java:** whatever your server needs (21 for 1.21.x, 25 for 26.x)
- **WorldGuard + WorldEdit:** optional, only if you want to use or import its regions. Use the build made for your Minecraft version. On Folia, WorldGuard exists only for 1.21.11 and newer (7.0.16+, experimental)
- **Database:** none required by default (SQLite); MongoDB 4.0+ only if you opt into it
- **PlaceholderAPI:** optional — the expansion registers itself when it's installed

---

## 📦 Installation

1. Download `SizeChange.jar`
2. Drop it into your `plugins/` folder
3. *(Optional)* Install **WorldGuard** and **WorldEdit** if you want to use or import their regions
4. Start the server once to generate `setting.yml`, `message.yml`, `menu.yml`, and an optional `deluxemenu_template.yml`
5. *(Optional)* Set `DATABASE.TYPE` to `MONGODB` in `setting.yml` if you're running a network
6. Restart or `/sizechange reload`
