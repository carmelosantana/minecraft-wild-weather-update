# Changelog

All notable changes to Wild Weather Update are documented here.

## [1.1.0] - 2026-12-13

- Requires a Paper 26.3 server: built against paper-api 26.3, api-version '26.3'.

### Fixed

- Obsidian Storm craters and lining no longer replace bedrock, barriers, portal frames, command
  blocks or other unbreakable blocks, nor tile entities (chests, furnaces, hoppers, signs, spawners)
  unless `protection.protect_tile_entities` is turned off. Each crater slice is announced as a
  cancellable `BlockExplodeEvent`, so region/claim plugins can veto or trim it.
- Monsoon flooding and Obsidian Storm leave worlds listed in `protection.protected_worlds` untouched.
- Triggering the same event type again no longer reuses (and corrupts) the running instance's task
  handles: events are registered as factories and every trigger builds a fresh instance.
- Obsidian Storm can now trigger naturally (the trigger loop no longer demands an existing storm
  that the event itself forbids), and a running storm actually spawns impacts (impact sites no
  longer require a clear sky that the storm had just replaced).
- `/weather debug monsoon` reports flooded blocks from the running monsoon.

### Changed

- Monsoon flooding examines at most `performance.flood_candidates_per_run` (default 64) columns per
  run, in a shuffled order that resumes where the previous run stopped, instead of scanning up to
  all 16,641 columns from the same corner. Columns, drainage and impact sites in unloaded chunks
  are skipped rather than loaded.
- Explosion power is clamped to a hard maximum of 16. Custom craters iterate only the sphere and are
  carved over several ticks (`obsidian_storm.explosion.blocks_per_tick`, default 1024).
- The once-per-second event ticker does nothing while no weather event is active.

## 1.0.2 - 2026-07-20

### Fixed

- `/weather trigger` and `/weather force` now resolve Bedrock players who joined
  through Floodgate. Floodgate prefixes a Bedrock account's Java-side username with
  `.`, and `Bukkit.getPlayer` matches the start of the name, so typing the bare name
  never found the prefixed account. Both sites now try the prefixed form as well.
- The "player not found" message now lists who is currently online, which is the only
  way a Bedrock player can discover the prefixed username -- Geyser sends no
  command-suggestion packets, so Bedrock clients get no tab completion at all.

### Changed

- Test dependency migrated from JUnit 4 to JUnit 5 (`junit-jupiter` 5.10.0) and
  `maven-surefire-plugin` 3.5.2 declared, so tests actually run during `verify`.

## 1.0.1 - 2026-07-19

### Fixed

- SHA256SUMS.txt now records bare JAR filenames instead of the build-time
  `target/` path, so `sha256sum --check` works against downloaded release assets.

## 1.0.0 - 2026-07-13

### Changed

- Updated the build baseline to Paper 26.1.2 and Java 25.
- Updated Maven compiler and shading plugins for Java 25 bytecode.
- Added GitHub Actions for tests, release JARs, SHA-256 checksums, and tagged releases.
- Verified plugin startup and command registration on the current server stack.

### Tested

- Paper 26.1.2 build 74
- Geyser 2.11.0
- Floodgate 2.2.5 build 138
- ViaVersion 5.11.0
