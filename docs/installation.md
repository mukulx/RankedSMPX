# Installation

## Requirements

| Requirement | Supported |
|---|---|
| Minecraft server | Paper 1.21.11 or a compatible Paper fork; Folia is supported |
| Java | 21 for 1.21.11, 25 for 26.x |

RankedSMPX uses Paper's plugin loader and downloads its runtime libraries from Maven Central when the server starts. Allow the server to reach Maven Central on first startup.

## Version 3.1.0 compatibility

Use the same jar on Paper 1.21.11, 26.3 and 26.4.1. Paper 26.4.1 is an alpha target.
Folia builds are available for 1.21.11 and 26.3. Check the Folia support of each optional plugin.

## Upgrade from 3.0.1

Stop the server and back up the plugin directory and database together. Replace the old jar
with `RankedSMPX-3.1.0.jar`, keeping the configuration files. Start the server and check the log
for version 3.1.0 and any configuration errors. Confirm your rank values and permissions.
The updater adds missing item settings and messages. Shared hammers stay off until enabled.
For rollback, stop the server and restore the previous jar, directory and database together.

## Install

1. Stop the server.
2. Download the latest jar from [Modrinth](https://modrinth.com/plugin/rankedsmpx).
3. Put it in the server's `plugins/` folder.
4. Start the server and check the console for `RankedSMPX` startup errors.
5. Run `/rsmp start` when players are ready to begin a season.

## Files created

The plugin stores its settings in `plugins/RankedSMPX/`:

| File | Purpose |
|---|---|
| `config.yml` | Season behavior, rank display, health, inventory, database, integrations, and technical settings |
| `ranks.yml` | One row per rank: perks, slots, prefixes, suffixes |
| `items.yml` | Hierarchy Hammer, spear, and Dragon Egg Locator |
| `messages.yml` | In-game message text |
| `discord.yml` | Optional Discord bot and server integration |
| `custom.yml` | Experimental rank-drop item feature |

Back up the plugin folder before upgrading. The plugin backs up and migrates older configuration layouts automatically; keep `ranks.yml` if it already contains your custom rank values.

## Optional integrations

| Plugin | What it adds |
|---|---|
| [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.9089/) | RankedSMPX placeholders in supported plugins |
| [TAB](https://www.spigotmc.org/resources/tab.57806/) | RGB and MiniMessage tab prefixes; vanilla tab formatting works without TAB |
| [LuckPerms](https://luckperms.net/) | Optional live rank contexts |

The Discord bot is built in and does not require a separate Discord plugin.

## Moving from Lusik's RankedSMP

For a RankedSMPX 3.0.1 upgrade, replace the jar and keep `plugins/RankedSMPX/`. The migration command is only for switching from Lusik's plugin.

1. Back up the server and stop it.
2. Remove the RankedSMP jar. Keep `plugins/RankedSMP/` intact and use the same player UUIDs.
3. Install RankedSMPX. Start in maintenance mode with no other writers to the database. Keep players disconnected.
4. Before anyone joins, run `rsmp migrate` in the server console. Check the counts and repeat within 60 seconds to confirm.
5. Check `/ranks` and `/extrainv` after joining. Keep the server backup until verification is complete.

The importer reads 2.5's `data/ranks.yml` and `data/inventories/<uuid>.yml`. Legacy `config.yml` player ranks and `data.db` inventories are used when the corresponding newer source is absent. Empty inventory files count as inventories.

Duplicate or out-of-range ranks, conflicting destination rows, blacklisted rank holders and invalid items block the import. Resolve conflicts from backups before retrying. The importer never clears the season or replaces existing inventories. It saves the destination ranks, history and extra inventories as JSON under `plugins/RankedSMPX/backups/`. All inserts and a one-time completion marker commit together. After an interruption, restart in maintenance mode and retry; a completed import cannot run twice.
