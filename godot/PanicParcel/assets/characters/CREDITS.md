# Character Assets — Credits & License

Downloaded: **2026-12-11**

## Source

- **Pack:** Mini Characters (2.0)
- **Author:** Kenney (www.kenney.nl)
- **Pack page:** https://kenney.nl/assets/mini-characters
  (page shows "CC0 License", "40 assets", "Animated"; last update 2.0, November 7, 2026)
- **Direct archive downloaded:**
  https://kenney.nl/media/pages/assets/mini-characters/bfc7e272b4-1774770718/kenney_mini-characters.zip
  (3.9 MB; SHA-256 `add348e98ab9e23d9973c4740ef2c5cceb229c742106aca2d56b30a8f1241bb7`)
- Files below are the unmodified GLB files from `Models/GLB format/` inside that
  archive, plus the shared texture they reference. No other project files were changed.

## License

**Creative Commons Zero (CC0 1.0)** — free for personal, educational and commercial
use; **attribution is not required** (crediting Kenney is appreciated).

License text exactly as shipped in the archive's `License.txt` (copied alongside as
`Kenney-Mini-Characters-License.txt`):

> Mini Characters (2.0)
> Created/distributed by Kenney (www.kenney.nl)
> Creation date: 07-11-2026 11:14
>
> License: (Creative Commons Zero, CC0)
> http://creativecommons.org/publicdomain/zero/1.0/
>
> You can use this content for personal, educational, and commercial purposes.
>
> Support by crediting 'Kenney' or 'www.kenney.nl' (this is not a requirement)

## Files delivered

| File | Suggested role | Size (bytes) | SHA-256 |
|---|---|---:|---|
| `character-worker.glb` | Courier / player | 260,236 | `c8e0cd7a98737f33f0a6a6c9f2575054baff3b443925b57f0451ba3268128319` |
| `character-male-a.glb` | NPC customer | 245,232 | `c1cba637e1d946822df07385fabf9d1bc55255ce19e0e8f7124d767e03987126` |
| `character-male-f.glb` | NPC customer | 247,520 | `83fa60802557199778ab606e5ee3b2da2140ef35839ac4fb557ef95dbac9c5d4` |
| `character-female-a.glb` | NPC customer | 269,200 | `10e4f70e4279913b4f78134c9eeb699a11091cd4b452ecccf9d2b27b32206320` |
| `character-female-d.glb` | NPC customer | 255,988 | `788767a12ed89cea1c6b2617be1a9b7ddd999e9ed283baaac7cddfbe69720ccf` |
| `Textures/colormap.png` | Shared texture (required, see below) | 10,852 | `3aba07b39c13e9fa9a02cba6246fdd9d711bb15702e00e10ad84595b25452f95` |

Total: ~1.29 MB.

## Verified contents (pygltflib, 2026-12-11)

Every GLB above is structurally identical:

- 2 meshes (`body-mesh`, `head-mesh`), 10 nodes, 1 material
- 2 skins, 7 joints each; joint/bone nodes: `root`, `leg-left`, `leg-right`,
  `torso`, `arm-left`, `arm-right`, `head` (simple rig — no fingers, no spine chain)
- **32 embedded animation clips, identical names/durations in all 5 files:**

| Clip | Duration | Clip | Duration |
|---|---:|---|---:|
| `static` | 0.100 s | `holding-both-shoot` | 0.200 s |
| `idle` | 1.333 s | `attack-melee-right` | 0.417 s |
| `walk` | 0.667 s | `attack-melee-left` | 0.417 s |
| `sprint` | 0.500 s | `attack-kick-right` | 0.533 s |
| `jump` | 0.500 s | `attack-kick-left` | 0.533 s |
| `fall` | 0.333 s | `interact-right` | 0.667 s |
| `crouch` | 0.167 s | `interact-left` | 0.667 s |
| `sit` | 0.167 s | `wheelchair-sit` | 0.167 s |
| `drive` | 0.167 s | `wheelchair-look-left` | 0.333 s |
| `die` | 0.333 s | `wheelchair-look-right` | 0.333 s |
| `pick-up` | 0.333 s | `wheelchair-move-forward` | 0.500 s |
| `emote-yes` | 0.667 s | `wheelchair-move-back` | 0.500 s |
| `emote-no` | 0.667 s | `wheelchair-move-left` | 0.500 s |
| `holding-right` | 0.167 s | `wheelchair-move-right` | 0.500 s |
| `holding-left` | 0.167 s | | |
| `holding-both` | 0.167 s | | |
| `holding-right-shoot` | 0.200 s | | |
| `holding-left-shoot` | 0.200 s | | |

Required clips are all present: `idle`, `walk`, `sprint` (= run), `jump`, plus
bonus `fall` and `sit`. There is **no wave/cheer clip** — use `emote-yes` or
`interact-right` for a customer greeting/thank-you. `holding-both` suits carrying
a parcel; `pick-up` suits collecting one; `drive` suits riding the scooter.

## Integration notes / caveats

- **Texture is external:** each GLB references `Textures/colormap.png` by relative
  path. Keep the `Textures/` folder next to the GLBs or Godot will import them
  untextured. All 5 characters share the one texture.
- **Scale:** these are "mini"/chibi proportions. Bind-pose heights (position
  accessor bounds): worker 0.824 m, female-a/d 0.776 m, male-a/f 0.671 m. Scale
  the instance ~2.0–2.4× to stand ~1.6–1.7 m tall in a real-scale city, and use
  the same factor for all characters so relative heights stay consistent
  (e.g. ×2.2 → worker ≈1.81 m incl. hat, female ≈1.71 m, male ≈1.48 m).
- **In-place animation, no root motion:** `walk`/`sprint` only bob the `root`
  node vertically (walk +0.05 m, sprint +0.20 m max); there is no horizontal
  root translation, and `jump` has no root translation at all. Move the
  CharacterBody3D in code and play the clips on top.
- **Looping:** glTF carries no loop flags — set loop mode in Godot for
  `idle`/`walk`/`sprint` (and `fall` if held).
- **Short clips:** `sit`/`crouch`/`drive`/`holding-*` are 0.167 s pose clips,
  not looping cycles; hold/loop the final pose as needed.
- **Facing:** not verified visually — check in Godot whether the model faces
  -Z after import and rotate the mesh child 180° on Y if it runs backwards.
- Bind pose is arms-out; the `static` clip (0.100 s) is the neutral pose if a
  T-pose flash appears before the first real clip plays.
