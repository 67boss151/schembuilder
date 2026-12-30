# Quarry for Fabric 1.21.4

## Install

1. Use Minecraft Java 1.21.4 with Java 21 and Fabric Loader 0.16.10 or later. This project was built with Fabric API 0.119.4+1.21.4.
2. Place the Quarry JAR and a matching [Fabric API](https://modrinth.com/mod/fabric-api/versions?g=1.21.4) JAR in the instance's mods folder. Quarry reads .litematic files directly. Litematica and MaLiLib are optional.
3. Start with a backup or a disposable world. Press **K** in a world to open the workshop. **P** pauses or resumes. **End** stops. You can rebind these in Controls under Quarry. Normal menus and manual attack or use input pause a running job. Stop before changing the selection.

Quarry is a client mod. The world, selection and storage link reset on a world or dimension change. Settings and the local purchase ledger persist. Keep the game in focus and supervise jobs. Mining and placement change the world permanently and there is no undo.

## Build from a schematic

- Aim at the surface where the low X, Y, Z corner should start. Choose **Builder → Schematics**. **Open folder** opens the instance's schematics directory. Put compressed .litematic files there, refresh, then click a file. Scroll long lists.
- Drag the model to orbit and use the wheel to zoom. Reset restores the camera. Turn rotates the actual plan clockwise by 90 degrees, including block states. Here places the corner next to the block under the crosshair. Each axis button moves one block, or ten with Shift.
- Close with K or Escape to see the translucent guide. The world guide shows missing cells. The panel shows the whole model. Settings can hide the world guide. Some special renderers, including chests, fluids and other block entities, use simplified substitute models.
- The material columns show full-plan item counts and the shortage after matching world blocks and counting inventory. A double slab costs two slabs. Waterlogging counts a water bucket use. Container contents, equipment, offhand, crafting recipes and linked storage are excluded from the available count. Unloaded cells are provisional.
- Start begins normal player movement, aiming and interaction. The job checks exact states on later scans, including a final pass. It never removes existing obstacles for a build. If the job pauses, check the message, clear obstructions or supply the missing support, material or state, then resume.

## Dig an area

- Aim at opposite corner blocks and press **[** and **]**. Alternatively use Set A and Set B. Both corners are inclusive. Select Digger to see the amber world box. The diagram shows proportions and the panel shows exact dimensions. Adjust B with the axis buttons.
- The direction button cycles through six layer and row orders. Down / +X starts at the top and advances rows toward positive X. Rows alternate direction. Skip blocks accepts comma-separated registered block IDs, such as minecraft:obsidian,minecraft:chest. The list replaces the old list. Unbreakable blocks, standalone fluids and air are excluded automatically.
- Tool selection uses suitability and mining speed. Protect tools excludes tools with at most two uses left when choosing a tool. Keep spare tools available. Protect valuables by adding containers and other sensitive blocks to the skip list. Normal water, gravity, redstone, paired blocks and drops can affect neighboring cells.
- Progress is a live count. Skip totals can change when water flows into a cleared cell. Full inventory pauses mining unless linked storage can free a slot.

## Inventory and movement

Settings controls interaction delays in ticks, camera turn limit in degrees per tick, walking range, confirmation timeout and hotbar refills. The movement search considers nearby loaded ground with headroom, one-block steps and solid footing. It does not construct scaffolding, fly, swim, bridge drops or guarantee a route. Stay nearby and reposition for tall, deep or disconnected sections.

**Link storage** is optional. Aim at a regular chest or barrel you control and select Settings → Link storage. Verify its coordinates. Keep it outside the dig. When supplies run out with Refill hotbar enabled, Quarry can retrieve a plain matching stack with a normal quick move. When mining fills the inventory, it can deposit a plain stackable item from the main inventory whose item type was absent when the job started. This can include any newly acquired item type. It excludes hotbar deposits and stacks with component changes. Unlink storage to turn both transfers off. It pauses if storage is unavailable or the transfer fails. No items are intentionally dropped.

## DonutSMP and multiplayer

In 1.0.1, join your own private server as an operator with permission level 2 or higher. Press K and click **Enable automation** at the top. This saves the current address in permittedServers. Start a Builder or Digger job normally. Stop the job and click **Use guide only** to remove the address. This is a local setting for your client. It grants no permissions on the server.

The auction API host remains api.donutsmp.net. Connecting to a private Minecraft server does not change it. Do not supply a private server key to that host.

The [server rules](https://rules.donutsmp.net/) prohibit automatic placement, mining, inventory and economy macros. Do not run these features on DonutSMP. Use the visual guide and place blocks manually. The mod defaults to automation in singleplayer only. For a private server where the operator permits these actions, permittedServers in config/quarry.json accepts exact lowercase server list addresses, including the port if saved. Recognized DonutSMP addresses and server brands remain blocked. Name matching cannot identify every proxy. Follow the actual server rules.

The [official API](https://api.donutsmp.net/index.html) and [schema](https://api.donutsmp.net/doc.json) provide GET /v1/auction/list/{page} and GET /v1/auction/transactions/{page}. They publish no purchase operation. The transaction schema identifies sellers but has no buyer identifier. Quarry uses listing queries only. It never buys, sends auction commands, monitors purchases or automates auction menus.

1. For optional read-only queries, generate your own API key with /api on DonutSMP. Set DONUTSMP_API_KEY in the launch environment or save only the key in config/quarry-api-key.txt. Keep it private. Do not include the word Bearer. The file is plain text.
2. Load a schematic and let the scan finish. In Auction House, click a missing material or Find all. Only item names are sent as search terms. The mod uses the documented JSON search body on GET, with lowest_price ordering. Results are filtered by exact item ID. Set AH pages from 1 to 10. Requests are serialized at least 650 ms apart, below the documented 250 per minute. A 429 pauses further searches for at least 60 seconds. Other clients sharing the same key can also consume quota.
3. Rows show stack count, unit price, seller and total. The green first row is the lowest total affordable single listing covering the shortage. If none covers it, the green row gives the lowest affordable unit price. Other results sort by unit price. Red exceeds the remaining budget. Prices reflect the pages returned and may change or expire. Check the actual item, seller and total in game.
4. After a successful manual purchase, select the listing and choose **Log paid**. Cancel if the purchase failed. History and spending use config/quarry-purchases.json across this instance. Set the cumulative limit in whole in-game dollars. It affects recommendations and new manual entries only. It cannot restrict spending done outside Quarry.

## Compatibility and checks

This reader handles palette-based compressed Litematica NBT, multiple regions, signed sizes and contiguous packed indices. It normalizes the enclosing minimum corner. Unknown IDs or properties, conflicting solid overlaps and truncated data are rejected. The limits are 96 MiB tracked NBT, 16 million region cells in total, 500,000 non-air cells and one million dig cells. Large or detailed models may use substantial GPU memory. Older formats requiring data fixing and newer blocks missing from 1.21.4 need conversion first.

Only states obtainable through supported normal interactions can be automated. Entities, inventory NBT, sign text, scheduled ticks, flowing liquids, lava pouring and arbitrary powered or growth states are outside the builder. Some attachments and neighbor-dependent states may need manual work. Reach checks, live raycasts, ordinary server acceptance and server protections still apply. Delays and timeouts allow for latency. There is no guarantee against later server corrections.

Run `gradlew.bat clean build` on Windows with JDK 21. On Unix use `sh gradlew clean build`. The output is in build/libs. The verifyQuarry task runs under Fabric's development loader. It checks packed values, multi-region NBT, rotation, materials, directional traversal including narrow boxes, exact listing filters, recommendations and ledger persistence.

Development client checks used disposable survival worlds. The seven-cell case matched stone, double slab, oriented chest, oriented stairs and waterlogged slab. A subsequent three-cell dig removed the selected stone and preserved the other four cells. A separate barrel test pulled stone, built the row, deposited one new stack on full inventory and completed mining. Live authenticated DonutSMP requests and remote server latency were not tested.

The build uses a separate copy of the local Vein 1.21.4 Fabric setup with its Java version, Gradle wrapper, Loom, Yarn mappings and Fabric dependency versions retained. The source archive contains Quarry only. No existing mod or save is replaced.
