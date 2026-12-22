# Local Logistics

A Minecraft mod with two items: the **Icosahedron**, which moves items, fluids, energy, Mekanism chemicals and Ars Nouveau source between the places you bind to it, and the **Logistics Tome**, an animated guide to it.

- Bind blocks, connected blocks, areas or spots in the air; shift+right-click a bound place to name it.
- Per face: what may be sent (kept back) and what should be received (filled up to), by item, item data conditions (AND/OR on durability, enchantments, name...), or tag.
- World faces break or place blocks; drop faces pick up or spread items on the ground.
- Nearest / even / strict sharing, a 3D network view with per-route flow, and an on/off switch.

## Versions

| Branch | Minecraft | Loader |
|---|---|---|
| `1.21.1` | 1.21.1 | NeoForge |
| `1.20.1` | 1.20.1 | Forge |

## Recipes

- Logistics Tome: a book surrounded by 8 glass panes.
- Icosahedron: a nether star surrounded by 8 glass panes.

## Building

`./gradlew build` (the jar is in `build/libs`). `./gradlew runGameTestServer` runs the game tests; add `-PwithCompat` to load Mekanism and Ars Nouveau for them.
