# Alkatraz

Spigot/Paper/Purpur magic plugin: spell casting by click sequence, wands, magic circles 0-5, 11 equipment slots, engravings, research tree, magic mobs, config-driven recipes, public API. Targets MC 1.19-1.26. Maven multi-module, `me.nagasonic:alkatraz-parent`, version via `${revision}` in the parent pom, parent `javaVersion` 17.

## Layout
- `api/`   public API, published to a Maven repo; external plugins depend on it. **Additive changes only.** Flag anything breaking.
- `core/`  version-independent plugin logic.
- `dist/`  assembles the shaded final jar (`Alkatraz_${revision}.jar`).
- `v1_19_R1` ... `v1_21_R7`, `v26_R1`, `v26_R2`  one NMS adapter module per revision (15 total; 1.19.4 uses v1_19_R2, 26.3 uses v26_R2 — the former v1_19_R3/v26_R3 modules were byte-identical duplicates and were removed).
- `mob-brain-system-ai-expansion-plan.md`  design plan for mob AI. Read it before touching magic mobs.
- `wiki\<version>` documents features and API usage; keep it in mind when behaviour changes.

## Hard rules
1. `net.minecraft.*` and `org.bukkit.craftbukkit.*` imports live ONLY in version modules. `core` and `api` talk to NMS through an interface. A feature that needs NMS = interface in core/api + an implementation in every version module (or an explicit, documented fallback).
2. Bukkit/Spigot API is main-thread only. Async is for pure computation/IO; hop back with the scheduler before touching worlds, entities, inventories.
3. Spells, items, engravings, research nodes and recipes are config/YAML driven and must survive `/alkatraz reload`. Do not hardcode user-facing strings; use the language files.
4. Do not edit `target/` output, and never change or commit the machine-specific `testServerPath` in the parent pom.
5. Cleanup matters: cancel tasks, remove listeners, remove boss bars/glow/temporary blocks on disable, quit, death and world change.
6. Spell click codes (R/L/S sequences) must stay unique per spell and must not become prefixes of another spell's code.

## Changelog
Every change is recorded in the changelog for the current `${revision}`: `changelog/<major>_<minor>_<patch>.md` (e.g. `1_0_0.md`), created if missing. Put entries under `Added`, `Changed`, `Fixed`, `Performance`, `Removed`, `API` or `Documentation`, and describe only the net result - never a feature that was added and then removed again.

## Build (always quiet, you only need errors)
- Fast, single area:  `mvn -B -q -pl core -am package`
- Full:               `mvn -B -q clean package`
- Install to test server (ask first):  `mvn -B -q -PexportToServer clean package`
- There is no automated test server; say clearly when something needs in-game verification and give exact steps (commands, items, expected result).

## Verification before "done"
Compile the affected module with `-am`. If `api/` or `core/` changed, run the full build so every version module still compiles.

## Unverified assumptions (confirm with me, then delete this section)
- Whether NMS modules need Spigot BuildTools artifacts in the local `.m2`.
- Java version: the `v26_*` modules override `javaVersion` to 25 in their poms (Spigot 26.x classes are class-file version 69, i.e. Java 25), so a full build needs JDK 25+; all other modules inherit the parent's 17.
- Where spell/item YAML and language files live, and whether any unit tests exist.
