# Texture review — spell icon rework (68 icons)

Complete redraw of all 68 spell item icons in
`resource-packs/Alkatraz-Modern/assets/alkatraz/textures/item/spell_*.png`,
run with the `/texture-review` command (`.opencode/commands/texture-review.md`)
as an editing pass under the same override precedent as the node, equipment,
rune and pan-arrow reworks: backup first, disjoint parallel batches, scripted
central verification, one consolidated report, one changelog line.

## Design decision (approved before dispatch)

1. **Detail density: rich clustered detail.** 8-14 colours per file,
   multi-step ramps, clustered >=2px texture/dither breaking every flat field.
   Adjacent pixels often differ by a ramp step, but as deliberate clusters —
   not literal random per-pixel noise, which would fail the texture-review
   rubric (2px cluster minimum, detail must read at 1:1).
2. **Composition: subject icons, full canvas.** Each icon is a recognisable
   subject silhouette filling most of the 16px canvas on a transparent
   background, distinct from its siblings — replacing the old generic
   NW-SE swoosh/blob reused across spells in different palettes.

Shared spec for every batch: 16x16 RGBA; alpha only {0,255}; 8-14 opaque
colours; no colour used once (>=2px, >=3px preferred); no near-duplicate
colour pairs (RGB distance <20); no isolated opaque pixels; no detached
floating clusters except documented >=2px motif clusters (spray, trails,
ripples, comets); top-left light (highlight upper-left/core, deepest shadow
bottom-right); palette derived from each file's own original ramp expanded
with spaced steps, keeping hue identity; hard edges only — no gradient, AA,
blur or resampling; clustered >=2px texture following the form.

Scope is exactly the 68 `spell_*.png` icons. The 8 research-node variants
(`item/node/spell_resonance_*`, `item/node/spell_synthesis_*`) were excluded;
they belong to the earlier node rework. No Java, YAML, model, CMD wiring or
manifest was touched.

## Method

- **Backup (before any edit):** all 68 originals plus a sha256/bytes manifest
  and the before-scores at
  `C:\Users\adamq\AppData\Local\Temp\opencode\spell-backup-68\`
  (`manifest.json`, `before-scores.json`). Restore = copy the PNGs back over
  the pack folder.
- **Phase 0 audit:** all 68 were 16x16 RGBA, alpha {0,255}, averaging
  106.2 opaque px and 4.50 colours per file, mostly the same diagonal
  swoosh shape re-paletted. `spell_earthen_wall` was an anomalous full-bleed
  brick pattern (256 opaque px, no transparency). Before-scores (from
  `texture-improvement-plan.md` appendix): average 6.19/10 — 1x REDRAW (4),
  12x REWORK (5), 32x FIX (6), 21x POLISH (7), 3x KEEP (8).
- **7 parallel batches**, disjoint themed file sets, each batch redrawing its
  PNGs in place via Pillow pixel-map scripts, viewing 8x checkerboard and 1x
  renders, self-checking the invariants above, and writing a batch report to
  `%TEMP%\opencode\spell-batchN-report.md` (kept; contains the per-file
  motif/score/exception rows).
- **Central pass (this session):** independent scripted verification of all
  68 live files against the backup manifest, 8x NEAREST contact sheets on
  checkerboard and near-black backgrounds, and a sibling-discrimination
  review. No main-session pixel fixes were needed (see below).

## Batch outcomes

Scores are the batches' own texture-review scores; overall averages below
are recomputed centrally from the per-file rows in the batch reports.

| Batch | Theme | Files | Before | After | Weakest file |
|---|---|---|---|---|---|
| 1 | Air | 9 | 6.1 | 7.8 | `spell_skyhook` 7 (pale chain links) |
| 2 | Water | 9 | 5.8 | 7.3* | `spell_undertow_veil` 7 (fringe strands) |
| 3 | Earth/Stone | 10 | 6.2 | 6.9 | `spell_earth_throw` 6, `spell_chronicle_anchor` 6 |
| 4 | Fire/Light | 9 | 6.3 | 7.9 | `spell_dragons_wake` 7, `spell_phoenix_reprieve` 7 |
| 5 | Heal/Buff | 10 | 6.0 | 7.0 | `spell_buff` 6.5, `spell_dispel` 6.5 |
| 6 | Dark/Soul | 10 | 6.7 | 7.3 | `spell_soul_reclamation` 7 |
| 7 | Arcane | 11 | 6.2 | 7.0 | `spell_foldstep` 6 |
| **Total** | | **68** | **6.19** | **7.29** | |

\* Batch 2's report header states 7.2; its per-file rows sum to 66/9 = 7.33.
The row-derived value is used here.

Notable per-batch points (full detail in the batch reports):

- **Batch 4** produced the only 9/10 (`spell_light_bolt`) and confirmed
  orb/blast/wall/volley/bolt discrimination at 1x and 8x.
- **Batch 5:** `spell_covenant_of_the_first_dawn` deliberately traded its
  8/10 abstract shape for an explicit temple-gate motif (7/10) per the
  subject-icon direction; the ring can read mouth-like — a second-pass
  candidate, accepted as-is.
- **Batch 3:** `spell_earthen_wall` converted from full-bleed block texture
  to a transparent brick-course wall-segment icon (256 -> 174 opaque px).
- **Batch 7:** `spell_empyrean_passage` and `spell_runic_survey` were each
  reworked once by the batch after render review before being accepted.
- Documented motif exceptions carried over: thin-subject opaque counts where
  the subject is inherently linear (`spell_skyhook` 82px,
  `spell_magic_missile` 85px, `spell_earth_throw` 96px, `spell_light_bolt`
  99px); dense full-canvas scenes (`spell_fire_wall` 192px,
  `spell_tempest_road` 189px); a few colours used at exactly 2px where a
  2px white core is the motif (heal family, Batch 5).

## Consistency pass (central contact-sheet review)

All 68 icons were viewed at 8x on checkerboard and near-black backgrounds.
Every icon reads as its subject and no file is broken or garbled; the
dark/purple ramps still separate on the near-black sheet. Sibling pairs
checked and confirmed distinct at a glance:

- `heal` (bold cross) vs `lesser_heal` (small pale cross on a sprout stem)
- `fireball` (orb + tail) vs `fire_blast` (radial explosion) vs `fire_wall`
  (tongue wall) vs `flaming_volley` (three comets) vs `light_bolt` (bolt)
- `earth_throw` (boulder) vs `earth_spike` (spike) vs `earthen_wall` (brick wall)
- `empyrean_passage` (gold arch) vs `world_gate` (stone arch with swirl)
- `detect` (closed almond eye, no iris) vs `eye_of_the_firmament` (iris ring + dome)
- `water_pulse` (concentric rings) vs `water_sphere` (orb) vs `whirlpool` (spiral)
- `barrier` (solid gold dome) vs `wind_barrier` (airy arc ribs)

**Main-session fixes: none.** Nothing met the bar for a central edit. The
known second-pass candidates, left as documented rather than churned, are:
`spell_earth_throw` (6, blobby boulder at 1:1), `spell_foldstep` (6, crossing
merges into a dark mass at 1:1), `spell_chronicle_anchor` (6, rune marks
subtle), `spell_buff` (6.5, thin chevron arms, empty bottom quarter),
`spell_dispel` (6.5, sparse diagonal arcs), `spell_skyhook` (7, chain links
read pawn-like at 1:1), plus batch-flagged merges in `dragons_wake`,
`phoenix_reprieve`, `sanctuary_bloom`, `summon_zombies`, `emberforge` and
`soul_reclamation`, and the pale-ramp low contrast of the air set on light
inventory backgrounds.

## Verification (central scripted check, actual output)

Independent re-measure of all 68 live PNGs against the backup manifest
(size, alpha set, colour count, singleton colours, minimum pairwise RGB
distance, isolated pixels, 4-connectivity components, changed-vs-backup):

```
files=68 changed=68
before avg score=6.19 (n=68)
colours before avg=4.50 after avg=9.31 range 8-13
opaque before avg=106.2 after avg=131.2 range 82-192
components>1: [('spell_flaming_volley', 3), ('spell_geyser', 9), ('spell_riptide_convoy', 5), ('spell_swift', 2), ('spell_water_pulse', 3), ('spell_wayfarers_call', 5)]
min RGB dist overall: 25.3
ISSUES: 6
  spell_flaming_volley.png ['COMPONENTS 3']
  spell_geyser.png ['COMPONENTS 9']
  spell_riptide_convoy.png ['COMPONENTS 5']
  spell_swift.png ['COMPONENTS 2']
  spell_water_pulse.png ['COMPONENTS 3']
  spell_wayfarers_call.png ['COMPONENTS 5']
```

All six component flags are the documented motif exceptions, verified on the
contact sheets: three comets (volley), spray-droplet arcs (geyser, convoy),
speed-streak cluster (swift), concentric rings (pulse), ripple arcs
(wayfarers_call). Zero isolated pixels anywhere confirms every detached
cluster is >=2px. There are no other issues: every file is 16x16 RGBA with
alpha {0,255}, 8-13 colours, no singleton colour, and no near-duplicate pair
(overall minimum RGB distance 25.3, above the <20 threshold).

**No Maven build was run:** this is a PNG-only change inside the git-ignored
`resource-packs/` folder; no Java, YAML, model or manifest file was affected,
so there is no compile surface to verify. Nothing has been committed.

## Not verified in-game (manual steps)

There is no automated test server, so in-client appearance is unverified.
To check: enable the `Alkatraz-Modern` pack, obtain spell items through the
normal give/crafting path, and confirm at 1:1 in inventory/hotbar that
(a) each icon reads as its subject, (b) the sibling pairs above are
distinguishable, (c) `earthen_wall` now renders as a transparent icon rather
than a full-bleed tile, and (d) the pale air ramps (`skyhook`,
`wind_barrier`) and the weakest files listed above still read on both light
and dark GUI themes.

## Final verdict

Complete: all 68 spell icons redrawn as full-canvas subject icons with
8-13 colours (was 4-5), average texture-review score 6.19 -> 7.29, every
hard invariant passing centrally. Originals are backed up outside the repo
at `%TEMP%\opencode\spell-backup-68\`; per-file rows are in
`%TEMP%\opencode\spell-batch1-report.md` ... `spell-batch7-report.md`.
Remaining risk is thumbnail-scale readability of the handful of 6-6.5/10
icons above, which are documented second-pass candidates, not blockers.
