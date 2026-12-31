## [1.4.1]

- Added support for Minecraft 26.4.1
- EMI pages are as wide as in JEI and REI
- Rarity filter shows its chance as 1 in N
- Block states and height anchors with a single entry are shown on the same line as their header
- Fixed a failed worldgen scan crashing the server
- Fixed features listing blocks they only test for
- Fixed blocks missing from features that override a method of another feature
- Fixed blocks missing from features that reach them through deeply nested helper methods
- Fixed one broken biome leaving REI without the rest
- Fixed EMI key binds not working on block slots

## [1.4.0]

- Added `disableTooltipScrolling` configuration to turn off tooltip scrolling
- Added a block generation page for every block
- Block count ranges on slots stay sharp at every GUI scale
- Fixed wrong attempts per chunk of features with several count modifiers
- Fixed feature height shown from the first height modifier instead of the last
- Fixed deepslate missing or incomplete in biomes with layered rock
- Fixed the minimum recipe viewer version not being checked
- Updated Traditional Chinese translation (Andy2088-TW)

## [1.3.3]

- Added Minecraft 1.19.2 (Fabric, Forge)
- Recipe viewer stops waiting for data from the server as soon as the connection to it is lost
- Fixed recipe viewer waiting 30 seconds for data when the game reloads while it is loading
- Fixed recipe viewer waiting a minute and a half and logging an error on servers without AWI
- Unsupported values show a short class name, the full class name shows with advanced tooltips
- Server log warns only about what cannot be shown in full, things shown completely auto-detected are logged with `logMoreStatistics`
- Added Traditional Chinese translation (Andy2088-TW)

## [1.3.2]

- Added REI support
- Tooltips wider than the window wrap their lines
- Fixed widget textures being sampled one pixel off
- Fixed blocks of a placed feature changing their order after every server restart

## [1.3.1]

- Fixed crash on game start

## [1.3.0]

- Added `spawnInfo` configuration to hide biome mob spawns
- Invalid configuration values are skipped with a warning instead of silently resetting the whole option to defaults
- Height converters and placement contributions carry the condition tooltips of their conditional numbers
- Tooltips taller than the screen can be scrolled with the mouse wheel
- Values show most likely value, charts (`showCharts`) and formulas (F3+H)
- Randomly selected placement shows the weighted choice of its counts, chances and heights
- Fixed running out of memory during the worldgen scan with mods that cache compiled surface rules
- With `showInGameNames`, IDs (biomes, dimensions, structures, …) and tags are shown translated when a translation exists, in spawn info too
- Spawn category is shown translated (`Monster` instead of `monster`)

## [1.2.0]

- Added `dimensions` configuration to hide dimensions
- Added `dimensionIcons` configuration to set recipe viewer icon of each dimension
- Biome shows spawn eggs of mobs that spawn in it
- Fixed missing biomes with more feature steps than vanilla defines
- Faster worldgen scan of modded features
- Lower client memory use with JEI and EMI
- Updated Chinese translation (ZetaY)

## [1.1.1]

- Fixed Plugins discovered multiple times on Fabric
- `/reload` no longer rebuilds worldgen data

## [1.1.0]

- Added `tooltipColors` configuration to change the tooltip text, value, error and branch colors
- Added a published JSON schema for the configuration file (`awi_config.schema.json`)
- Enum values shown in tooltips are translatable
- Heightmap types describe what they mean instead of showing the vanilla constant name (`Solid Ground, Ignores Water` instead of `OCEAN_FLOOR`)

## [1.0.0]

- First release