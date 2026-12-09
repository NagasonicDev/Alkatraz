# Texture review — equipment, wands and armor revamp (report)

Scope: 220 files in `resource-packs/Alkatraz-Modern/` — worn armor layers
(8×64×32), armor item icons + `_3d` atlases + models (4 sets × 4 pieces),
wand atlases/models (10× 32×384 animated + JSON), jewellery icons (112),
grimoire atlases/models (8+8). Executed with the rubric in
`.opencode/commands/texture-review.md` (normally read-only; this revamp is
the user's explicit override, following `texture-review-node-rework-report.md`
and `texture-review-pan-arrows-report.md` precedent: backup outside the repo
first, disjoint parallel batches, scripted verification, nothing committed).

Work was split into **6 parallel batches (6 concurrent subagents, one wave)**,
each editing only its own file list and writing its own report
(`%TEMP%\opencode\equipment-batch{1..6}-report.md`); this session owns the
central verification below.

## A. Method and invariants kept

- Phase 0 recon (this session): worn layers were flat 2–3 tone slabs
  (9–15 colours/file, 1016 opaque px humanoid / 368 leggings); armor icons
  8–11 colours; wand atlases 6–18 colours (void wand only 6); jewellery
  icons flat 8–11 colour silhouettes. `_3d` armor and wand/grimoire models
  already had named detail elements; their atlas patches were flat.
- Originals backed up before dispatch to
  `%TEMP%\opencode\equipment-wands-armor-backup\` (220 files mirroring
  `resource-packs/Alkatraz-Modern/`, plus `manifest.json` sha256/bytes).
  Restore = copy those files back over the live pack.
- Kept pixel-identical everywhere: PNG dimensions/mode and the **alpha
  channel** (verified central pass: 0 alpha diffs, 0 dimension/mode diffs
  across all 170 PNGs). Detail was painted only inside existing silhouettes.
- New shades were derived by scaling each file's own palette (hue preserved,
  ≤6 new shades/file, mostly ≤2); flat ≥2px clusters, top-left light, no
  gradients/blur/antialiasing, per the texture-review rubric.
- Models (JSON): **add-only**. No existing element, face, UV, display,
  parent or texture entry was changed (central pass: parsed prefix/keys
  equal to backup for all 50 model files). 80 elements were added across
  34 models. Plain `item/generated` models (armor icons, jewellery) were
  left untouched by design.
- Wands: pixels varying between the 12 animation frames (overlay glow) were
  left pixel-identical; only the static base was repainted (verified:
  0 overlay violations in both wand batches; blaze wand frame-diff sequence
  unchanged). `.png.mcmeta` files were not edited.
- No Java, YAML, lang, equipment-JSON or CMD changes. The pack directory is
  git-ignored, so the assets are not tracked by git; verify on disk against
  the backup. One net-result line added to `changelog/1_0_0.md` under
  "Resource pack". Scratch scripts/contact sheets lived under
  `%TEMP%\opencode\equip-batch*\` and were deleted by the batch agents.

## B. Per-batch outcome

| Batch | Scope | Changed | Avg score before → after |
|---|---|---|---|
| 1 Worn armor | `humanoid` + `humanoid_leggings`, 4 sets (8 PNG) | 8/8 (774–831 px/layer humanoid, 201–207 leggings) | 4.4 → 6.3 |
| 2 Armor apprentice/enchanter | icons + atlases + `_3d` models (24 files) | 24/24, +24 model elements | 4.25 → 6.0 (16 textures) |
| 3 Armor scholar/archmage | icons + atlases + `_3d` models (24 files) | 24/24, +18 model elements | 4.5 → 6.1 (16 textures) |
| 4 Wands A | wooden, reinforced, runic, astral, blaze (+models) | 5/5 PNG, 5/5 models, +10 elements | 5.4 → 6.7 |
| 5 Wands B | glacier, luminous, mountain, storm, void (+models) | 5/5 PNG, 5/5 models, +20 elements | 4.0 → 6.8 |
| 6 Jewellery + grimoires | 112 jewellery icons, 8 grimoires (+models) | 120/120 PNG, 8/8 models, +8 elements | jewellery samples 4.4 → 6.6; grimoires 5.0 → 7.0 |
| **Total** | **220 files** | **170/170 PNGs changed, 34 models gained elements (80 new elements)** | **≈4.4 → ≈6.5 weighted over 170 textures** (jewellery before-score is sample-based) |

What was added, by asset type (vanilla-armor comparison points):

- **Worn layers:** per-face tonal steps (lit front vs darker sides/back),
  hatband + front gem/buckle, collar/V-neck, centre placket with buttons,
  waist belt + buckle, sleeve cuffs, robe hem trim, fold-shadow clusters;
  leggings waistband, side seam/stripe, knee highlight, cuff bands.
  Tier progression kept: archmage brightest/most gold trim, apprentice simplest.
- **Armor icons/atlases/_3d models:** icon detail (bands, buckles, gems,
  plackets, folds, toe caps, soles, straps); atlas trim/stitch/panel detail
  painted into model-sampled regions; seated model additions (gem bosses,
  chest plate, thigh pockets, knee gems, cuff bosses).
- **Wands:** wood grain/knots and cord wraps (wooden), riveted steel bands
  (reinforced), carved rune strokes (runic), star/moon motifs (astral),
  ember bands (blaze, static pixels only), frost collars and crystal facets
  (glacier), sun/gold facets (luminous), bronze/stone bands (mountain),
  lightning strokes (storm), violet facet expansion from a 6-colour source
  (void); +2–4 seated model elements per wand (bands, rings, prongs, bosses).
- **Jewellery/grimoires:** slot-templated facet/link/chain shading per
  family palette (ring band arcs + gem facets, bracelet link segments,
  necklace/pendant chain + bail + drop facets); grimoire cover panels,
  corner brackets, emblem facets, spine/page detail, +1 `gem_boss` element
  per grimoire (leather: `strap_stud`).

## C. Critical issue found (pre-existing, not fixed here)

**`texture_size` / UV mismatch in all 8 armor `_3d` models** (found by
batch 2, confirmed against backup in this session): models declare
`texture_size` = file size ([32,32] hat/leggings/boots, [64,64] robe) but
UVs span only 0–16. Under vanilla semantics only the top-left corner of
each atlas is sampled (robe: 70/1688 opaque px sampled directly). The
atlas layouts (brim circle, gem shapes, cuff patches) look painted for the
*scaled* mapping (UV × file/16), under which faces sample 323–878 px.
Batch 2 painted its atlas detail under **both** mappings; batch 3 painted
the directly-sampled quadrant only. Because the original atlas patches are
flat colours, both interpretations render recognisably — which is why this
shipped unnoticed — but fine detail behaves differently under each.

Not changed here: rewriting `texture_size` to [16,16] (or rescaling all
UVs) remaps every existing face and cannot be validated without a client.
**Controller/user decision needed after an in-game A/B look** (steps in E).
This is documented, not silently "fixed".

## D. Consistency notes and remaining weaknesses

- Batch 5 repainted ~85% of wand pixels/frame (wholesale), vs batch 4's
  ~19–31% of frame 0. Batch 5's flat-atlas stripes may read softer per-face
  in-game; both passed the static-mask invariant, and the backup makes
  batch 5 trivially reversible per-wand if the look is rejected.
- `blaze_pendant` and `titan_pendant` remain 5.5/10 (batch 6): their metal
  ramp merged into the gem ramp, leaving no distinct bail/collar metal steps.
- Glacier/void grimoire emblem facet gain is smaller (single-colour source
  emblems had little ramp to facet from).
- Batch 2 intentionally skipped boots toe/heel and robe sleeve bosses
  (rotated/global-bound faces would float or exceed model bounds).
- Batches 2 vs 3 differ in atlas painting strategy (both-mappings vs
  sampled-quadrant) — a consequence of issue C; unify once C is decided.
- Leggings waistband detail will be partly occluded by the wider robe
  chestplate when a full set is worn (batch 1 note).

## E. Verification

Central pass (this session, all 220 manifest files vs backup, scripted):

- PNGs: **170/170 changed, 0 alpha diffs, 0 dimension/mode diffs**,
  81,074 changed pixels total (wand frames counted ×12).
- JSONs: 50 files, **34 changed (only by appended elements), 0 invalid,
  0 existing-element/key diffs**; 80 new elements total
  (batch2 24 + batch3 18 + batch4 10 + batch5 20 + batch6 8).
- Wand overlay check: 0 changed pixels in the frame-varying set (both batches).
- Spot-checked visually in this session: archmage worn layer, void/glacier
  wand atlases, frost ring, blaze grimoire — silhouettes intact, detail reads.

**In-game appearance is unverified** — no test server or client screenshots
in this environment. Manual check:

1. Enable `Alkatraz-Modern` in a test client. Equip each full armor set
   (apprentice/enchanter/scholar/archmage): check hatband/collar/belt/hem
   alignment on the player model, robe over leggings, and that `_3d`
   robe/hat/boots/leggings in inventory/hand look like the intended pieces
   (this is also the A/B test for issue C — if large atlas regions appear
   stretched or wrong-coloured, `texture_size` needs the [16,16] fix).
2. Hold all 10 wands in first/third person: added bands/prongs/bosses sit
   on the shaft (no floating/z-fighting); blaze wand glow still animates.
3. Inventory-check a sample of jewellery per slot type (ring facets,
   bracelet links, pendant bail) and all 8 grimoires (front-cover gem boss
   seating, no z-fighting on the cover).
4. Compare against the pre-rework pack (backup path in A) if judging
   whether batch 5's wholesale wand repaint is an improvement.

## F. Final verdict

The equipment set now has vanilla-comparable internal detail: multi-step
shading, trim/belt/collar/cuff systems on worn layers, faceted gems and
link/chain segmentation on jewellery, identity motifs (runes, lightning,
frost, ember) on wands, and 80 new seated model elements — at an average
texture-review score of ~6.5/10 (up from ~4.4), with alpha/model invariants
verified programmatically. The ceiling is set by issue C (the pre-existing
`texture_size` question, which decides how much atlas detail actually
renders on `_3d` armor) and by the lack of in-game verification. Next steps,
in order: (1) in-game check per section E; (2) decide issue C; (3) optional
batch-5 wand softening and the two 5.5/10 pendants. Nothing was committed.
