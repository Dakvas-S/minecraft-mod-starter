# Giga Structure

Fabric mod for Minecraft 26.1.2 that generates gigantic multi-chunk structures.

This branch contains the **scaffold**: build setup, mod metadata, package layout
and the canonical structure names. Generation code is developed on
`mod/giga-structure-dev`.

## Planned structures

| ID | Class (planned) | Notes |
| --- | --- | --- |
| `gigastructure:giga_tower` | `structure/GigaTowerStructure` | vertical mega-structure |
| `gigastructure:giga_vault` | `structure/GigaVaultStructure` | underground vault complex |
| `gigastructure:giga_bridge` | `structure/GigaBridgeStructure` | bridge across terrain |
| `gigastructure:giga_forge` | `structure/GigaForgeStructure` | industrial forge |

Names live in `com.dakvas.gigastructure.structure.GigaStructures`.

## Package layout

```
com.dakvas.gigastructure
├── GigaStructureMod.java     entry point
└── structure/
    └── GigaStructures.java   structure IDs
```

Planned additions on the dev branch:

```
com.dakvas.gigastructure
├── structure/                one class per structure
├── worldgen/                 structure types, placement, biomes
├── config/                   mod settings
└── util/                     NBT loading, block palettes
```

## Build

Requires JDK 25.

```sh
./gradlew build
```

The mod jar is written to `build/libs/gigastructure-0.1.0.jar`.

## Branch workflow

- `main` — shared repository files (README, `.gitignore`, notes)
- `mod/giga-structure` — stable branch of this mod
- `mod/giga-structure-dev` — development branch of this mod
- `test/test-block` — pipeline test with a single test block

Commit on `mod/giga-structure-dev`, then merge into `mod/giga-structure` at
milestones.
