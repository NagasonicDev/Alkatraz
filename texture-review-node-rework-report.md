# Node Texture Rework Report (390 files)

Rework of the 390 research-node textures in `resource-packs/Alkatraz-Modern/`
(389 files in `assets/alkatraz/textures/item/node/` + `item/gui_research_node_done.png`),
executed with the rubric in `.opencode/commands/texture-review.md` (16x16 pixel-art rubric
and 0-10 scoring; the command is normally read-only — editing was the user's explicit override
for this task). Work was split into 13 alphabetical batches run by parallel subagents
(max 6 concurrent), each editing only its own file list.

Originals are backed up outside the repo at
`C:\Users\adamq\AppData\Local\Temp\opencode\node-backup-390\` (with `manifest.json`:
sha256 + byte size per file). The pack folder is git-ignored (`/resource-packs/`), so
nothing here is tracked by git; verify on disk against the backup.

## Result summary

- **318 / 390 files changed, 72 left untouched** (verified clean / already >= 8/10).
- All 390 files are still 16x16 RGBA. **Alpha masks are pixel-identical to the originals
  in all 390 files — 0 exceptions.**
- Locked-state files are now a single neutral grey ramp (steps >= 24 luminance apart)
  with a symmetric padlock dimmed below the emblem highlight (padlock is never the
  brightest pixel).
- Unreadable completed/in-progress badges (slash blobs, bead blobs, white/mint slashes)
  were redrawn inside their existing socket bbox as a green tick or a rimmed hourglass.
- Near-duplicate colours (RGB distance < 20) merged pack-wide; lone pixels removed
  except documented deliberate accents (below).

## Per-batch outcome (changed / unchanged)

| Batch (alphabetical range) | Changed | Unchanged | Notes |
|---|---|---|---|
| 1 abyssal_mastery..arcane_theory | 25/32 | 7 | All `*_available` clean except abyssal_ward; arcane_theory vs ashen_theory measured NOT a clone (Jaccard 0.34-0.62 by state), motif kept |
| 2 archmage..bulwark_light | 28/32 | 4 | Two agents worked this batch concurrently; second reconciled on top (archmage glint merge + padlock column). ashen_theory clone claim verified stale |
| 3 celestial_phantom..dark_eclipse_compact | 26/32 | 6 | cyclone_ward clone claim verified stale (48-92px diff per state); shape kept |
| 4 dark_quiet_shadow..earth_sovereign | 31/32 | 1 | earth_bulwark_vow differentiated from cyclone_ward with bastion motif |
| 5 earth_stone_memory..flame_study | 12/32 | 20 | Lightest batch: most files already clean; locked quantization + padlock dimming only |
| 6 focus_discipline..heat_siphon | 29/32 | 3 | gale_wisps hook regularized; chunky tick template established here |
| 7 hellfire_sovereign..light_sovereign | 28/28 | 0 | immolation_aura given flame-crown differentiation vs focus_discipline (all 4 states) |
| 8 luminarch_theory..night_harvest | 23/28 | 5 | Displaced by a duplicate agent (see Incidents); re-run to completion. Green-bevel completed files converted to gold |
| 9 oblivion_theory..ritual_geometry | 22/28 | 6 | Worked twice concurrently (see Incidents); final state = batch-8 pass + main-session gold-bevel fix |
| 10 sanctum_theory..smoke_shroud | 23/28 | 5 | Locked ramp standardized to 26/52/78/104/130/156, padlock 130 |
| 11 solar_focus..stonebond_will | 23/28 | 5 | Note: two completed ticks extend 2px into empty background within the shared SE badge zone |
| 12 storm_theory..void_lash | 24/28 | 4 | Cross-state emblem shape mismatches noted, not redesigned |
| 13 void_ward..wind_theory + hidden + gui | 24/30 | 6 | hidden.png: near-dup field merge only (glyph left); gui_research_node_done.png verified already clean |

## Main-session fixes after the batches

1. **Gold bevel restoration (4 files):** the duplicate batch-9 writer's green-to-gold bevel
   conversion on `oblivion_theory_completed`, `oceanic_theory_completed`,
   `pressure_surge_completed`, `ritual_geometry_completed` was overwritten by the
   concurrent batch-8 rewrite (which rebuilt from its pre-edit dump). Reapplied in the
   main session: `#E8F0C0->#F0E0A8`, `#9CD86A->#F2B43A`, `#3E7A3E/#322642->#B8691F`,
   tick `#7AE89A->#3A9E5E` (100-104 px per file, alpha unchanged).
2. **Locked tint normalization (23 files):** batches 4/5/9 left a faint violet tint in
   locked ramps/badges (`#8A8A9A` badge = RGB 138,138,154; batch 5 ramps were
   violet-greys). Normalized to true neutral grey by luminance: badge -> grey 140;
   batch-5 ramps quantized to the standard 26-step ramp (padlock 130, emblem max 208).
   Luminance structure unchanged; alpha unchanged.
3. **Displaced batch recovery:** hash comparison vs backup showed batch 8
   (luminarch_theory..night_harvest) at 0/28 changed — it had been displaced by the
   duplicate oblivion batch. Re-run and completed (23/28 changed).

## Incidents (concurrency)

- Batch 2 and the oblivion batch (indices 8/9, same file list) were each worked by two
  agents simultaneously. Both duplicate agents detected the concurrent writes, waited
  for stability, and reconciled instead of blindly overwriting. One consequence was
  the displaced luminarch batch above, and one lost fix was the gold-bevel conversion
  (restored in the main session). Final state was verified programmatically (below),
  not taken on trust from agent reports.

## Final verification (executed in main session, all 390 files vs backup)

- Dimensions/mode: 390/390 are 16x16 RGBA.
- Alpha: **0 files differ from backup** (pixel-identical alpha channel everywhere).
- Changed vs backup (sha256): 318/390.
- RGB-distance < 20 colour pairs: **1 file remains** — `solar_focus_in_progress`
  (hourglass chamber vs emblem gold, dist 17.5, zero adjacencies; deliberate
  pack-template consistency, batch 11).
- Locked files with non-neutral opaque colours (excluding pack border `#0F0820`): **0**.
- Files with a <=1px colour: 14 — all documented deliberate accents: `#FFD166`
  hourglass sand tip (6 in-progress files in the luminarch batch), eye glints
  (`air_storm_eye_available`, `void_ward_*`, `ward_craft_*`).
- Files with >= 3 identical consecutive full rows: 5 — `awakened_focus_*` (3, background
  rows 2-4), `frost_ward_available` (empty background rows 11-13),
  `hellfire_sovereign_locked` (panel rows). Background-only; left as-is.

## Unresolved (noted by batch agents, intentionally not redesigned)

Per the no-wholesale-redesign constraint, these were documented but left unchanged:

- Cross-state emblem mismatches (emblem shape differs between available and
  completed/in-progress/locked states): glacial_barrier (cloud vs shard),
  healing_current (droplet vs heart), grand_ward / focus_discipline (flat vs tall
  diamond/eye), stonebond_will, tectonic_sense, tidal_sovereign, tidal_studies,
  titan_bastion, void_lash, storm_theory (globe), mana_conduit / mana_conservation /
  mana_reservoir / mana_sovereignty, mountain_wraith (ghost vs peak),
  water_restorative_current (vortex), spell_synthesis (crest twin of shadow_insight,
  kept), squall_ward/panels retained per batch notes.
- `mana_sovereignty_available` layout matches `light_sovereign_available` (hue only).
- `hidden.png` glyph ambiguity from the prior report (out of scope for a special file;
  only its near-duplicate field colour was merged).
- Mint `#7AE89A` tick variant kept in a few completed files where the emblem highlight
  is brighter than the tick (legible; pack now mixes tick colours by design).
- Locked files lose their faint family tint pack-wide (neutral ramp rule); locked outer
  frame reads slightly lighter than in other states in batches using a full-frame remap.

## Prior report staleness warning

`texture-review-report.md` was written against an earlier texture version. Many of its
claims (14-colour palettes, filled margins, flat slabs, identical frames, clone pairs)
were verified already-fixed in current pixels by multiple batches. Do not re-apply its
fixes blindly; always verify against current pixels (and now against the backup).

## Manual verification still needed (no test server available)

1. Copy `resource-packs/Alkatraz-Modern/` into a test client's resourcepacks folder
   (or via the server pack) and enable it.
2. Open the research tree GUI; check a sample of nodes in all four states
   (available / completed / in-progress / locked) at GUI scale — especially locked
   emblems (detail may merge where near-identical tones were quantized, e.g.
   cinder_ward_locked, crystal_resonance_locked, earth_quarry_signs_locked),
   the redrawn ticks/hourglasses, and immolation_aura's flame crown.
3. Compare against the pre-rework pack if judging lost hue identity in locked states.

Scratch scripts and contact sheets from the batches live in
`C:\Users\adamq\AppData\Local\Temp\opencode\node-batch-*\` (not in the repo).
Nothing was committed.
