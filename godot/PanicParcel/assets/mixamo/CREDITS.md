# Mixamo Character — Credits & License

Downloaded: **2026-12-11** from Mixamo (Adobe), using the user's own
Google/Adobe account with his explicit permission.

## Source files (kept outside the repo, in browser downloads)

- Character: **"Remy"** (casual young male, t-shirt/shorts/sneakers),
  FBX with skin, T-pose, 28,338,736 bytes
- Animations (FBX, without skin, 30 fps): Idle, Walking (in place),
  Running (in place), Jump, Falling, Stumble Backwards, Waving,
  Cheering, Sitting Idle

## Processing (`tools/merge_remy.py`, Blender headless)

Merged into one optimized `remy_courier.glb` (5,132,328 bytes):

- Height normalized 3.78 m → 1.80 m
- Textures downscaled (diffuse ≤512 JPEG, normal/opacity ≤256),
  gloss/specular maps dropped
- Actions renamed: `idle`, `walk`, `run`, `jump`, `fall`, `slip`,
  `wave`, `cheer`, `sit`

## License

Adobe Mixamo content is licensed for use in personal and commercial
projects, including games, royalty-free; the raw assets themselves may
not be redistributed as standalone stock. The character/animations are
embedded in this game as part of the product, per Mixamo terms:
https://helpx.adobe.com/creative-cloud/faq/mixamo-faq.html
