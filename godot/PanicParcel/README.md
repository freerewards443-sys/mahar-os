# Panic Parcel — Godot 4 Edition (Mahar Games)

3D delivery simulator rebuilt in **Godot 4.7**, the same way the reference
video creator built it: a real rigged 3D courier character with movement
animations, and the whole city as **one imported `city.glb` model**.

## Gameplay
- Depot se parcel uthao (**E** / USE button), receipt dekho (**F**)
- Sahi naam + house number wala ghar dhoondo (naam repeat hote hain!)
- Doorbell bajao (**E**) — customer bahar aayega, delivery successful
- **3:00 timer** — time khatam = city blast 💥
- Ghalat ghar = −Rs 20, −5 second. Banana peel se bachna 🍌
- Sprint + stamina (Shift), jump (Space), camera drag se ghumao

## Paisay + Shopping 🛒
Har delivery par Rs milte hain (distance + time bonus). SHOP button (B):
- 🛵 Scooter Rs 1,800 — rideable, engine sound + horn (H)
- 🚲 Bicycle Rs 700 — rideable, bell
- 👟 Running Shoes Rs 400 — +25% sprint
- 🎒 Big Backpack Rs 600 — +30s timer
- 🧭 GPS Rs 900 — arrow + distance
- ⚡ Energy Drink Rs 100 — Q dabao, full stamina + boost
- 🧢 Caps Rs 200 — blue / green / purple

Wallet, items aur best score save rehte hain (`user://`).

## Voice + Sounds
Voice lines (DisplayServer TTS, V se on/off): "Parcel mil gaya!",
"Shukriya! Delivery successful!", "Wrong house!" waghera.
Saare sounds synthesized WAV hain (`tools/gen_sounds.py`) — doorbell,
cash, horn, engine, success, blast, birds.

## Assets / Credits
- **Courier (v3.1):** Mixamo character **"Remy"** + Mixamo animations
  (idle, walk, run, jump, fall, slip = Stumble Backwards, wave, cheer,
  sit), merged/optimized into `assets/mixamo/remy_courier.glb` via
  Blender (`tools/merge_remy.py`). Details: `assets/mixamo/CREDITS.md`
- **NPCs/pedestrians:** Kenney "Mini Characters" 2.0 — CC0
  (https://kenney.nl/assets/mini-characters).
  License file + details: `assets/characters/CREDITS.md`
- **Parcel box:** Kenney "Furniture Kit" cardboardBoxClosed — CC0.
- **Traffic cars:** Kenney "Car Kit" sedan/taxi/hatchback — CC0.
  License files in `assets/kenney/`.
- **City:** `assets/city.glb` — hum ne khud generate kiya
  (`tools/gen_city.py`), 64 ghar, areas 32-A/B/C/D, masjid, dukaanain,
  roads, trees, cars. House data: `assets/houses.json`
- Koi asset video creator se copy nahi kiya gaya.

Asset paths `scripts/main.gd` ke top par constants hain — character/city
GLB swap karna ho to sirf file badlo (clip names keyword se map hote hain,
Mixamo/Kenney/KayKit sab chalenge).

## Build / Export
- Editor: Godot 4.7.2, project `godot/PanicParcel/`
- Self-test: `godot --headless --path . -- --selftest`
- Android APK: GitHub Actions workflow
  `.github/workflows/build-panic-parcel-godot-apk.yml`
  (Godot export → Mahar key se sign → release `panic-parcel-android-3`)
- Package `os.mahar.panicparcel`, versionCode 3 / 3.0 — v2 par update hota hai.
