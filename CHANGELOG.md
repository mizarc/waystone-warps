# Changelog

All notable changes to this project will be documented in this file.

The format is based on Keep a Changelog, and this project adheres to Semantic Versioning.

Entries from 1.1.2 up are for this fork ("Waystones"). Entries from 1.1.0 down are the original Waystone Warps by Mizarc.
There is no full release from 1.2.0 to 1.4.x: 1.2.0-pre1 was a pre-release, and development then jumped to 1.5.0.

## [1.9.2] - Unreleased

### Fixed
- MySQL/MariaDB storage on Paper 26.2: the JDBC drivers are no longer expected on the server (Paper 26.2 has no MariaDB driver) but loaded by the plugin, so `type: MYSQL` works with either driver.
- With synchronous database writes, two writes at the same moment on SQLite could fail with "database is locked"; they now wait for each other.
- A value with both a quote and a brace (for example `{}`) in a `%placeholder%` no longer breaks the message it is put in.
- Editing a waystone name that holds a literal `&` followed by a colour code no longer loses the colour.
- Two threads saving the same waystone at once can no longer leave memory and the database on different versions until a restart.
- An extra waystone price that grows past the largest number no longer throws for money, and a stored cost of `Infinity` is no longer read as a real cost.
- The pending refunds file is no longer overwritten when it cannot be read.
- An update download that is redirected away from GitHub is refused.

### Internal
- About 300 new unit tests (money, updater, database, lifecycle, config and language, permissions, concurrency, fuzz, integrations) and CI workflows (coverage, smoke, upgrade, nightly, CodeQL, release). See `docs/testplan/`.

## [1.9.1] - 2026-12-09 - Skin prices & Overrides

### Added
- `skins_global_price` (default off): one price for every skin, whatever the skin packs say. It is a small section (`enabled`, `cost_type`, `cost`, `amount`) that follows the skin pack format: `ITEM` (for example `DIAMOND`, 1), `XP` (`level` or `experience`), `MONEY`, or `FREE` to make every skin free. It can be switched on and off at any time with `/ww reload`. Menus, previews and the skin change all follow it. Skins are then paid for in the menu, so shift-right-clicking the slab with a block does nothing while a real price is set (building a waystone by hand with a skin's block still works as before). It only changes what players pay from now on: whatever a player really paid for their current skin is still refunded when they change it, at the price they paid, even after the option is switched off. With `FREE`, a skin picked while the option is on was never paid for, so changing away from it later refunds nothing. Wrong values (a typo in the type, no amount, an item the server doesn't know) are reported at startup and the skin packs' own prices stay in use, so a typo never makes every skin free. `config.yml` moves to version 24.

### Changed
- After an update, the plugin renames its own jar so the file name matches the version (`Waystones-1.9.0.jar` becomes `Waystones-1.9.1.jar`) on the first start of the new version. Only the version number after the plugin name is replaced, so names like `Extras-Waystones-1.9.0-coolplugin.jar` keep their prefix and suffix. The update folder still uses the current file name, so updating keeps working. Servers that lock running jars (Windows) keep the old name. New option `update.rename_jar` (default `true`; `config.yml` moves to version 25).
- New config files now have `update.download: true`: a new release is downloaded into `plugins/update` and installs on the next restart, as the README always described. Existing servers keep their value; set it to `false` to only tell admins. (1.9.0 shipped with `false`.)
- `platform_replace_blocks` moved out of config.yml into its own file, `overrides/platform_replace_blocks.yml`, to keep the main config short. config.yml now holds the path (`platform_replace_blocks: "overrides/platform_replace_blocks.yml"`); the file is written the first time if missing and read again on `/ww reload`. The path must be a `.yml` file inside the plugin folder. An older config.yml that still has the list itself written under `platform_replace_blocks` keeps working untouched; to switch, copy the names into the file's `blocks:` list and put the path in config.yml. If the file is missing or can't be read, a warning is logged and the built-in list is used.
- Skin packs: a skin's main block is now its 2nd block (the full block at the lodestone spot) instead of its 1st (accent) block. It is the skin's default icon, its default name when none is given and what a SELF skin costs. `icon` and `cost` (for SELF, a block name such as `cost: OAK_LOG`) can still set them per skin. The bundled default pack sets `name`, `icon` and `cost` to each skin's key, so it looks and prices the same. A pack of your own that relied on the 1st block needs `icon`/`cost` set to it.
- Bundled skin packs wood, wool, ores and unique: every skin costs 1 of its own main block (the 2nd block, also its key), shows it as its icon, and can be bought by shift-right-clicking the slab with that block. Before, the price and icon followed the first block, which is the accent. Looks and skin keys are unchanged, so every waystone keeps its skin. Pack files are only written when missing: delete `default.yml`, `wood.yml`, `wool.yml`, `ores.yml` and `unique.yml` from the `skins` folder and run `/ww reload` (or restart) to get the fix; an old `default.yml` would now show and charge its 2nd block (a lodestone or chiseled block) until it is replaced.

### Fixed
- Plan: the Waystones tab failed with "Invalid card width: 18". Plan's dashboard breaks when a table has 3 or more columns, so the "Most used public waystones" table now has two columns (waystone with owner and world, teleports). The extension is now listed in Plan as "Waystones" (it was "Waystone Warps"); an old "Waystone Warps" entry may remain in Plan's database until removed.
- Plan: updating from 1.9.0 no longer leaves the Waystones tab broken with "Invalid card width: 18". 1.9.0 stored a 3-column table under the Plan entry "Waystone Warps", which Plan kept forever. On the first start after updating from 1.9.0, the plugin briefly registers a "Waystone Warps" entry with a two-column, empty table to overwrite it, then unregisters it again after a minute; it never runs again. Plan itself keeps the old entry in its database, so an empty "Waystone Warps" entry stays listed until you delete it from Plan's database.

## [1.9.0] - 2026-12-09 - PlaceholderAPI, Plan & Usage Counters

### Added
- `disabled_worlds` (default empty): worlds where waystones can't be built or used. Creating one there is refused with a message, waystones standing there are hidden from the lists and can't be teleported to, and nothing is deleted: take the world off the list and they work again.
- Startup config check: a few seconds after start and on `/ww reload` the console gets one warning per problem in config.yml (unknown item names, mistyped options such as a cost type, numbers that are out of range and what value is used instead, a missing default group or skin, unknown world names). It never stops the plugin.
- Bedrock players who have to pay items for an extra waystone now get a confirm form ("Pay 5x Diamond to create this waystone?") and the items are taken from their inventory, instead of the anvil menu.
- On/off switches for the other plugin links: `integrations.vault.enabled`, `integrations.towny.enabled` and `integrations.multiverse_inventories.enabled` (all `true`, so nothing changes until you switch one off; restart to apply). Each is used when its plugin is installed and ignored when it isn't.
- The startup config check also reports a map `icon_size` outside 8 to 64 and a Dynmap `min_zoom` outside -1 to 20, and says which value is used instead.
- `/ww waystones log` now also reads entries older than the ones kept in memory straight from the database (with `audit_log_max_entries: 0` the database keeps more than the 5000 held in memory). The newest matches are shown at once and the older ones follow a moment later, so the server never waits on the disk. Searching by the start of a waystone id works for old entries too.
- `database.backup_min_hours` (default 6, 0 to 168, SQLite only): the backup taken at every start is skipped when the newest one is younger than that, which spares a weak disk when the server restarts often. 0 backs up at every start. A start that has to upgrade the database always takes a backup first.
- Usage statistics (`usage_stats`, default `true`; `usage_flush_seconds`, default 300): the plugin counts how often each waystone is teleported to and how often each player uses waystones. Counting happens in memory, so a teleport does no database work; the totals are saved in the background (on a timer, together with other database writes that happen anyway, on world save and when the server stops), so a crash loses at most the last few minutes of counts. A deleted waystone's counter is kept while it is in the trash. Admin teleports are not counted. New database tables `warp_usage` and `player_usage` (SQLite and MySQL): back up `storage.sqlite` before the first start.
- `/ww waystones status` (and a Server status button in the admin waystone menu, with a form for Bedrock players): one read-only view of the database type, the write queue (waiting, saved, batches, last write time, last write error), how many waystones, discoveries, trashed waystones and audit entries there are, the usage counters (and how many are not saved yet), the newest database backup and its age, the running integrations and what the update checker knows. It reads memory only, so it is safe to run on a busy server. Permission `waystonewarps.admin.waystones.list`.
- Usage lines in the menus: the waystone management menu (on the icon button, owner and co-owners) and its Bedrock form show "Used 12 times, last 3 h ago" (or "Never used"), and the admin waystone view shows the same. Nothing is shown when `usage_stats` is `false`.
- PlaceholderAPI support: with PlaceholderAPI installed, other plugins (scoreboards, chat, tab lists) can use `%waystones_owned%`, `%waystones_limit%`, `%waystones_owned_remaining%`, `%waystones_discovered%`, `%waystones_teleports%`, `%waystones_total%`, `%waystones_total_teleports%` and `%waystones_most_used%`. With `parse_messages` on (default), the same `%waystones_*%` placeholders also work in this plugin's own messages (language overrides, skin text), even when PlaceholderAPI is not installed. Holograms and console messages get none, and text typed by players is never parsed.
- Plan support: with the Plan plugin installed, a "Waystones" tab shows per-player and server-wide waystone data. The top lists show PUBLIC and GLOBAL waystones only.
- A teleport counter for each player and each waystone is now kept in the database (table `warp_player_usage`). It is only stored for now; nothing in the game shows it yet. It follows the `usage_stats` switch and is saved together with the other usage counters.
- WorldGuard support: region flags `waystone-create` (placing a waystone), `waystone-use` (teleporting to a waystone inside the region) and `waystone-discover` (discovering one). All are allowed unless a region sets them to deny, for example `/rg flag spawn waystone-use deny`. Players with `waystonewarps.bypass.region` ignore the flags.
- bStats: anonymous usage numbers (plugin id 35925: database type, language, active integrations, Bedrock forms, number of waystones; no player data). Switch it off with `metrics.enabled: false` or for every plugin in `plugins/bStats/config.yml`. Needs a restart.
- `owner_transfer` (default `true`): the owner of a waystone can give it to a co-owner or to a player who has discovered it from the Co-Owners menu. Set it to `false` to keep transfers an admin-only action.
- `coowner_default_permissions`: the list of permissions a new co-owner starts with. The full list keeps the old behaviour; an empty list gives none at first.

### Changed
- A brand new `storage.sqlite` is now switched to WAL mode right after its first start-up instead of on the second start.
- Faster lookups: waystones are indexed by chunk, so loading a chunk and walking up to a waystone no longer go through every waystone of the world.
- New config files ship with safer, friendlier defaults (existing servers keep their values): `teleport_cancel_on_damage: true`, `teleport_pets: true`, `menu_action_cooldown: 3`, `discovery_proximity_radius: 4`, `boss_bar_enabled: true`, `soft_delete_days: 180` (the trash is emptied after 180 days instead of never) and `update.download: false` (admins are told about updates but nothing is downloaded unless you switch it on).
- The message for a teleport to a missing world now also covers worlds in `disabled_worlds`.
- Faster saving under load: database writes that pile up while the previous one is being saved (a busy server, or an admin deleting many waystones) are saved together in one transaction instead of one by one, on both SQLite and MySQL. An idle server saves each change straight away as before, and if a batch fails the changes are saved again one by one, so a single bad statement still only skips itself.
- Every option that connects to another plugin now lives under one `integrations:` section in config.yml: the web maps under `integrations.maps.bluemap`, `.dynmap`, `.squaremap` and `.pl3xmap`, Bedrock forms under `integrations.bedrock.forms_enabled`, and the new Vault, Towny and Multiverse-Inventories switches next to them. **Existing servers are moved over automatically** on the first start (`config_version` 20): every value you set is copied to its new place, the old `bluemap:`, `dynmap:`, `squaremap:`, `pl3xmap:` and `bedrock:` sections are removed, and the old file is kept as `config.yml.backup-v19`. Those old sections are not read any more.
- Under the hood the four web maps now share one base class, so a fifth map is one small class plus one line. Nothing about how the maps behave changed; the console lines they print now name the new option paths.
- `/ww reload` now also reloads the language files, so changed texts show up in the menus without a restart.
- PlaceholderAPI and Plan are now optional plugin links (`softdepend`), with the switches `integrations.placeholderapi.enabled`, `integrations.placeholderapi.parse_messages` and `integrations.plan.enabled` (all `true`). The plugin links are read at startup; `parse_messages` also applies on `/ww reload`. `config_version` is 23.

### Upgrading
- **Back up `storage.sqlite` (and your MySQL database, if you use one) first.** The database is upgraded to schema 13 on first start: one new, empty table (`warp_player_usage`), safe to run twice, on SQLite and MySQL. Servers coming from 1.8.0 also get the usage tables (`warp_usage`, `player_usage`).
- `config.yml` moves to version 23. The options that connect to other plugins move under `integrations:` and your old values are kept; the old file is saved as `config.yml.backup-v19`. The changed defaults above apply to new config files only; existing servers keep their values.

## [1.8.0] - 2026-12-07 - Update Checker, Web Maps & Tidier Config

### Added
- Update checker: looks at the GitHub releases page (`update.url`, default `https://github.com/storgephobia/waystones/releases`) 30 seconds after startup and then every `update.check_hours` (12). A newer release is downloaded into `plugins/update` and installs on the next restart; the running plugin is never swapped. Players with `waystonewarps.admin.update` are told when they join, and `/ww update` checks right away. Options under `update:` in config.yml: `enabled`, `url`, `download`, `check_hours`, `notify_admins`. Only https github.com links are accepted, files are fetched only from GitHub, the download must be a jar of this plugin and its SHA-256 is checked when GitHub provides one. Set `download: false` to be told without downloading.
- Pl3xMap support: with the Pl3xMap plugin installed, waystones show as icons in a toggleable "Waystones" layer on every world Pl3xMap maps, kept in step as waystones are created, renamed, moved, locked, skinned or deleted. Hovering shows the name; clicking shows the name, the owner and the coordinates. Private waystones stay hidden, like on the other maps. Each icon is a small diamond coloured like the waystone's name, or one PNG of your own. Options under `pl3xmap:` in config.yml: `enabled` (default true), `marker_set_label`, `show_access_levels` (PUBLIC and GLOBAL), `show_owner`, `icon` (empty = built-in, or a PNG file name in the plugin folder), `icon_size` (20) and `hide_by_default` (false). A layer Pl3xMap loses (`/map reload`, or a world it starts mapping later) is rebuilt from the waystones within 30 seconds, or at once by the next waystone change. If Pl3xMap lists a world under a name this plugin cannot match, it says so once in the console.
- squaremap support: with the squaremap plugin installed, waystones show as icons in a toggleable "Waystones" layer on every world squaremap maps, kept in step as waystones are created, renamed, moved, locked, skinned or deleted. Hovering shows the name; clicking shows the name, the owner and the coordinates. Private waystones stay hidden, like on BlueMap. Each icon is a small diamond coloured like the waystone's name (the same as on BlueMap), or one PNG of your own. Options under `squaremap:` in config.yml: `enabled` (default true), `marker_set_label`, `show_access_levels` (PUBLIC and GLOBAL), `show_owner`, `icon` (empty = built-in, or a PNG file name in the plugin folder), `icon_size` (20) and `hide_by_default` (false). `/squaremap reload` throws squaremap's layers away, so a missing layer is rebuilt from the waystones within 30 seconds (or at once by the next waystone change); worlds loaded later get theirs the same way.
- Dynmap support: with the Dynmap plugin installed, waystones show as markers in a toggleable "Waystones" layer, added when Dynmap starts or reloads and kept in step as waystones are created, renamed, moved, locked, skinned or deleted. Clicking a marker shows the name, the owner and the coordinates. Private waystones stay hidden, like on BlueMap. Options under `dynmap:` in config.yml: `enabled` (default true), `marker_set_label`, `show_access_levels` (PUBLIC and GLOBAL), `show_owner`, `icon` (a Dynmap icon id, default `diamond`), `min_zoom` (default -1, always shown) and `hide_by_default` (default false). `/ww reload` applies them. The layer is not saved by Dynmap; it is rebuilt from the waystones each time, so nothing stale is left behind.
- Admin menu: a "Deleted waystones" view (the trash; click a waystone to restore it, with a "restore anyway?" question when something is built on the spot; needs `waystonewarps.admin.waystones.restore`) and an "Inactive waystones" view (choose 30, 60, 90, 180 or 365 days; click one to teleport, transfer or delete it). Both also exist as Bedrock forms.
- `/ww waystones restore <id> force` restores even when something is built where the waystone stood.
- `inactive_owner_max_removals` (default 0, no limit): the most waystones one REMOVE check deletes; the rest wait for the next check 6 hours later.
- `inactive_owner_exempt` (default empty): owners (UUIDs or player names the server knows) whose waystones the inactive-owner check never lists or touches.
- `zh_cn` translation of every key that was missing (audit log, trash, inactive owners, co-owner permissions, admin menu, payments, Bedrock forms, sorting).

### Changed
- config.yml is reorganised into clearer sections (updates, limits, teleporting, teleport cost, moving and discovering, menus, appearance, admin tools, web maps, Bedrock, database, advanced) with much shorter comments. No key was renamed and no default changed. Existing servers keep their own file and comments; only the new `update` section is added. `config_version` is 19 (the new `update` section, plus `dynmap`, `squaremap` and `pl3xmap` for servers coming from 1.7.0). Existing servers get the new sections added with the defaults and no values are changed.
- Restoring a deleted waystone now looks at the block where it stood first (on the thread that owns it, which Folia needs) and refuses when something other than air or a lodestone is there, so a build placed in the meantime is not overwritten. Use `force` to override. `config_version` is 15.

## [1.7.0] - 2026-12-06 - Admin Tools, Audit Log & MySQL

### Added
- Sort the waystone list by "recently used" or "nearest first" (new button in the Java menu, a dropdown in the Bedrock filter form). The tooltip shows how far each waystone is when it is in your world.
- Admin commands: `/ww waystones list <player>`, `near [radius]`, `tp <id>`, `delete <id>` and `transfer <id> <player>` (permissions `waystonewarps.admin.waystones.*`). Players have no commands for these.
- Admin menu: `/ww waystones menu` (permission `waystonewarps.admin.waystones.list`) lists every waystone, searchable by name, owner or the start of an id and filterable to this world or within 100 blocks of you (a form with a search box on Bedrock). Click one to teleport to it, give it to another player or delete it; each button needs its own permission (`.teleport`, `.transfer`, `.delete`), and deleting refunds the owner exactly as the command does. Players still have no commands.
- `menu_action_cooldown` (default 0, off): a pause between two skin changes or two renames by the same player.
- `discovery_proximity_radius` (default 0, off): walking within this many blocks of an undiscovered waystone discovers it, like right-clicking it. Private waystones are only found by players on their whitelist.
- Skins can play their own sounds and particles when someone teleports to a waystone wearing them: `departure_sound`, `departure_particle`, `arrival_sound` and `arrival_particle` in the skin pack file. They are added to the normal teleport effects; a value that is not valid is warned about and ignored.
- `teleport_pets` (default off, with `teleport_pets_radius` and `teleport_pets_max`): tame pets close by come along when their owner teleports. Sitting pets, mounts and pets carrying a passenger stay behind. Players need `waystonewarps.teleport.pets` (given by default).
- With `teleport_pets` on, mobs on the player's lead (`teleport_leashed`) and the mob the player is riding (`teleport_mounts`, rider still in the saddle) now come along too, and the lead stays attached. A mount with a second rider or too big for the landing spot stays behind. Every mob that arrives is protected from all damage for 10 seconds, and the landing spot makes room for a tall mount.
- Co-owner permissions: the owner chooses what each co-owner may do (change access, manage players, rename, change the icon, change the skin including swapping the slab, change the group, move the waystone). Click a co-owner in the Co-Owners menu to open their permission buttons (a form on Bedrock). A new co-owner starts with everything and existing co-owners keep everything. Deleting a waystone and appointing co-owners stay with the owner. The database is upgraded to schema 9 on first start: **back up `storage.sqlite` (and your MySQL database) first.**
- Audit log: every create, break, move, rename, lock change, skin change, transfer, admin delete and co-owner change (and waystones removed because their world is gone) is recorded with who did it and when. Read it with `/ww waystones log [player|id] [count]` (permission `waystonewarps.admin.waystones.log`); an id also finds the history of a waystone that no longer exists. Options `audit_log_enabled` (default on), `audit_log_retention_days` (90) and `audit_log_max_entries` (5000). Whitelist edits, icons, groups, teleports and discoveries are not logged. The database is upgraded on first start (schema 10 for the audit log, 11 for the trash below): **back up `storage.sqlite` (and your MySQL database) first.**
- Deleted waystones can be restored: with `soft_delete_days` not 0 (default -1: kept for ever; a number keeps them that many days), a waystone that is broken, deleted by an admin or removed as inactive is kept in a trash for that many days together with its co-owners (and their permissions), whitelist and discoveries. `/ww waystones trash [player]` lists the trash and `/ww waystones restore <id>` puts a waystone back (permission `waystonewarps.admin.waystones.restore`). A restore needs the world to be loaded and the spot to be free, renames a clashing name to "Name (restored)", drops a group that no longer exists, and is logged. Refunds are paid when a waystone is deleted as before, and a restored waystone is not refunded a second time. Waystones removed because their world is gone are not kept.
- Inactive-owner cleanup: with `inactive_owner_days` above 0 (default 0, off), a waystone whose owner and co-owners were all last on the server more than that many days ago, and that nobody has created, discovered or teleported to in that time, counts as inactive. `inactive_owner_action` chooses what happens: `FLAG` (default: one audit entry per waystone and a console message, nothing changes), `GLOBAL` (the waystone becomes global and stays so) or `REMOVE` (deleted like an admin delete: into the trash unless `soft_delete_days` is 0, and the owner's refund is kept for their next join). The check uses the server's own play data (nothing new is stored), runs a minute after startup and every 6 hours with the player data read off the main thread, never touches a waystone whose owner or co-owner is online, and never takes a player with no play data as gone. `/ww waystones inactive [days]` lists them (permission `waystonewarps.admin.waystones.list`). No database change.
- MySQL and MariaDB storage (`database.type`, with the `mysql` section for host, credentials, `table_prefix` and `import_from_sqlite`). The first start against an empty MySQL database copies everything from `storage.sqlite`, which is only read. If the database cannot be opened the plugin stops instead of falling back to SQLite. Do not point two servers at one database with the same `table_prefix`.
- `database.async_writes` (default on): database writes go through an ordered background queue that retries temporary failures and is flushed on shutdown, so the main thread never waits for the database.
- A console reminder after startup when deleted waystones are waiting in the trash, with `/ww waystones trash ignore` to hide the ones that are there now (it comes back only when another waystone is deleted) and `trash_startup_notice` (default on) to turn it off. The reminder is only printed on the console.
- Unit tests run in GitHub Actions (`unit-test.yml`) on every push.

### Changed
- `waystonewarps.teleport.interworld` and `waystonewarps.teleport.interworldgroup` are now given to everyone by default (they were op only), so players can use waystones in other worlds. Deny them in your permissions plugin to keep players in their own world.
- Looking up the waystones of a player, a world, a name or an access level, who discovered a waystone, where a player is whitelisted and which waystones someone co-owns no longer scans every waystone, so menus, discovery and name checks stay fast on servers with many waystones.
- Waystone structures and holograms are no longer built by loading every chunk that holds one at startup (Paper and forks). Each waystone is set up when its chunk loads, and shutdown only takes down waystones whose chunk is loaded. Folia still sets everything up at startup.
- Waystone displays are marked with a tag in their own data instead of a custom name. Displays from older versions are still recognised and replaced when their waystone is rebuilt.
- Changing a skin now refunds the old skin's cost to the player who paid for it, not to whoever changed it. If that player is offline the refund is kept and paid when they next join. Before, a co-owner changing the skin received what the owner had paid.
- Co-owners can relocate a waystone with the move tool, and still hit the move radius limit. (The 1.2.0-pre1 notes said they could not.) They still cannot delete a waystone or manage co-owners.
- Landing beside a waystone no longer breaks chests, barrels or other containers (their contents used to drop), nor unbreakable blocks. If the side you face is blocked, the nearest clear side is used instead; blocks are only broken when no side is clear.
- Holograms of private waystones no longer show their coordinates. The hologram updates when a waystone is locked or unlocked.
- Waystone particles are only shown within 32 blocks and the check is much cheaper on servers with many waystones.
- Skins that cost money now say "this server has no economy set up" when there is no Vault economy, instead of the generic "can't afford" message.
- BlueMap markers now set a `sorting` value (the waystone's x coordinate), so overlapping markers stack in a stable order. Not yet checked visually on a live map.
- `soft_delete_days` takes -1 (the default: deleted waystones are kept in the trash for ever), 0 (the trash is off, nothing is kept) or a number of days. Existing servers with a value in their `config.yml` keep it.

### Fixed
- Riding a boat, minecart or horse away, or being teleported by an ender pearl, another plugin or a command, now cancels a pending teleport at once instead of when the countdown ends.
- A co-owner could not use the move tool (only the owner or an admin could), although the menu button and the move rules allowed co-owners.
- Display entities left behind by a removed or moved waystone, or duplicated by an earlier run, are removed when their chunk loads.
- A waystone placed in creative mode no longer refunds one block when a survival player later changes its skin.
- The hologram coordinates line is now in the language files (`hologram.coordinates`).
- A waystone skin applied for free in creative mode and swapped for another skin later in survival could hand out a free block. Skins applied in creative now record that nothing was paid, so nothing is refunded for them.
- Removing waystones of deleted worlds (`/waystonewarps invalids remove` and `removeall`) now also removes their co-owners and discovery notification settings.
- Teleport arrival particles now play after an instant teleport to a waystone the player has not discovered, such as a global one.
- You are only charged for a teleport, and the cooldown only starts, when the teleport really happens. If another plugin cancels it you pay nothing.
- A timed teleport is cancelled if you have moved when the countdown ends, which also catches riding a boat or horse away. New option `teleport_cancel_on_damage` (off by default) also cancels it when you take damage.
- Permission, cooldown, world, cost and lock checks are now done as soon as you click, instead of after the countdown, and the "seconds remaining" message shows for instant teleports too.
- Breaking a waystone (three hits within ten seconds) no longer starts a background thread for every waystone hit.
- Players' temporary teleport data is cleared when they leave (a running cooldown is kept until it ends, so relogging does not skip it).
- Waystones in worlds that load after the server has started (for example with Multiverse) now get their structure and hologram when the world loads. `Vault` and `Multiverse-Inventories` are now soft dependencies so they load first.
- The platform block list is no longer re-read for every block of every teleport.
- When old `waystone_skins` are moved to a skin pack, the explanation comment for `skin_packs` is now written to `config.yml` as well.

### Upgrading
- **Back up `storage.sqlite` (and your MySQL database, if you use one) first.** The database is upgraded from schema 8 to 11 on first start (co-owner permissions, audit log, trash) and `config.yml` moves to version 14. Existing settings are kept; new options are added with their defaults.
- Deleted waystones are now kept in the trash for ever by default (`soft_delete_days: -1`). Set it to 0 for the old behaviour (nothing is kept) or to a number of days to let old entries expire.

## [1.6.0] - 2026-12-03 - Skin Packs & Bedrock Icons

### Added
- Skin packs. Instead of one `waystone_skins` list in the config, there is a `skins` folder with one file per pack, and `skin_packs` in `config.yml` enables them. This makes skin management and custom skins much easier to create and share.
- The skin menu sizes itself dynamically and supports pages, so a pack can hold as many skins as there are blocks.
- Each skin can have its own price: its own block (the default, like before), free, an item, XP, or money with Vault. Skins that cost anything other than their own block can only be applied from the menu.
- A search function in the skin menu.
- The skin menu shows prices, asks you to confirm before paying, and has a right-click preview. Bedrock gets the same menu with paging.
- Changing a skin refunds what you actually paid for the old one.

### Changed
- Shift-right-clicking the slab now returns the old block to your inventory instead of dropping it.
- Proper Java to Bedrock mappings. No more missing textures in menus and custom waystone icons.
- The Bedrock UI is close to its final form.
- Database improvements, including rolling backups, to make the plugin more robust.

### Fixed
- The group icon now shows in the waystone management menu.
- The notifications button shows the right icon when off.
- If an owner is offline when their extra waystone is removed, the refund is saved and paid when they next join.
- If creating a waystone fails after you have paid, everything is rolled back and refunded.

### Upgrading
- Back up your database and config first. This moves the config to version 3 and the database to schema 8.
- If you had edited `waystone_skins`, it is moved to `skins/legacy.yml` and stays enabled. Otherwise the default pack is used.

## [1.5.0] - 2026-12-02 - Full Customization, Folia Support, & Rebalances

### Added
- Custom menu icons for every button, set in the new `icons.yml` file, including all on/off and toggle states.
- Group icons. Admins can set an icon for each group. The Manage Groups setting moved inside Browse by Group to keep the menu cleaner.
- Folia support (beta). Bedrock together with Folia has not been tested.
- Dimension-aware teleport costs (off by default): `teleport_cost_dimension_scaling`, `teleport_cost_nether_multiplier` (8.0) and `teleport_cost_end_multiplier` (16.0). When on, overworld-to-nether trips are worked out from scaled coordinates instead of always costing the maximum.
- Per-world teleport costs. An optional `teleport_cost_worlds.<world>` section overrides `enabled`, `type`, `item`, `item_model`, `amount`, `distance_scaling`, `min`, `max` and `scale_distance`. The destination world decides.
- Warp limit rebalances (off by default). `maximum_warp_limit` is 0 for off (original behaviour), -1 for unlimited, or a number for a cap that includes the free waystones. When on, each extra waystone costs more as the player owns more, set with `extra_warp_cost_start`, `extra_warp_cost_increase`, `extra_warp_cost_scale_every` and `extra_warp_cost_scale_mode`. It can be paid with items, XP, or money through Vault.
- Item payment opens an anvil-style menu. Costs bigger than one stack can be paid with shulker boxes containing them, which are given back. Controlled by `extra_warp_cost_menu`.
- Breaking an extra waystone refunds exactly what was paid, controlled by `extra_warp_cost_refund`.
- Items held in the payment menu are returned if the menu is closed, the player disconnects, or placement fails.
- Config migration and versioning. Waystones from the original fork are imported.
- A default waystone skin setting, used as a fallback when a skin is removed from the config.

### Changed
- Bedrock forms and UI revamped to be more intuitive and less clunky.
- Favourites are sorted to the top of the waystone list, on both Bedrock and Java.
- Language files were reorganised and gained about 50 new entries.
- The project and plugin are now called "Waystones" to tell this fork apart. An existing `WaystoneWarps` folder is migrated to `Waystones`.
- Every `config.yml` key is documented with comments.
- Warp groups and the warp menu via waystone are now enabled by default.
- Teleport costs round to the nearest whole number. Before, they were truncated.
- "Locate" in the waystone options menu is now "Bind Compass".
- Worlds with their own teleport cost settings show their own cost lines in the waystone menu and Bedrock form.

### Fixed
- Broken or invalid waystones are reset properly if the server owner deletes a waystone skin from the config.
- Waystones placed on thin blocks could teleport players to the wrong spot. For example, carpets can now be placed beside waystones without breaking them.
- The repositories and the movement monitor use thread-safe collections, so concurrent access can no longer corrupt them (for Folia).
- Items are no longer lost if waystone placement breaks.
- Delayed teleports are handled safely if the player logs off mid-countdown, which counts as cancelled (for Folia).

### Known issues at release
- Missing Bedrock icons for many items (fixed in 1.6.0).
- The Discovered Players and Co-owners icons in the waystone management menu ignore `icons.yml` on Java.
- Custom group icons did not show in the waystone management menu (fixed in 1.6.0).
- BlueMap markers sometimes overlap the marker info box when clicked.
- An offline owner got no refund when their extra waystone was removed by an admin (fixed in 1.6.0).
- Items held in the payment menu are lost if the server hard-crashes mid-payment.
- There was no rollback if creating a waystone failed after money or XP was charged (fixed in 1.6.0).
- On Folia, InventoryFramework menus and the ACF command library are unverified. If ACF fails, a plain `/waystonewarps reload` is registered instead.
- Bedrock with Floodgate has not been tested live, and Folia has not been tested with hundreds of players.

## [1.2.0-pre1] - 2026-12-01 - Bedrock Integration (pre-release)

### Added
- Bedrock integration. Most functions are in the menu, but it still needs formatting work.
- Co-owners. They can do everything except edit co-owners, or move or remove the waystone.
- `/waystone reload` command to reload the config and language files, using the `waystonewarps.admin.reload` permission.
- Notifications for waystone discovery, with a per-waystone toggle in the waystone management menu and a per-user global toggle in the warp menu. The toggle only shows when you own or co-own a waystone.
- Name colour support. Waystone names allow colour codes and hex.

### Changed
- The BlueMap icon is coloured from the first colour in the waystone name.
- BlueMap marker info is fixed-width and uses scaled fonts, so it looks tidier.

### Known issues at release
- Waystone icons are not synced between the Bedrock and Java menus. An icon set on Java overwrites the Bedrock one once this is fixed.

## [1.1.3] - 2026-11-28 - BlueMap Integration

### Added
- BlueMap integration, configurable and enabled by default.
  - Waystones are shown as markers on the web map.
  - Markers show the waystone's name, owner and coordinates, like the in-game menu.
  - Private waystones are hidden by default.
  - Markers scale with the zoom level.
  - Markers hide automatically when zoomed out past a configurable radius, 16,000 blocks by default. Set it to 0 to disable.

## [1.1.2] - 2026-11-28

### Added
- Support for Minecraft 26.2 and up, working up to 26.3.
- A maximum waystone moving radius, configurable, 500 blocks by default.

### Fixed
- Waystone discovery chaining through the moving radius.
- The broken warp menu offset.

## [1.1.0]

### Added
- Support for Minecraft 26.1.
- New `/warpcreate` command to create a new waystone via command. Build a waystone as usual but type this command while looking at the lodestone block. Permission to use: `waystonewarps.command.warpcreate`
- New "Global" access type for warps. Warps with this access can be used without discovery.
- Boss bar teleport timer. Can be optionally toggled via config.
- Waystones can no longer be moved into areas protected by land protection plugins.
- Teleport cost can be dynamic based on distance, config options provided to tweak.
- Warp groups feature, optionally enabled via config. Allows players to put their warp under a group for easier browsing. Groups are admin-defined.
- Teleporting can now be restricted by a config cooldown or a player override with a metadata value: `waystonewarps.teleport_cooldown`
- Player override values can be set without a metadata provider such as Vault. Permissions are as follows:
  - `waystonewarps.warp_limit.<number>`: Sets a player's waystone creation limit, for example `waystonewarps.warp_limit.4` or `waystonewarps.warp_limit.19`. Highest matching value wins.
  - `waystonewarps.warp_limit.*`: Allows unlimited waystone creation.
  - `waystonewarps.teleport_cost.<number>`: Sets a player's teleport cost multiplier, for example `waystonewarps.teleport_cost.0.5` for half price. Lowest matching value wins.
  - `waystonewarps.teleport_cost.*`: Allows free teleportation (zero cost).
  - `waystonewarps.teleport_timer.<number>`: Sets a player's teleport timer in seconds, for example `waystonewarps.teleport_timer.3` for 3-second timer. Lowest matching value wins.
  - `waystonewarps.teleport_timer.*`: Allows instant teleportation (zero timer).
  - `waystonewarps.teleport_cooldown.<number>`: Sets a player's teleport cooldown in seconds, for example `waystonewarps.teleport_cooldown.20` for 20-second cooldown. Lowest matching value wins.
  - `waystonewarps.teleport_cooldown.*`: Allows instant teleportation (zero timer).
- Towny support, which allows for free travel between two of the same town.
- Simplified Chinese (zh_cn) localization.

### Changed
- Waystone skin menu tooltip now provides clearer information on how to use the blocks to apply the skins.

### Fixed
- Teleport particles and sound not appearing when teleportation is instant.
- Shift clicking items into menus deletes items.
- Check failure error when an item being placed does not have an attached ItemMeta.

### Removed
- `waystonewarps.teleport.cooldown_bypass` permission.

## [1.0.0]

### Added
- Support for Minecraft 1.21.11.
- Waystone creation is covered by protections that protect against block placing.
- Icons for waystones now support metadata including custom model data, armour dyes, trims, firework colours, potion types.
- Automatic database schema migrations on startup, including schema version tracking.
- New permissions to allow administrators to manage other players' waystones:
  - `waystonewarps.bypass.open_menu`: Allows access to open the management menu.
  - `waystonewarps.bypass.access_control`: Allows access to change the access control.
  - `waystonewarps.bypass.manage_players`: Allows access to manage players.
  - `waystonewarps.bypass.rename`: Allows access to rename the waystone.
  - `waystonewarps.bypass.icon`: Allows access to change the waystone icon.
  - `waystonewarps.bypass.relocate`: Allows access to relocate the waystone.
- New command system to remove invalid warp world data:
  - `/waystonewarps invalids list`: Lists missing worlds containing warps.
  - `/waystonewarps invalids remove <id>` Removes warps for a given world.
  - `/waystonewarps invalids removeall`: Removes all warps for missing worlds.
- New permissions to use the invalids command system:
  - `waystonewarps.admin.invalids.list`: Allows usage of the list command.
  - `waystonewarps.admin.invalids.remove`: Allows usage of remove command.
  - `waystonewarps.admin.invalids.removeall`: Allows usage of removeall command.
- New API to get warps and listen to events:
  - `WaystoneWarpsAPI`: Provides getters to get warp data.
  - `WarpCreateEvent`: Called when a warp is created.
  - `WarpDeleteEvent`: Called when a warp is deleted.
  - `WarpUpdateEvent`: Called when a warp is updated.
- New permissions to disallow teleportation:
  - `waystonewarps.teleport`: Disallows teleportation entirely
  - `waystonewarps.teleport.interworld`: Disallows teleportation to undiscovered warps
  - `waystonewarps.teleport.cooldown_bypass`: Bypasses the set cooldown timer
- New permission to disallow the creation of warps `waystonewarps.create`
- New permission to disallow the discovery of warps `waystonewarps.discover`
- New permission to use the /warpmenu command `waystonewarps.command.warpmenu`
- Localisation support, with languages now contained in properties files in the lang folder. Currently only supports English.

### Changed
- Primary menu action buttons are now gold with a grey description for standardisation.
- Menu buttons that denote alternative actions are as described:
  - Info only: BLUE
  - Confirm: GREEN
  - Cancel/Back: RED
  - Unavailable: GREY

### Fixed
- Config not being read on the first launch, required restart before the plugin could actually let you do anything.
- Waystones not being covered by protection plugins even though the block break itself is prevented.
- Whitelists not being removed from the database when the waystone is removed.
- Pagination for warps and player access were not showing correctly.

## [0.3.5]

### Added
- Support for Minecraft 1.21.7, 1.21.8, 1.21.9, and 1.21.10.

### Changed
- Waystones are now reverted back to their original state when the plugin is disabled.

## [0.3.4]

### Added
- Support for Minecraft 1.21.5 and 1.21.6.
- Waystones can now display holographic text information above them containing their name and coordinates.
- New config value to toggle whether waystones will have a hologram.

## [0.3.3]

### Fixed
- Waystone creation not checking if the top block is a Lodestone, resulting in the menu popping up for any block on top of a valid base block.
- Waystone creation with base bypassing removal of config specified base block.

## [0.3.2]

### Added
- Player hand swings when interacting with a waystone or changing the base block.

### Fixed
- Trying to incorrectly find `list_menu_via_compass` and `list_menu_via_waystone` instead of `warps_menu_via_compass` and `warps_menu_via_compass`
- Warp owner unable to teleport to their own warp when locked.
- Incorrect message when teleport is cancelled due to movement.

## [0.3.1]

### Fixed
- Error handling when invalid cost type in the config. Falls back to ITEM if set to an invalid type.
- Error when using invalid materials in the config. Invalid materials are now skipped over or set to default when required.

## [0.3.0]

### Added
- Warp menu contains filters to switch between discovered, favourites, and owned.
- Search can be used to narrow down the list of discovered warps.
- Warp sub-menu can be used to delete, favourite, or point the currently held compass to the direction of the warp.
- Waystones can have their appearance changed by clicking on the base of the block with a valid block.
- Waystones can also have their appearance changed on creation by placing down the lodestone on a valid block type.
- Valid block skins are displayed on the "View Available Skins" submenu of the management menu.
- Waystone skin types can be specified in the config with a required structure.
- Particles are displayed on the waystone depending on personal state. Bright green for owner, dull green for discovered, orange for locked, white for undiscovered.
- Particles are displayed to indicate the player being teleported and arriving at their destination.
- Sounds are played for vault creation and discovery.
- Sounds are played for the player being teleported and arriving at their destination.
- Sounds are played for changing the skin of the waystone.
- Config toggle to enable the functionality of using the compass to open the warp list menu.
- Config toggle to enable the functionality of using the waystone to open the warp list menu, moving the management menu to shift+right click.
- A sample-config.yml file is generated fresh on every launch to ensure that the most update to date base config format is known to administrators.

### Changed
- The base of the waystone is now a slab rather than a barrier, making the space above the slab clickable to set the skin.
- Lists of players and warps are sorted alphabetically.

## [0.2.0]

### Added
- Waystones can now be locked, disallowing discovery and teleportation to the public by toggling the torch icon.
- There's now a paginated menu where you can view players, listed by discovery, whitelisted, or all online players.
- Player search menu can now be used to narrow down the list of players.
- Access to teleport to the warp can be revoked via the new player menu by right-clicking their icon, which opens up a confirmation prompt.
- Whitelist can be toggled by left-clicking the player icon in the same menu.
- Being whitelisted allows players to still discover and teleport to a waystone set to private mode.
- Error message output in text input menus can now be dismissed by clicking on them.
- Teleport area is cleared out on teleport to prevent suffocation.
- Teleport area has a platform built on teleport to replace missing or hollow blocks to prevent falling.
- Fluids are prevented from flowing into the teleport zone, as they can fill in the space after the blocks are cleared out.
- Falling blocks are broken as they fall in to prevent filling the space back in with blocks after the existing blocks are cleared out.
- Players are now given Resistance 5 on teleport for temporary invulnerability.
- Warp menu can now be opened by right-clicking a compass.

### Changes
- Text input in menus now defaults to blank.
- Text input keeps the existing text in the box when the confirmation button is pressed and an error appears.
- Warp list menu makes use of a new pagination system.
- Actions are now cancelled when interacting with a waystone with item in hand.

## [0.1.1]

### Fixed
- Default config value for cost amount should be `teleport_cost_amount` instead of `teleport_cost`.

## [0.1.0]
- Initial Pre-Release for Minecraft 1.21.4. Watch out for bugs!
