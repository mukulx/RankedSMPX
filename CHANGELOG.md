# Changelog

## 3.1.0

- Added optional [shared Hierarchy Hammers](docs/hierarchy-hammer.md). Ranked players can pass
  hammers to one another without losing them to timed despawn or a denied pickup.
- Added `%rank%` and PlaceholderAPI support in rank prefixes and suffixes. Async chat uses
  values rendered on the player?s thread. The original Java formatting methods remain available.
- Protected existing inventory slots when granting a hammer to a player with a full inventory.
- Refresh the tab list when LuckPerms recalculates user data.
- Read distant locator positions on the owning Folia region and keep offhand hammers during duplicate checks.
- Fixed missing rank transfer messages and offline player lookups in admin rank notifications.
- Fixed update alerts that recommended an older release.
- Added automated builds for Paper 1.21.11, 26.3 and 26.4.1. The release jar targets Java 21.

See the [upgrade instructions](docs/installation.md#upgrade-from-301) before replacing the jar.
