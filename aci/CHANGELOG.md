## [1.8.0]

- Added support for Minecraft 26.4.1
- Mouse wheel over a recipe that has nothing to scroll turns the page of the recipe viewer
- Advanced tooltips show the value of a number before its formula
- The formula of a number that depends on one enchantment shows its level instead of a separate row
- Added `mergeable` to tooltip builders, showing a header and its only child on one line
- Added `TooltipBuilder.rolls` and `TooltipBuilder.average` to number tooltips
- Added `NumberOptions.showMostLikely` to hide the most likely value of a number
- Fixed a config file that cannot be read being replaced with the defaults
- Fixed a slow server sending its data to a joining player up to three times
- Fixed the range of a uniform number whose minimum is above its maximum
- Fixed the average of a uniform number whose minimum and maximum are the same random number
- Fixed spawn groups of a mob changing places between server starts

## [1.7.0]

- Fixed long tooltips not scrolling with mods that restyle tooltips
- Numbers below 1 show two significant digits instead of rounding to 0
- Added `mean` and `probability` to number distributions
- Added `ratio` number function
- Added `tabulated` to number tooltips
- Updated Traditional Chinese translation (Andy2088-TW)

## [1.6.0]

- Added Minecraft 1.19.2 (Fabric, Forge)
- Added `registerData` to the shared client registry
- Removed `getCurrentDataFuture`, replaced by `registerData`
- Added `find`, `reportMissing`, `reportAutoDetected` and `shortClassName` to the managed registry
- Added `getClassTooltip` to the shared tooltip utils
- `printRuntimeInfo` and `logMissing` take whether to log the types shown auto-detected
- Added Traditional Chinese translation (Andy2088-TW)

## [1.5.0]

- Added `registerEnumTranslation` and `getEnumTranslation` to the shared server registry and utils
- Options missing from an existing config file are added to it with their default values
- Every config reset keeps its own timestamped backup instead of overwriting the previous one
- Scrollable tooltip wraps lines wider than the window
- Fixed widget textures being sampled one pixel off
- Fixed a stray space after the name of a number whose value depends on conditions
- Fixed missing loot and worldgen information and a crash on Forge when the game starts straight into a world

## [1.4.1]

- Fixed scrollable tooltip sometimes showing one line less than fits on screen

## [1.4.0]

- Added `SpawnInfoFilter` configuration block
- Invalid configuration values fall back to defaults with a warning, invalid list entries are skipped one by one
- Variables with a finite domain containing 0 (luck) get a row per value, like enchantment levels
- Number converters receive the list of condition tooltips of their conditional values
- Grouping structure spawn info
- Scrollable tooltip by mouse wheel when taller than screen
- Number model `NumberExpr` replaces `RangeValue`, showing most likely value, level rows and charts
- Added `trapezoid_int` number function for `TrapezoidInt`
- Added `very_biased_to_bottom` number function for `VeryBiasedToBottomInt`
- Added `TooltipBuilder.intervals`, a list of ranges formatted in the client's locale
- Structure spawn overrides without mob category no longer break the entity's spawn tooltip
- Spawn biomes are listed as exclusions (`-`) only when more than 10 biomes would be listed otherwise
- IDs of any registry and tags are shown translated under `showInGameNames`, using the key forms of vanilla, Fabric API, NeoForge and EMI

## [1.3.0]

- Unbound Holder is rendered as its registry key instead of throwing
- Added collecting natural mob spawns per dimension, biome and structure
- Faster building of tooltip trees
- Updated Chinese translation (ZetaY)

## [1.2.0]

- Added `ManagedRegistry.entries`, so a registry's whole content can be read back
- Added `ManagedRegistry.classKeyName`, reporting a lambda class under its host class instead of its runtime address
- Missing class-keyed entries are reported once per class name, so lambda implementations no longer produce one line each
- Reporting mergeable tooltip key once per scan instead of once per occurrence

## [1.1.0]

- Added `TooltipStyle` and `TooltipColors`, so tooltip text, value, error and branch colors can be supplied by the calling mod
- Enum values are no longer rendered by `CommonValueTooltip` - a mod has to register its own handler for `Enum.class`, otherwise an enum falls through to the JSON dump fallback

## [1.0.0]

- First release
