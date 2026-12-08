# Waystones

Changes added by this fork:
- **Version Updates** - Updated for 26.2 - 26.3.
- **Bedrock Support** - GeyserMC & Floodgate players can interact with waystones using built-in Bedrock menus.
- **Web Map Support** - Waystones show up live on BlueMap, Dynmap, squaremap and Pl3xMap, letting players find them organically.
- **Extensive Integration** - Has PlaceholderAPI, Plan and WorldGuard integration, alongside supporting the maps above.
- **Admin Tools** - Admin menu and commands, audit log, a trash with restore, inactive owner cleanup and usage statistics.
- **Update Checker** - Checks GitHub for new releases, downloads them and installs on the next restart. Set `update.download: false` to only notify admins.
- **Co-owners** - Let trusted friends manage your waystones with a built-in permissions system, or hand a waystone over to them.
- **External Database Support** - Optional MySQL / MariaDB storage next to SQLite.
- **Skin Packs** - Many more waystone customizations by default, and a new system to make creating & sharing new skins easier.
- **Balancing Options** - Optional teleport costs, waystone limits and other ways to shape the experience.
- **Menu Customization** - Customize every menu icon via the icons.yml file.
- **Folia Support** - Currently in beta support, not extensively tested.
- **Bug Fixes & Stability** - Bug and exploit fixes from the original, and performance optimizations, even at scale.

Many thanks to the original plugin creator, Mizarc.

Transform your travels with the Waystones plugin! Craft and place waystones to set up teleportation points throughout your world. Discover new waystones placed by others as you explore and easily teleport between them. Streamline your journey across the world knowing you can always teleport back home in a snap, or simply visit your friends in an instant.

Here are some of the cool features you can expect from the original plugin:
- **Physically Grounded** - Warps are bound via a physical waystone structure in the world, making the experience much more immersive.
- **Intuitive GUI Menus** - Your entire waystone can be managed using click menus. Never need to type a command ever again.
- **Manage Access Easily** - Limit your waystones to only you, open it up to your friends, or leave it out there for the public to find.
- **Teleportation Fees** - Let your players work for it! Change teleportation costs between xp, items, or even a provided economy plugin.

## Installation

Download the latest release (.jar file) from the releases tab and place it in your server's plugins folder. 

These plugins are optional. Each one switches on by itself when it's installed:
- [Vault](https://www.spigotmc.org/resources/vault.34315/) with a permissions plugin such as LuckPerms: per-player and per-rank limits, timers and costs, plus money costs.
- [GeyserMC](https://geysermc.org/): menus for Bedrock players.
- [Multiverse-Inventories](https://mvplugins.org/inventories/): limits cross-world teleports to world groups.
- [BlueMap](https://bluemap.bluecolored.de/), [Dynmap](https://www.spigotmc.org/resources/dynmap%C2%AE.274/), [squaremap](https://github.com/jpenilla/squaremap), [Pl3xMap](https://github.com/granny/Pl3xMap), [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/), [Plan](https://www.playeranalytics.net/), [WorldGuard](https://enginehub.org/worldguard) and [Towny](https://github.com/TownyAdvanced/Towny): see Integrations.

**Upgrading:** SQLite databases are backed up automatically if the plugin is upgraded. MySQL users are recommended to back up their databases before upgrade, just to be safe. This plugin tends to update database schemas whenever a new feature is added.

## Getting Started

To establish a waystone, place down a lodestone on top of a smooth stone block, then right click the lodestone. This opens up a creation menu where you are able to 
name your warp. Once the waystone is established, you will be presented with various options to do with warp management.

To discover waystones made by other players, right click a waystone and watch the particles change colours.

To teleport to waystones, right click with a compass in hand. This will bring up a menu listing all your discovered waystons. Click on the waystone of choice to teleport to it.

## Integrations

Every plugin below is optional. A link is used when its plugin is installed and does nothing when it isn't. Each can be switched off in `config.yml` even when the plugin is there. Switches are read at startup, so restart to apply them (the `maps.*` options and `parse_messages` also apply on `/ww reload`).

| Plugin | What it does | Config switch | Notes |
|--------|--------------|---------------|-------|
| [BlueMap](https://bluemap.bluecolored.de/), [Dynmap](https://www.spigotmc.org/resources/dynmap%C2%AE.274/), [squaremap](https://github.com/jpenilla/squaremap), [Pl3xMap](https://github.com/granny/Pl3xMap) | Shows waystones as markers in a "Waystones" layer on the web map. | `integrations.maps.bluemap`, `.dynmap`, `.squaremap`, `.pl3xmap` (each has `enabled`) | Private waystones stay hidden by default. Layer name, icon and which access levels show are set per map. |
| [WorldGuard](https://enginehub.org/worldguard) | Region flags `waystone-use`, `waystone-create` and `waystone-discover`. | `integrations.worldguard.enabled` | All allowed unless a region sets a flag to deny, for example `/rg flag <region> waystone-use deny`. Players with `waystonewarps.bypass.region` ignore the flags. The flags are registered at startup. |
| [Vault](https://www.spigotmc.org/resources/vault.34315/) | Money costs and chat metadata. | `integrations.vault.enabled` | |
| [Towny](https://github.com/TownyAdvanced/Towny) | Travel between waystones in the same town is free. | `integrations.towny.enabled` | |
| [Multiverse-Inventories](https://mvplugins.org/inventories/) | Limits cross-world waystones to world groups. | `integrations.multiverse_inventories.enabled` | |
| [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/) | Adds `%waystones_owned%`, `%waystones_limit%`, `%waystones_owned_remaining%`, `%waystones_discovered%`, `%waystones_teleports%`, `%waystones_total%`, `%waystones_total_teleports%` and `%waystones_most_used%` for other plugins. | `integrations.placeholderapi.enabled` and `integrations.placeholderapi.parse_messages` | With `parse_messages` on, the same `%waystones_*%` placeholders also work in this plugin's own messages (language files, skin text), even without PlaceholderAPI installed. Holograms and console messages get none. Text typed by players is never parsed. |
| [Plan](https://www.playeranalytics.net/) | Adds a "Waystones" tab with per-player and server data. | `integrations.plan.enabled` | The top lists show PUBLIC and GLOBAL waystones only. |
| [GeyserMC](https://geysermc.org/) / Floodgate | Bedrock players get touch-friendly forms instead of chest menus. | `integrations.bedrock.forms_enabled` | Floodgate is optional. |

## Permissions

| Permission Node                          | Description |
|------------------------------------------|-------------|
| `waystonewarps.command.warpmenu`         | Allows the use of the warpmenu command to open up the menu that allows players to teleport to warps. |
| `waystonewarps.bypass.open_menu`         | Allows access to open the management menu. |
| `waystonewarps.bypass.access_control`    | Allows access to change the access control. |
| `waystonewarps.bypass.manage_players`    | Allows access to manage players. |
| `waystonewarps.bypass.rename`            | Allows access to rename the waystone. |
| `waystonewarps.bypass.icon`              | Allows access to change the waystone icon. |
| `waystonewarps.bypass.relocate`          | Allows access to relocate the waystone. |
| `waystonewarps.bypass.break`             | Allows breaking any waystone regardless of ownership. |
| `waystonewarps.bypass.private_access`    | Allows access to private waystones without being whitelisted. |
| `waystonewarps.bypass.cost`              | Allows teleporting without paying waystone costs. |
| `waystonewarps.bypass.region`            | Allows ignoring the WorldGuard waystone flags. |
| `waystonewarps.admin.invalids.list`      | Allows usage of the list command. |
| `waystonewarps.admin.invalids.remove`    | Allows usage of remove command. |
| `waystonewarps.admin.invalids.removeall` | Allows usage of removeall command. |
| `waystonewarps.admin.global_warp`        | Allows setting a waystone to global access level. |
| `waystonewarps.admin.manage_groups`      | Allows managing global warp groups. |
| `waystonewarps.admin.reload`             | Allows usage of reload command. |
| `waystonewarps.admin.update`             | Allows `/ww update` and tells the player about new releases when they join. |
| `waystonewarps.admin.waystones.list`     | Allows `/ww waystones list`, `near`, `inactive`, `status` and `menu` (the admin waystone menu, which also needs the nodes below for its buttons). |
| `waystonewarps.admin.waystones.teleport` | Allows `/ww waystones tp` and the Teleport button of the admin menu. |
| `waystonewarps.admin.waystones.transfer` | Allows `/ww waystones transfer` and the Transfer button of the admin menu. |
| `waystonewarps.admin.waystones.log` | Allows `/ww waystones log [player\|id] [count]`, the audit log of waystone changes. |
| `waystonewarps.admin.waystones.restore` | Allows `/ww waystones trash [player]` and `/ww waystones restore <id> [force]` (`force` restores even over a build), the "Deleted waystones" view of the admin menu, listing and restoring deleted waystones (see `soft_delete_days`), and `/ww waystones trash ignore`, which hides the trash from the console reminder printed after startup (see `trash_startup_notice`). |
| `waystonewarps.admin.waystones.delete`   | Allows `/ww waystones delete` and the Delete button of the admin menu. |
| `waystonewarps.teleport`                 | Allows teleportation |
| `waystonewarps.teleport.interworld`      | Allows teleportation between different worlds (given to everyone by default; deny it to keep players in their own world) |
| `waystonewarps.teleport.interworldgroup` | Allows teleportation between different worlds of same world group (requires [Multiverse-Inventories](https://mvplugins.org/inventories/); given to everyone by default) |
| `waystonewarps.teleport.pets`            | Allows tame pets, leashed mobs and the mount being ridden to follow a teleport (when `teleport_pets` is on; given to everyone by default) |
| `waystonewarps.create`                   | Allow the creation of warps |
| `waystonewarps.discover`                 | Allow the discovery of warps |

## Player Specific Value Overrides
If you require a more dynamic way of setting warp limits/timers/cost values for a player to override the configuration
based values, you can use the these following methods to do so.

There's two ways to set values for a player depending on what permission plugin you have installed. Modern permission
plugins such as LuckPerms allow for metadata based value setting, which allows for a greater set of flexibility for
numerical values. For legacy systems, you can set values via permission nodes instead:

### Metadata-based
Ensure that you have a Vault provider installed to set limits as described out in the installation section. Each Vault 
provider plugin has its own way of implementing this feature. As LuckPerms is the recommended provider, instructions 
will make use of it as such.

To set a metadata for a player, use command:

`/lp group <group_name> meta set <limit_name> <desired_number>`

For groups:

`/lp user <user_name> meta set <limit_name> <desired_number>`

Here are the different limits you can set:

| Permission Node                   | Description |
|-----------------------------------|-------------|
| `waystonewarps.warp_limit`        | Defines how many waystones a player can create. |
| `waystonewarps.teleport_cost`     | Defines how much it costs to teleport. |
| `waystonewarps.teleport_timer`    | Defines how long it takes to teleport. |
| `waystonewarps.teleport_cooldown` | Defines how long it takes to teleport. |

### Permission-based
Permission based limits work as a fallback for when no metadata provider is available. If a value is set here but a
metadata provider is available, these values will be ignored.

Here are the different permissions you can set:

| Permission Node                            | Description                                                                                                                                      |
|--------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| `waystonewarps.warp_limit.<number>`        | Sets a player's waystone creation limit, for example `waystonewarps.warp_limit.4` or `waystonewarps.warp_limit.19`. Highest matching value wins. |
| `waystonewarps.warp_limit.*`               | Allows unlimited waystone creation.                                                                                                              |
| `waystonewarps.teleport_cost.<number>`     | Sets a player's teleport cost multiplier, for example `waystonewarps.teleport_cost.0.5` for half price. Lowest matching value wins.              |
| `waystonewarps.teleport_cost.*`            | Allows free teleportation (zero cost).                                                                                                           |
| `waystonewarps.teleport_timer.<number>`    | Sets a player's teleport timer in seconds, for example `waystonewarps.teleport_timer.3` for 3-second timer. Lowest matching value wins.          |
| `waystonewarps.teleport_timer.*`           | Allows instant teleportation (zero timer).                                                                                                       |
| `waystonewarps.teleport_cooldown.<number>` | Sets a player's teleport timer in seconds, for example `waystonewarps.teleport_timer.20` for 20-second cooldown. Lowest matching value wins.     |
| `waystonewarps.teleport_cooldown.*`        | Allows instant teleportation (zero timer).                                                                                                       |

## Building from Source

### Requirements

- Java JDK 25 or newer
- Git

### Compiling

```
git clone https://github.com/mizarc/waystone-warps.git
cd waystone-warps/
./gradlew build
```

The compiled .jar binary can be found in the `build/libs` folder.

## Disclosures

This fork is AI assisted, but comes with extensive cross-checking and **over 1,000 unit tests** to help prevent even minor bugs in production.

This plugin sends anonymous usage numbers to [bStats](https://bstats.org/plugin/bukkit/Waystones/35925) (plugin id 35925): database type, language, which integrations are active, whether Bedrock forms are active and how many waystones exist. No player data is sent. Switch it off with `metrics.enabled: false` in `config.yml`, or for every plugin at once in `plugins/bStats/config.yml`. A restart is needed to apply the change.

## Support

If you encounter any bugs, crashes, or unexpected behaviour, please [open an issue](https://github.com/storgephobia/waystones/issues) in this repository.

## License

Waystones is licensed under the permissive MIT license. Please view [LICENSE](LICENSE) for more info.
