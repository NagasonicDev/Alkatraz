# Rune Texture Rework Report (27 files)

Rework of the 27 rune item textures in
`resource-packs/Alkatraz-Modern/assets/alkatraz/textures/item/rune/`
(`rune_<material>.png`, CMD 3002–3027 engravings on vanilla materials),
executed with the rubric in `.opencode/commands/texture-review.md`
(normally read-only; editing was the user's explicit override, following
`texture-review-node-rework-report.md` and
`texture-review-equipment-rework-report.md` precedent: backup outside the
repo first, disjoint parallel batches, scripted central verification,
nothing committed). Work was split into 3 alphabetical batches of 9 run by
parallel subagents in one wave, each editing only its own file list and
writing its own report (`%TEMP%\opencode\rune-batch{1..3}-report.md`); this
session owns the central verification below.

## A. Method and design decision

- **Phase 0 (this session, scripted):** all 27 files were 16×16 RGBA,
  252 opaque px, 7–10 colours, alpha ∈ {0,255}, no single-occurrence
  colours and almost no near-duplicate pairs — technically clean.
  Compositionally they were all the same framed tile: an identical frame
  (56 px `#0F0820` + 27 px `#9A9AAA` + 25 px `#45454F` in every file) with
  the vanilla item cropped into a ~12×12 interior on a dark tinted field.
  Cropping clipped silhouettes (arrow, blaze rod, TNT, shield), dark items
  merged into their fields (gunpowder, obsidian, lapis), and several items
  read as undifferentiated blobs (obsidian vs phantom membrane vs dragon
  breath vs gunpowder).
- **Decision (user-approved): drop the frame → silhouette.** Every other
  pack inventory item (jewellery, armor) is a transparent-background
  full-16px silhouette; the framed tile is GUI-node language misapplied
  to inventory items, and the crop was the root cause of illegibility.
  Alternatives considered: keep frame + redraw interior (alpha-identical,
  but keeps the slab look and the 12px ceiling), hybrid outline
  (more noise risk at 16px). Unlike the node/equipment reworks, alpha is
  **not** pixel-identical here by design — the frame is removed.
- Originals backed up before dispatch to
  `%TEMP%\opencode\rune-backup-27\` (27 PNGs + `manifest.json` sha256/bytes).
  Restore = copy those files back over the live pack. The pack folder is
  git-ignored (`/resource-packs/`), so nothing here is tracked by git;
  verify on disk against the backup.

### Spec applied to all 27

- 16×16 RGBA; transparent outside silhouette + sparkle; no frame, no field.
- Item recognizable at 1:1 as its vanilla material, in vanilla pose,
  full canvas. Block runes (ice, iron block, netherrack, obsidian,
  redstone block, stone) redrawn as one isometric-cube template
  (top lightest, left mid, right darkest) differentiated by ramp/flecks;
  cactus/TNT keep their upright block-item poses.
- Palette derived from each file's own current item ramp (frame colours
  and dominant field colour excluded; dark tints brightened toward
  vanilla), ≤11 colours/file, flat ≥2px clusters, top-left light,
  no gradients/blur/antialiasing, no lone pixels.
- **Rune sparkle** (set identity, identical in all 27): 5px plus
  (centre + N/S/E/W) in exactly `#FFE8A0`, in transparent space near the
  upper silhouette with Chebyshev gap ≥2 (verified in all 27; no overlap
  exceptions needed).

## B. Per-batch outcome

| Batch | Files | Avg score before → after |
|---|---|---|
| 1 arrow..fire_charge | 9/9 changed | 3.7 → 7.0 |
| 2 glass_bottle..netherrack | 9/9 changed | 3.4 → 6.4 |
| 3 obsidian..tnt | 9/9 changed | 3.8 → 7.2 |
| **Total** | **27/27 changed** | **≈3.6 → ≈6.9** |

Highlights per batch (full per-file rows in the batch reports):

- **Batch 1:** arrow redrawn diagonal (was an upright mushroom/T);
  cobweb redrawn as open square-ring web (round version read as a ball in
  the agents' contact sheets); book rescued from two pale rectangles;
  blaze rod tip brightened off a near-duplicate of the sparkle gold.
- **Batch 2:** ice recut from blue pillars to an isometric cube (cube
  template established here); lapis **gold fleck dropped** (read as
  glowstone contamination next to the gold sparkle); magma cream's
  source highlight `#FFE9A0` (distance 1 from sparkle gold) replaced;
  golden apple sparkle-vs-highlight is the batch's closest pair (26.0,
  above threshold, sparkle sits in transparent space).
- **Batch 3:** shield rim/boss now read off a transparent field inside
  the canvas; obsidian/redstone/stone share the cube template in
  purple/bright-red/warm-grey ramps; poppy kept (was closest, 5→7.5);
  TNT recut as an upright dynamite stick with bent fuse (was a cropped
  red pot). **Phantom membrane (6.5) is the weakest silhouette** and the
  most likely second-pass candidate.

## C. Main-session fix after the batches

- **Shield boss near-duplicate (1 colour, 4px):** batch 3's prescribed
  boss highlight `#F0E0A8` sat at RGB distance 18.8 from the mandated
  sparkle gold `#FFE8A0` (<20 rule; non-adjacent, opposite corners).
  Recoloured in this session to `#E6CE8E` (distance 42 from sparkle, 68
  from rim `#C4A068`); 4 pixels, nothing else touched. This was the only
  `<20` pair in the set.

## D. Consistency notes and remaining weaknesses

- Cobweb (6.5): square rings read as web but the denser pale centre
  still flattens slightly; feather (6.5): straight SE edge leans
  blade-like at a glance. Both acceptable first passes, flagged by
  batch 1.
- Phantom membrane (6.5, batch 3): wing shape improved but still the
  blobbyest silhouette in the set.
- The five cube runes share one silhouette by design (vanilla block
  items); differentiation is colour/flecks only — netherrack is
  deliberately browner/duller than redstone, iron keeps a blue-grey tint
  vs stone's warm grey, obsidian is near-black violet.
- Golden apple's gold-on-gold sparkle (distance 26.0 to its highlight)
  is the weakest sparkle read in the set; all other sparkles sit on
  transparent background.
- New scaled shades where source ramps lacked a step (ice top/right
  faces, bottle cork, arrow wood browns, feather edge) are documented
  per file in the batch reports.

## E. Verification

Central pass (this session, all 27 files vs backup, scripted):

- **27/27 changed, 0 files with issues**: all 16×16 RGBA, alpha ∈ {0,255}
  (no partial-alpha pixels), 5–8 colours/file, sparkle exactly 5px
  `#FFE8A0` in every file, zero single-occurrence colours, zero
  near-duplicate pairs <20, zero frame colours (`#9A9AAA`/`#45454F`)
  remaining.
- Opaque pixels now 50–153/file (was 252): cubes 144–153, diagonal items
  (blaze rod 50, arrow 63) smallest.
- Visually spot-checked in this session (8× contact sheet on
  checkerboard): all 27 read as their vanilla items at a glance,
  silhouettes intact, sparkle present and separated everywhere.
- No Java/YAML/model/manifest changes: the 27 `item/generated` models,
  `minecraft/items/*.json` CMD range_dispatch entries and
  `asset-manifest.json` are untouched, so no build gate applies to this
  PNG-only change. One net-result line added to `changelog/1_0_0.md`
  under "Resource pack".
- Scratch scripts/contact sheets from Phase 0 and the central pass
  (`%TEMP%\opencode\rune-verify.py`, `rune-review-scratch\`) deleted
  after verification; batch scratch was deleted by the batch agents.
  Batch reports remain at `%TEMP%\opencode\rune-batch{1..3}-report.md`.

**In-game appearance is unverified** — no test server or client
screenshots in this environment. Manual check:

1. Copy `resource-packs/Alkatraz-Modern/` into a test client's
   resourcepacks folder (or via the server pack) and enable it.
2. `/give` a sample of engravings (or the 27 rune items directly) and
   check at 1:1 in inventory/hotbar: each reads as its vanilla material,
   the gold sparkle reads as a plus against transparent space, and the
   cobweb/feather/phantom membrane still read at hotbar size.
3. Compare against the pre-rework pack (backup path in A), e.g. check
   that a rune item is still distinguishable from its vanilla material
   item side by side in the inventory.

## F. Final verdict

The rune set now uses the full 16×16 grid the way every other pack
inventory item does: recognizable vanilla silhouettes, flat
ramp-derived palettes with top-left light, isometric cubes for block
runes, and one shared gold sparkle as set identity — at an average
texture-review score of ~6.9/10 (up from ~3.6), with all invariants
verified programmatically. The ceiling is set by 16px limits on the
cobweb, feather and phantom membrane silhouettes and by the lack of
in-game verification. Next steps, in order: (1) in-game 1:1 check per
section E; (2) optional second pass on phantom membrane/cobweb/feather.
Nothing was committed.
