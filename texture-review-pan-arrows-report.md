# Texture review — research pan arrows (revamp report)

Scope: the 8 research-graph pan arrow textures in
`resource-packs/Alkatraz-Modern/assets/alkatraz/textures/item/` —
`research_pan_arrow_{up_left,up,up_right,left,right,down_left,down,down_right}.png`
(CMD 6201–6208, used by `ResearchGraphMenu.drawNavigationArrows()`).

The `texture-review` command is read-only by design; this revamp was done
under an explicit user override, following the node-rework precedent
(`texture-review-node-rework-report.md`): backup outside the repo first,
single writer, pixel-identical guarantees verified by script, nothing
committed.

## A. Method and invariants kept

- Phase 0 measured audit of the originals (pixel dumps + enlarged contact
  sheet) before any edit.
- Originals backed up to `%TEMP%\opencode\pan-arrow-backup\` (8 PNGs +
  `manifest.json` with sha256/bytes per file) before editing. Restore =
  copy those files back over the live textures.
- Kept pixel-identical: 16×16 RGBA size, alpha mask (252 opaque, 4
  transparent corners), frame (outer `#0F0820` border, `#7D5CC0` rows),
  palette, filenames, models, CMD wiring. Only glyph-zone pixels
  (x2–13 / y2–13) were repainted.
- One cardinal template and one diagonal template; the other six files are
  exact rotations/reflections of the bases (verified full-pixel, see F).
- Shading is object-attached (bases shaded once, colour transformed with
  silhouette) — matching pack precedent `gui_next_page`/`gui_prev_page`,
  which are exact colour mirrors. This is a deliberate divergence from the
  spec's original "global top-left light after rotation" wording: global
  light blew `up_left` out to cream and made `down_right` muddy in
  prototypes. The spec
  (`docs/superpowers/specs/2026-12-09-research-pan-arrows-design.md`) has
  been amended to say so.

## B. Critical issues found and fixed

1. **Flooded interiors** — `up_left` and `down_right` had the whole
   interior filled with shadow gold `#B8691F` (87px / 91px), so the
   diagonal shaft drawn in the same colour was invisible. Both scored
   2/10.
2. **Disconnected head** — `down_left` head was in two pieces: an isolated
   highlight pixel at local (3,5) separated from the shaft by a 3px gap.
3. **Detached shadow chunk** — `up_right` had a stray `#B8691F` block at
   global (10–12, 8) that read as a hammer head.
4. **Direction drift** — none of the 8 originals was an exact
   rotation/reflection of another (44–136px colour differences). Each was
   drawn independently, so sizes and shading wandered per direction.
5. **Squat cardinal heads** — `up`/`down` heads were 10 wide × 4 tall and
   read as a T/hammer; `left`/`right` lower heads were filled with cyclic
   near-black `#2A1608` and vanished against the interior. `down`'s glyph
   stopped 1px short of the zone bottom.

## C. Per-texture scores (before → after)

| Texture | Before | After | Changed px vs backup |
|---|---|---|---|
| up_left | 2/10 | 8/10 | 122 |
| up | 6/10 | 8/10 | 60 |
| up_right | 4/10 | 8/10 | 76 |
| left | 6/10 | 8/10 | 56 |
| right | 6/10 | 8/10 | 53 |
| down_left | 4/10 | 8/10 | 73 |
| down | 6/10 | 8/10 | 52 |
| down_right | 2/10 | 8/10 | 132 |
| **Set average** | **4.5/10** | **8.0/10** | |

Honest ceiling notes (why not 9–10): diagonal heads use a corner-bar
language while cardinal heads are triangular — consistent within each
family, but the families differ; the diagonal head/shaft inner notch is a
1px dark shadow pixel that reads as a deliberate notch at GUI scale but is
visible at 8× zoom; cardinal shaft tail ends in a dark outline row.

## D. Consistency

- Cardinal glyph: 64px, symmetric about the centre axis, 6-row head
  (10 wide at base) + 4px shaft. All four directions are exact transforms
  of one another, full-pixel including colour.
- Diagonal glyph: 55px, corner head + 4px diagonal shaft band, stepped
  tail cap. All four corners are exact transforms of one another.
- Same bounding box (full glyph zone) and same 4 glyph colours in every
  file; no colour doubles as background anywhere.

## E. Remaining priorities

- None blocking. Optional polish only: unify diagonal head language with
  the triangular cardinal heads, or soften the 1px notch. Both are taste
  calls at 16×16 and were left alone.

## F. Verification

Scripted checks (`pan_verify.py`, run before cleanup; output captured):
78 assertions, **ALL PASS**. Per file: 16×16 RGBA; alpha pixel-identical
to backup; frame pixels identical outside the glyph zone; ≤8 colours;
glyph is one 4-connected component (64px cardinals / 55px diagonals);
no isolated pixels; no singleton colours; glyph colours exclude the
interior colour. Plus six full-pixel transform equalities
(right=rot90(up), left=rot270(up), down=rot180(up),
up_left=flipH(up_right), down_right=flipV(up_right),
down_left=rot180(up_right)).

Pre-redraw red state: exactly those 6 transform checks failed on the
originals (per-file checks passed spuriously because the flood colour
counted as glyph) — confirming the drift finding in B4.

In-game appearance: **unverified** — no test server or screenshots in this
environment. Manual check: load the `Alkatraz-Modern` pack, open the
research GUI, pan the node graph to each edge and corner, and confirm all
8 arrows point the right way and read clearly at GUI scale.

Housekeeping: temporary prototype/dump scripts and sheets under
`%TEMP%\opencode\pan_*` were deleted after verification; the backup
directory (originals + `manifest.json`) was kept. No Java, YAML, model,
lang or CMD changes were made (PNG-only change; pack directory is
git-ignored, so the textures themselves are not tracked by git). One
net-result line added to `changelog/1_0_0.md` under "Resource pack".
Nothing committed.
