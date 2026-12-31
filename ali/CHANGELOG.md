## [3.1.0]

- Mobs sharing a loot table each get their own page
- Count shows the number of rolls and the average instead of a separate Average row
- Faster loot scan with many randomly enchanted items
- Faster loot scan with large and nested loot tables
- Faster loot scan with many similar loot tables
- Faster loot scan with loot tables shared by many others

### Drop chances and counts

- Numbers no longer show their most likely value
- Looting bonus shown only in advanced tooltips
- Fixed drop chances of loot that a random global loot modifier or LootJS script changes in tables with several rolls
- Fixed loot that drops only when an unknown chance fails showing 0%

### Loot tables and global loot modifiers

- Block state conditions on a block's own loot table no longer repeat the block
- Fixed global loot modifiers of some mods shown on no page or on every page
- Fixed missing and recursive loot table references showing as an empty group
- Fixed disabled entities shown on loot tables they share with other entities
- Fixed loot enchanted with one specific enchantment shown unenchanted when the item cannot be enchanted in an enchanting table
- Fixed randomly enchanted loot shown with enchantments the game would not pick

### LootJS

- Fixed a LootJS version ALI cannot read crashing the game
- Fixed LootJS modifications by loot type missing on tables outside the vanilla folders

### Interface and other

- EMI pages are as wide as in JEI and REI
- Block state properties and predicates with a single entry are shown on the same line as their header
- Fixed a failed loot scan crashing the server or leaving recipe viewers empty
- Fixed one broken loot table leaving EMI and REI without the rest
- Fixed EMI key binds not working on loot and trade slots
- Fixed auto-detected tooltips missing when one of their fields cannot be read
- Fixed advanced tooltips of unsupported loot and trades not showing the class
- Added a plugin API call for reading a loot table the plugin rolls itself
- Added a plugin API call telling whether a block owns the loot table being read
- Reading a loot table through the plugin API no longer hides its page

## [3.0.0]

- Added the average number of items dropped
- Drop chances include every roll of the loot pool and of referenced loot tables
- Drop chances that depend on random chances of many entries show an exact value instead of a range
- Added the chance per roll to advanced tooltips
- Added `disableTooltipScrolling` configuration to turn off tooltip scrolling

### Drop chances and counts

- Loot table references show their drop chance
- Tags that drop one of their items show the chance of each item
- Fixed conditions that check a random number missing from the drop chance
- Fixed drop chances in loot pools where some entries have conditions of their own
- Fixed drop chances of entries whose conditions mix a random chance with other conditions
- Fixed drop chances of entries behind an inverted or any-of random chance
- Fixed drop chances of entries in groups next to entries with a random chance
- Fixed drop chances of items that drop only when an earlier item misses its random chance
- Fixed drop chances of sequence entries ignoring that an earlier entry can fail
- Fixed drop chances in pools with a tag that drops one of its items
- Fixed the looting limit capping drops of mobs killed without looting
- Fixed counts larger than a stack cut off at the stack size

### Loot tables and global loot modifiers

- Fixed loot functions applied in reverse order
- Fixed loot of a referenced loot table shown under conditions that contradict the reference
- Fixed global loot modifiers with an inverted condition appearing on every loot table
- Fixed auto-detected global loot modifiers listing conditions the page already fulfils
- Fixed witch potion drops not naming the potion the witch holds

### Trades

- Fixed the fisherman's boat trade shown as selling boats instead of buying them
- Fixed the librarian's enchanted book trade missing the book it costs
- Fletcher's tipped arrow trade says its potion is random

### LootJS

- Fixed LootJS loot functions missing from counts and from loot the modifier leaves unchanged
- Fixed LootJS replaced loot taking over the loot functions of the item it replaces
- Fixed LootJS replaced loot always shown with a 100% drop chance
- Fixed LootJS `addLoot` entries with a weight shown with a drop chance above 100%
- Fixed LootJS `addSequenceLoot`, `addAlternativesLoot` and added tags splitting the drop chance between their items
- Fixed LootJS loot replaced or modified behind a random chance keeping its full drop chance

### Categories and configuration

- Fixed a loot category listing only unknown blocks or entities taking in every block or entity
- Fixed category icons and catalysts from other mods missing on Fabric

### Interface and other

- Item count ranges on slots stay sharp at every GUI scale
- Fixed too wide page titles not cut to fit the page
- Fixed auto-detected tooltips losing the names of nested values
- Fixed mobs on loot pages keeping the previous world in memory on Fabric
- Fixed the minimum recipe viewer version not being checked
- Plugin API describes loot entries, conditions and loot modifiers as a drop chance model instead of building their nodes
- Updated Traditional Chinese translation (Andy2088-TW)

## [2.6.0]

- Added Minecraft 1.19.2 (Fabric, Forge)
- Server log names trading mobs whose trades ALI cannot show
- Fixed tooltips of unsupported trades showing a name that changes on every server start
- Fixed an error in another mod's trader, ingredient or loot modifier support taking down more than that one part, or the whole server start
- Fixed missing trades and loot that other mods prepare only once the server has started
- Fixed trade slots of a block tag showing nothing, like Charm's trades with ALI Compat
- Trade added several times to the same trader level shows once
- Recipe viewer stops waiting for data from the server as soon as the connection to it is lost
- Fixed recipe viewer waiting 30 seconds for data when the game reloads while it is loading
- Auto-detected tooltips name the thing by its ID or short class name, the full class name shows with advanced tooltips
- Server log warns only about what cannot be shown in full, things shown completely auto-detected are logged with `logMoreStatistics`
- Fixed recipe viewer waiting a minute and a half and logging an error on servers without ALI
- Added plugin API to assign loot tables to entities whose table ID names no entity
- Added plugin API to mark loot tables rolled by global loot modifiers or mod code, so they cost no entity lookup
- Info icon of a mob's extra loot pages says why the loot table belongs to the mob and names the table
- Hovering a mob's name on its loot page shows the mod it comes from and, with advanced tooltips, its ID
- Faster server start in modpacks with many global loot modifiers
- Fixed loot tables with the same path in different mods sharing one translated name
- Added Traditional Chinese translation (Andy2088-TW)

## [2.5.0]

- Fixed mixins failing when ALI is used as a dependency in a Forge mod development environment
- Tooltips wider than the window wrap their lines
- Air in loot tables shows as an empty entry
- References to the empty loot table show as an empty entry
- Fixed trades that other mods add when the world loads missing on Fabric
- Fixed empty, dynamic and unsupported entries and global loot modifiers disappearing when a loot modifier removes an item from the same loot table
- Plugins can replace a trader's trades, split a trade level into separately picked groups and use loot entries as trade items
- Fixed loot tables referencing each other in a loop being nested hundreds of levels deep, the loop ends at a recursive reference
- Fixed predicate references labelled as loot tables
- LootJS experience drops, explosions and lightning strikes show on the loot they come with
- Fixed conditions inside LootJS pools being ignored
- Fixed loot replaced by LootJS losing the chance of the entry it replaces
- Fixed LootJS loot functions shown on the loot added after them instead of the loot they change

## [2.4.0]

- Added `spawnInfo` configuration to hide entity spawn info
- Chances and rolls depending on luck show one row per luck value
- Entry chance accounts for quality and luck
- Chances in pools with alternatives account for the weight of the alternative that is picked
- Number converters, count and chance modifiers and entry factories receive the condition tooltips of their conditional values
- Scrollable tooltip by mouse wheel when taller than screen
- Counts and chances show most likely value, level rows, charts (`showCharts`) and formulas (F3+H)
- With `showInGameNames`, IDs (biomes, dimensions, structures, …) and tags are shown translated when a translation exists, in spawn info too
- Broken loot function or condition support from other mods no longer hides the whole loot table
- Broken loot entry, tooltip or trade support from other mods shows that part as unsupported instead of hiding the whole loot table or trader
- Storage and enchantment level number providers show their value instead of unknown
- Enchantment level based values show as one number with level rows instead of a structure tree
- Fixed names built from arguments (e.g. GregTech `%s Dust`)
- Fixed LootJS `replaceLoot` hiding the whole loot table by updating to LootJS 3.7.0
- Broken loot modifications from LootJS, global loot modifiers or other mods are skipped instead of hiding the whole loot table
- Invalid configuration values are skipped with a warning instead of silently resetting the whole option to defaults
- Blocks dropping only themselves stay hidden when only auto-detected global loot modifiers apply to them
- Fixed untranslated equipment slots in entity equipment loot on Fabric

## [2.3.0]

- Added support for custom ingredients that are not Ingredient subclasses
- Improved count and chance detection
- Fixed server crash on Forge when GLM cannot provide its codec
- Reworked trades UI, displaying trader spawn egg
- Fixed missing tooltip in JEI and REI block loot
- Entity loot shows where entity spawns naturally (dimensions, biomes, structures, weight, group size)
- Added `showEntitiesWithoutLoot` configuration to show spawning entities that drop nothing
- Lower client memory use with JEI and EMI
- Faster loot scan with global loot modifiers
- Fixed random maximum count shown for binomial count
- Updated Chinese translation (ZetaY)

## [2.2.0]

- Fixed errors from JEI when using REI Plugin 
- Global loot modifiers are shown only on loot tables where all their conditions can pass
- Entity and gameplay loot tables are listed in stable order
- Job sites of modded villager professions are resolved from the POI registry
- A loot table referenced by another loot table no longer triggers entity scan
- Added support for trades of custom entities
- Added `IServerRegistry.getServerLevel`, so a plugin can read the level its data is collected from
- Global loot modifier plugins are now declared by implementing `IGlobalLootModifierPlugin` on all loaders
- Fixed global loot modifier plugins from other mods being ignored on NeoForge
- Moved Farmer's Delight support into new mod `ALI Compat`
- Fixed LootJS function tooltips showing raw translation keys
- Fixed LootJS enchantment pattern filter showing a raw record dump
- Fixed LootJS damaged item filter labelled as `ENCHANTABLE`
- Fixed LootJS tag entries not showing their conditions and modifiers
- LootJS replaced and modified loot now keeps the count of entry it replaced
- Fixed LootJS filter tooltips shown without their value
- Fixed LootJS custom player action not shown on the loot it applies to
- LootJS entries ALI can not read no longer discard whole loot table
- Fixed loot entries with an empty tag matching every LootJS item filter
- Added support for LootJS item filters used as item predicates

## [2.1.0]

- Added `tooltipColors` configuration to change the tooltip text, value, error and branch colors
- Enum values shown in tooltips are translatable
- Removed equipment pattern from the default Trial Chambers loot category - it also matched unrelated modded equipment loot tables
- Displaying loot entries inside tooltip (e.g. in Shulker Box)
- Fixed crash on server start in rare cases

## [2.0.1]

IMPORTANT - Advanced Core Info (ACI) mod is now required dependency!

- Fixed crash on server start when a modded mob returns no loot table id

## [2.0.0]

- Smaller network payload - the items of a loot table and the costs/results of a trade are no longer sent, the client reads them from the loot tree it already receives
- Item tags are resolved on the client, so a tag entry follows datapack/tag reloads and stops listing items the recipe viewer hides
- Improved rendering performance with a lot of slots (radimous)
- Improved world load and recipe viewer reload times - loot tables are matched to entities by their id instead of by creating a sample entity of every registered type
- Entity loot table variants (like sheep colors) are recognized without registering an entity variant factory
- Added `entityLootTables` configuration for entities whose loot table id follows no naming convention
- Minor changes to tooltips - fewer levels in some cases
- Added tooltip note on trade level/pool badges showing how many trades are randomly selected
- Improved category height management in REI
- Hiding items in EMI/JEI/REI doesn't hide whole loot table, only removes specific item
- Displaying/hiding advanced tooltip in EMI/REI without reload
- Hiding empty `----- MODIFIERS -----` line in tooltip
- Conditional count modifiers are no longer hidden in non-advanced tooltip
- Conditional count modifiers widen displayed count range instead of being ignored
- Blocks that only drop themselves are hidden by default (configurable)
- Used colored background for loot that has some predicates (except few configurable exceptions like chance or if survives explosion)
- Fixed blocks sharing a loot table (e.g. wall variants) losing their loot modifiers and entries
- Added support for NeoForge's `BasicItemListing` trades
- Added support for Forge's ingredients (compound, difference, intersection, partial NBT, strict NBT)
- Added support for NeoForge's ingredients (compound, difference, intersection, data component, block tag)
- Added support for Fabric's ingredients (any, all, difference, components, custom data)
- Fixed recipe screenshot not working on EMI
- Displaying horizontal scrollbar when tree is too deep

## [1.12.0]

- Network optimization on larger packs (~25% less data transferred)
- Client now requests for data from server instead of waiting for server, fixing occasional freeze when connecting to server
- Clamped negative count values
- Fixed calculating chance for Random Chance With Enchanted Bonus predicate
- Removed displaying of common item components (max_item_stack: 64 etc.)

## [1.11.0]

- Fixed warning when loading fake loot tables
- Fixed conditionally removed loot not displayed (LootJS)
- Dropped support for most mods except LootJS (Support should be done by mod owners)
- Networking optimization - sending translation keys as indexes (~40% less data)

## [1.10.0]

- Fixed sporadic crash when hovering over item
- Block and Entity categories use tags/blocks/entityTypes instead of classes for filtering

## [1.9.1]

- Fixed latest feature not displayed due to old configuration file
- Fixed fake loot tables not loaded on Forge
- Defined catalyst as list of Ingredients
- NOTE: Configuration file will reset!

## [1.9.0]

- Added catalyst ingredient to loot categories (e.g. Fishing Rod → Fishing Loot Category)
- Added hardcoded vanilla loot extendable as datapack (see Wiki info)

## [1.8.3]

- Improved auto-detected tooltip

## [1.8.2]

- Fixed sporadic game freeze on world start

## [1.8.1]

- Fixed auto-detected GLM tooltip
- Display item entry as empty entry if item is empty (air)

## [1.8.0]

- Using serialized JSON data for displaying auto-detected modifiers/predicates/entries/GLM
- Fixed missing loot info for LootJS pools

## [1.7.3]

- Fixed loot tree rendering in edge cases
- Fixed crash on older version of Forge or NeoForge

## [1.7.2]

- Fixed missing loot information on Forge
- Fixed rendering blocks on REI and EMI
- Fixed missing loot info from Aquaculture 2 (and other mods that used reflection for injecting loot)

## [1.7.1]

- Fixed detection of server mod presence from client on Fabric
- Added traders POI blocks

## [1.7.0]

- Displayed overflowed loot info in REI using scrollbar
- The mod is now optional for connecting, but requires both client and server for loot table synchronization
- Supported displaying trades for Villager Trade Rebalance
- Added missing NeoForge ItemAbility value tooltip

## [1.6.4]

- Fixed rare crash in some modpacks when obtaining localized registry name

## [1.6.3]

- Used localized names for Items/Blocks/Effects..., added config option to display them as ResourceLocations 
- Fixed unable to connect to Fabric server

## [1.6.2]

- Fixed freeze with JEI on world rejoin
- Improved error handling and recovery for data processing and synchronization
- Fixed chance value when used multiple probabilities in LootJS

## [1.6.1]

- Fixed suboptimal layout in some cases
- Fixed entity GLM condition list not complete
- Added support for GLM on Fabric implemented by PortingLib Loot library
- Resolved a client freeze when connecting to a LAN world
- Fixed reload not updating loot data
- Removed empty branches in loot table
- Fixed crash on second world login

## [1.6.0]

- Added GLM support (Global Loot Modifiers)
- Fixed missing spawn eggs for modded mobs on (Neo)Forge
- Hiding injected loot tables
- Improved loot info for unknown entries/modifiers/predicates
- Displaying loot table name in gameplay tooltip
- Fixed occasional no loot information

## [1.5.2]

- Fixed missing Wandering Trader trade info
- Decreased packet size when syncing to avoid timeout in some cases

## [1.5.1]

- Optimized data synchronization
- Fixed LootJS missing modifiers and predicates in tooltip
- Displaying properties of auto-detected modifiers/predicates that doesn't have compatibility

## [1.5.0]

- Registrable value type
- Decreased memory consumption
- Fixed not correctly displayed item count for LootJS loot table
- Fixed entities not showing loot tables added by LootJS
- Configurable list of entities that will be excluded from creation (causing crash)

## [1.4.0]

- Sort loot by chance, descending (highest chance first).
- Configurable custom categories using JSON configuration file (client and server side)
- Removed resource pack configuration
- Improved loot data synchronization and logging

## [1.3.9]

- Fixed crash on failed mixin

## [1.3.8]

- Fixed deadlock while receiving loot data on Fabric
- Fixed subsequent /reload doesn't block registration thread (Hope that this is final fix for /reload bug)

## [1.3.7]

- Finally fixed bug with /reload

## [1.3.6]

- Fixed memory leak of ClientLevel
- Fixed reload caused missing loot entries
- Added compatibility for Mantle

## [1.3.5]

- Fixed crash on Forge 47.4.0+

## [1.3.4]

- Added compatibility for Supplementaries
- Added compatibility for Moonlight
- Added compatibility for The Bumblezone
- Added compatibility for Villagers Plus
- Added compatibility for Cultural Delights
- Added compatibility for Sawmill
- Added compatibility for Hybrid Aquatic
- Added compatibility for Snow! Real Magic!
- Added compatibility for Deeper And Darker
- Added compatibility for Repurposed Structures
- Added compatibility for Immersive Engineering
- Fixed crash when registry is unavailable
- Fixed unwanted modification of components
- Fixed missing item stack modifications for LootJS items

## [1.3.3]

- Display merchant offer if it's possible to determine it's content even without mod support
- Added zh_cn translation (ZetaY)

## [1.3.2]

- Fixed crash when used LootJS with Table/Type Modifier

## [1.3.1]

- Display duplicit information only when Advanced tooltip is enabled
- Fixed crash when NULL loot table

## [1.3.0]

- Added Trade info support for vanilla
- Fixed memory leak in JEI plugin
- Fixed crash when used with c2me

## [1.2.5]

- Fixed no LootJS info displayed when adding to empty loot table

## [1.2.4]

- Fixed no tooltip in part of right panel in REI
- Fixed REI doesn't show entity loot table when right-clicked on Spawn Egg
- Fixed rare tooltip bug printing nonsense
- Supported reload
- Fixed Ingredient tooltip
- Make uppercased chest name from loot table name if missing translation
- Added es_ar translation (Texaliuz)

## [1.2.3]

- Fixed crash on failed mixin

## [1.2.2]

- Fixed crash when empty itemStack

## [1.2.1]

- Fixed duplicating slots
- Added missing LootJS AnyStructure condition tooltip
- Extended LootJS ItemStack tooltip
- Fixed sporadic missing loot info
- Fixed sporadic crash on startup
- Fixed show recipe outputs doesn't follow modifier changes
- Changed modifiers and predicate names to match official names
- Hiding 100% chance text

## [1.2.0]

- Changed API
- Added API support for loot modifiers
- Displaying loot changes made by LootJS

## [1.1.8]

- Fixed view usages in EMI not working
- Used black text in REI loot name
- Ellipsis loot name when too long and added tooltip

## [1.1.7]

- Fixed crash when decoding loot table

## [1.1.6]

- Changed mod load ordering to prevent random crash
- Fixed crash when used with EMI
- Fixed crash when encoding loot table

## [1.1.5]

- Fixed loot overflow in REI
- Fixed loot overflow in JEI
- Fixed loot overflow in EMI
- Fixed crash when starting server

## [1.1.4]

- Fixed crash when used on standalone server

## [1.1.3]

- Fixed crash when used on standalone server
- Fixed crash when failed to encode loot table

## [1.1.2]

- Used compression for transferring loot tables
- Removed forced fabric-loader version
- Added missing tooltips
- Added components tooltip

## [1.1.1]

- Removed entity tooltip in REI
- Fixed enchantment level coloring
- Fixed double tooltip rendering in JEI

## [1.1.0]

- Fixed gameplay sub-categories not showing on multiplayer
- Apply item modifiers (like potion/name/lore...) to displayed item
- Fixed bonus count calculation
- Fixed missing tooltip in REI right panel when displayed ALI category
- Added missing group tooltips
- Performance improvements

## [1.0.5]

- Changed displaying of tooltips
- Fixed crash while converting loot function

## [1.0.4]

- Fixed crash when creating entity
- Added missing tooltips
- Added delimiters to tooltips

## [1.0.3]

- Fixed crash on Fabric
- Fixed missing conditions

## [1.0.2]

- Fixed crash with mixins in ApplyBonusCount

## [1.0.1]

- Fixed crash when referring to tag with no items