# Rank settings (`ranks.yml`)

Edit `plugins/RankedSMPX/ranks.yml` to configure the rank pool and each rank's perks. The shipped file contains rows `-1`, `0`, and `1` through `20`.

```yaml
ranks:
  -1:
    prefix: "&0[&8BLACKLISTED&0] &r"
    suffix: ""
  0:
    hearts: 10.0
    xp: 1.0
    potion: 1.0
    slots: 0
    prefix: "&e[&7UNRANKED&e] &r"
    suffix: ""
  1:
    hearts: 20.0
    xp: 3.0
    potion: 2.0
    slots: 54
    prefix: "&e[#1] &r"
    suffix: ""
  2:
    hearts: 19.5
    xp: 2.9
    potion: 1.96
    slots: 54
    prefix: "&e[#2] &r"
    suffix: ""
```

| Row | Meaning |
|---|---|
| `-1` | Blacklisted label; only `prefix` and `suffix` are used |
| `0` | Unranked players |
| `1` and above | Ranked players |

| Field | Meaning |
|---|---|
| `hearts` | Maximum health in hearts (1 heart = 2 health points) |
| `xp` | XP gain multiplier |
| `potion` | Potion duration multiplier |
| `slots` | Extra `/inv` slots; `0` disables it, maximum `54` |
| `prefix`, `suffix` | Tab list labels; use legacy `&` colors or MiniMessage where supported |

### Placeholders in `prefix` and `suffix`

- `%rank%` is replaced with the rank number (`Unranked` on row `0`, `Blacklisted` on row `-1`).
- Any [PlaceholderAPI](https://github.com/PlaceholderAPI/PlaceholderAPI) placeholder works when PlaceholderAPI and that placeholder's expansion are installed. For LuckPerms prefixes run `/papi ecloud download LuckPerms` and `/papi reload`.

```yaml
ranks:
  1: { hearts: 20.0, prefix: "%luckperms_prefix% &e[#%rank%] &r" }
```

Placeholders are filled in per player wherever the prefix is shown: tab list, name tags, chat, join/leave and death messages, and `%rankedsmp_prefix%`. Async chat and off-region requests use the last value rendered on the player?s thread. Rank items and messages without a player omit external placeholders. The tab list refreshes when a player joins, changes rank, or on `/rsmp reload`. With the LuckPerms hook enabled, user data recalculations also refresh the prefix and suffix.

## Add a rank

Add a numbered row above the current highest rank, then run `/rsmp reload`. The highest positive row becomes the rank count. For example, adding row `21` creates rank 21.

Rows can omit values; missing fields inherit the prior row. Invalid rows or values are reported in the console and fall back to usable defaults.

## Upgrade behavior

If `ranks.yml` does not exist, older config versions that stored rank values in `config.yml` are imported automatically. Existing `ranks.yml` files are kept. Before a config layout migration, the old config is backed up in `plugins/RankedSMPX/backups/`.

`/rsmp modern` and `/rsmp original` update the rank prefix values. Back up custom comments in `ranks.yml` before using those presets because the file is rewritten.
