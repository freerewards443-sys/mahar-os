extends Node3D
## Panic Parcel - Godot 4 rebuild (Mahar Games)
## Third-person 3D delivery game: real rigged character + single city.glb model,
## earnings wallet, shopping (rideable scooter!), voice lines, living city.
## Asset paths are constants so character/city GLB can be swapped
## (e.g. Mixamo/Sketchfab downloads) without touching gameplay code.

const CITY_PATH := "res://assets/city.glb"
const HOUSES_PATH := "res://assets/houses.json"
const CHAR_DIR := "res://assets/characters/"
# Courier = real Mixamo character "Remy" + Mixamo animations, merged/optimized
# into one GLB by tools/merge_remy.py (Blender). NPCs/pedestrians stay Kenney.
const COURIER_PATH := "res://assets/mixamo/remy_courier.glb"
const COURIER_FILE := "character-worker.glb" # Kenney fallback / NPC exclusion
const PARCEL_PATH := "res://assets/kenney/furniture/parcel-box.glb"
const CAR_PATHS := ["res://assets/kenney/car-sedan.glb",
	"res://assets/kenney/car-taxi.glb", "res://assets/kenney/car-hatchback.glb"]

const WALK_SPEED := 5.0
const RUN_SPEED := 8.5
const SCOOTER_SPEED := 17.0
const BICYCLE_SPEED := 11.0
const JUMP_VEL := 8.5
const GRAVITY := 22.0
const DELIVERY_TIME := 180.0
# Camera pitch limits: negative = camera above player looking down.
# Max is kept below 0 so the camera can NEVER go under the ground and
# show the underside of the terrain (user-reported bug).
const CAM_PITCH_MIN := -1.02
const CAM_PITCH_MAX := -0.10

var rng := RandomNumberGenerator.new()
var houses: Array = []
var depot_pos := Vector3(0, 0, 26)
var pickup_pos := Vector3(0, 0, 20)
var bounds := 110.0
var roads_x: Array = []
var roads_z: Array = []

# --- game state ---
var state := "menu" # menu, idle, carrying, delivering, gameover
var wallet := 500
var deliveries := 0
var score := 0
var best := 0
var owned := {}
var cap_color := Color(0.85, 0.15, 0.15)
var drinks := 0
var target_house: Dictionary = {}
var timer_left := 0.0
var timer_total := DELIVERY_TIME
var stamina := 100.0
var stamina_locked := false
var boost_left := 0.0
var slip_left := 0.0
var cheer_left := 0.0
var shop_open := false
var paused_game := false
var muted := false
var voice_on := true
var riding := "" # "", "scooter", "bicycle"
var tick_second := -1

# --- nodes ---
var player: CharacterBody3D
var model_root: Node3D
var anim: AnimationPlayer
var clips := {} # semantic name -> clip name
var cam_yaw: Node3D
var cam_pitch: Node3D
var spring: SpringArm3D
var camera: Camera3D
var cam_yaw_angle := 0.0
var cam_pitch_angle := -0.42
var player_facing := 0.0
var parcel_in_hands: Node3D
var cap_mesh: MeshInstance3D
var shoe_meshes: Array = []
var scooter_node: Node3D
var bicycle_node: Node3D
var npc_node: Node3D
var npc_anim: AnimationPlayer
var npc_clips := {}
var npc_state := ""
var npc_timer := 0.0
var bananas: Array = []
var traffic: Array = []
var pedestrians: Array = []
var char_files: Array = []

# --- UI ---
var hud: CanvasLayer
var wallet_label: Label
var timer_label: Label
var objective_label: Label
var prompt_label: Label
var toast_label: Label
var stamina_bar: ProgressBar
var receipt_panel: PanelContainer
var receipt_label: Label
var shop_panel: PanelContainer
var shop_grid: GridContainer
var shop_balance_label: Label
var menu_panel: PanelContainer
var gameover_panel: PanelContainer
var gameover_label: Label
var pause_panel: PanelContainer
var gps_label: Label
var joy_base: Control
var joy_knob: Control
var joy_vector := Vector2.ZERO
var joy_touch_id := -1
var cam_touch_id := -1
var touch_controls: Array = []
var touch_buttons: Array = []
var use_button: Button
var delivery_bag: Node3D
var touch_run := false
var toast_tween: Tween

var sound_players: Array = []
var engine_player: AudioStreamPlayer
var birds_player: AudioStreamPlayer
var sounds := {}

const SHOP_ITEMS := [
	{"id": "scooter", "icon": "🛵", "name": "Scooter", "price": 1800, "desc": "Super fast! Parked at depot. E to ride, H horn."},
	{"id": "bicycle", "icon": "🚲", "name": "Bicycle", "price": 700, "desc": "Faster than running, cute bell. E to ride."},
	{"id": "shoes", "icon": "👟", "name": "Running Shoes", "price": 400, "desc": "+25% sprint speed, stamina drains slower."},
	{"id": "backpack", "icon": "🎒", "name": "Big Backpack", "price": 600, "desc": "+30 seconds on every delivery timer."},
	{"id": "gps", "icon": "🧭", "name": "GPS Navigator", "price": 900, "desc": "Arrow + distance guide to target house."},
	{"id": "drink", "icon": "⚡", "name": "Energy Drink", "price": 100, "desc": "Press Q: full stamina + speed boost 10s."},
	{"id": "cap_blue", "icon": "🧢", "name": "Blue Cap", "price": 200, "desc": "Stylish blue courier cap."},
	{"id": "cap_green", "icon": "🧢", "name": "Green Cap", "price": 200, "desc": "Fresh green courier cap."},
	{"id": "cap_purple", "icon": "🧢", "name": "Purple Cap", "price": 200, "desc": "Royal purple courier cap."},
]

func _ready() -> void:
	rng.randomize()
	_setup_input()
	_load_save()
	_load_sounds()
	_build_world()
	_build_player()
	_build_vehicles()
	_build_traffic_and_peds()
	_build_bananas()
	_build_ui()
	_show_menu()
	if "--selftest" in OS.get_cmdline_user_args():
		await get_tree().create_timer(0.5).timeout
		_run_selftest()
	var args := OS.get_cmdline_user_args()
	if "--screenshot" in args or "--screenshot-menu" in args or "--screenshot-camdown" in args:
		if "--screenshot-menu" in args:
			await get_tree().create_timer(1.2).timeout
			get_viewport().get_texture().get_image().save_png("res://screenshot-menu.png")
			print("SCREENSHOT SAVED menu")
			get_tree().quit()
			return
		_start_game()
		# knob visibly deflected for the shot (visual only, no movement)
		joy_knob.position = Vector2(85, 85) + Vector2(0.55, -0.75) * 62 - Vector2(38, 38)
		if "--screenshot-camdown" in args:
			# try to force camera under ground; clamp must prevent it
			cam_pitch_angle = 0.9
			cam_yaw_angle = PI
			spring.spring_length = 7.5
			parcel_in_hands.visible = true
			await get_tree().create_timer(1.2).timeout
			print("CAMDOWN pitch=", cam_pitch_angle, " cam_y=", camera.global_position.y)
			get_viewport().get_texture().get_image().save_png("res://screenshot-camdown.png")
			print("SCREENSHOT SAVED camdown")
			get_tree().quit()
			return
		player.global_position = Vector3(1.5, 0.2, 38)
		player_facing = PI
		cam_yaw_angle = 0.35
		cam_pitch_angle = -0.38
		spring.spring_length = 7.0
		parcel_in_hands.visible = true
		await get_tree().create_timer(2.0).timeout
		var img := get_viewport().get_texture().get_image()
		img.save_png("res://screenshot-godot.png")
		print("SCREENSHOT SAVED ", img.get_size())
		get_tree().quit()

func _setup_input() -> void:
	var defs := {
		"move_forward": [KEY_W, KEY_UP], "move_back": [KEY_S, KEY_DOWN],
		"move_left": [KEY_A, KEY_LEFT], "move_right": [KEY_D, KEY_RIGHT],
		"sprint": [KEY_SHIFT], "jump": [KEY_SPACE], "interact": [KEY_E],
		"receipt": [KEY_F], "shop": [KEY_B], "horn": [KEY_H],
		"drink": [KEY_Q], "voice": [KEY_V], "mute": [KEY_M],
	}
	for action in defs:
		if not InputMap.has_action(action):
			InputMap.add_action(action)
		for key in defs[action]:
			var ev := InputEventKey.new()
			ev.physical_keycode = key
			InputMap.action_add_event(action, ev)

# ---------------- save ----------------
func _load_save() -> void:
	var cfg := ConfigFile.new()
	if cfg.load("user://panic_parcel_save.cfg") == OK:
		wallet = int(cfg.get_value("game", "wallet", 500))
		best = int(cfg.get_value("game", "best", 0))
		drinks = int(cfg.get_value("game", "drinks", 0))
		for item in SHOP_ITEMS:
			if bool(cfg.get_value("owned", item.id, false)):
				owned[item.id] = true
		var cc: String = cfg.get_value("game", "cap", "")
		if cc != "":
			cap_color = Color.html(cc)

func _save() -> void:
	var cfg := ConfigFile.new()
	cfg.set_value("game", "wallet", wallet)
	cfg.set_value("game", "best", best)
	cfg.set_value("game", "drinks", drinks)
	cfg.set_value("game", "cap", cap_color.to_html())
	for id in owned:
		cfg.set_value("owned", id, true)
	cfg.save("user://panic_parcel_save.cfg")

# ---------------- sounds & voice ----------------
func _load_sounds() -> void:
	for name in ["doorbell", "cash", "horn", "car_horn", "bell", "engine", "success",
			"wrong", "slip", "pickup", "purchase", "blast", "tick", "jump",
			"drink", "shop", "happy", "step", "birds"]:
		var path: String = "res://assets/sounds/" + name + ".wav"
		if ResourceLoader.exists(path):
			sounds[name] = load(path)
	for i in 8:
		var p := AudioStreamPlayer.new()
		add_child(p)
		sound_players.append(p)
	engine_player = AudioStreamPlayer.new()
	add_child(engine_player)
	if sounds.has("engine"):
		var eng: AudioStreamWAV = sounds["engine"].duplicate()
		eng.loop_mode = AudioStreamWAV.LOOP_FORWARD
		eng.loop_begin = 0
		eng.loop_end = 22050
		engine_player.stream = eng
	birds_player = AudioStreamPlayer.new()
	add_child(birds_player)
	if sounds.has("birds"):
		var b: AudioStreamWAV = sounds["birds"].duplicate()
		b.loop_mode = AudioStreamWAV.LOOP_FORWARD
		b.loop_begin = 0
		b.loop_end = 22050 * 4
		birds_player.stream = b
		birds_player.volume_db = -18.0
		birds_player.play()

func play_sound(name: String, vol_db := 0.0, pitch := 1.0) -> void:
	if muted or not sounds.has(name):
		return
	for p in sound_players:
		if not p.playing:
			p.stream = sounds[name]
			p.volume_db = vol_db
			p.pitch_scale = pitch
			p.play()
			return

func speak(text: String, pitch := 1.0, rate := 1.0) -> void:
	if not voice_on or muted:
		return
	if DisplayServer.get_name() == "headless":
		return
	var voices := DisplayServer.tts_get_voices()
	if voices.is_empty():
		return
	var voice_id: String = voices[0].get("id", "")
	DisplayServer.tts_speak(text, voice_id, 80, pitch, rate)

# ---------------- world ----------------
func _build_world() -> void:
	var env := WorldEnvironment.new()
	var e := Environment.new()
	e.background_mode = Environment.BG_SKY
	var sky := Sky.new()
	var mat := ProceduralSkyMaterial.new()
	mat.sky_top_color = Color(0.05, 0.35, 0.85)
	mat.sky_horizon_color = Color(0.55, 0.78, 1.0)
	mat.ground_bottom_color = Color(0.10, 0.32, 0.16)
	mat.ground_horizon_color = Color(0.55, 0.78, 1.0)
	mat.sun_angle_max = 30.0
	sky.sky_material = mat
	e.sky = sky
	e.ambient_light_source = Environment.AMBIENT_SOURCE_SKY
	e.ambient_light_energy = 0.22
	e.background_energy_multiplier = 0.9
	e.tonemap_mode = Environment.TONE_MAPPER_FILMIC
	e.tonemap_exposure = 1.05
	e.adjustment_enabled = true
	e.adjustment_brightness = 1.02
	e.adjustment_contrast = 1.10
	e.adjustment_saturation = 1.22
	e.fog_enabled = true
	e.fog_light_color = Color(0.62, 0.80, 1.0)
	e.fog_density = 0.0009
	env.environment = e
	add_child(env)

	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-52, -35, 0)
	sun.light_color = Color(1.0, 0.92, 0.78)
	sun.light_energy = 1.25
	sun.shadow_enabled = true
	sun.shadow_opacity = 0.72
	sun.directional_shadow_max_distance = 170.0
	sun.directional_shadow_split_1 = 0.12
	sun.directional_shadow_split_2 = 0.35
	add_child(sun)

	# house data
	if FileAccess.file_exists(HOUSES_PATH):
		var parsed = JSON.parse_string(FileAccess.get_file_as_string(HOUSES_PATH))
		if parsed is Dictionary:
			houses = parsed.get("houses", [])
			bounds = float(parsed.get("bounds", 110))
			roads_x = parsed.get("roads_x", [])
			roads_z = parsed.get("roads_z", [])
			var depot: Dictionary = parsed.get("depot", {})
			if depot.has("pos"):
				depot_pos = _v3(depot["pos"])
			if depot.has("pickup"):
				pickup_pos = _v3(depot["pickup"])
			_build_shop_signs(parsed.get("shops", []))
			_build_area_signs(parsed.get("areas", []))

	# THE city: one imported model, like the video's city.glb City node
	if ResourceLoader.exists(CITY_PATH):
		var city_scene: PackedScene = load(CITY_PATH)
		var city := city_scene.instantiate()
		city.name = "City"
		add_child(city)
		_fix_city_materials(city)
	else:
		push_warning("city.glb missing!")

	# Solid ground slab + foundation skirt under the whole city, so no
	# camera angle can ever see under the terrain / into the void.
	var skirt := MeshInstance3D.new()
	var skirt_mesh := BoxMesh.new()
	skirt_mesh.size = Vector3(bounds * 2 + 260, 8, bounds * 2 + 260)
	skirt.mesh = skirt_mesh
	skirt.material_override = _mat(Color(0.13, 0.48, 0.24))
	skirt.position = Vector3(0, -4.05, 0)
	skirt.name = "GroundSkirt"
	add_child(skirt)
	var slab := MeshInstance3D.new()
	var slab_mesh := BoxMesh.new()
	slab_mesh.size = Vector3(bounds * 2 + 10, 1.2, bounds * 2 + 10)
	slab.mesh = slab_mesh
	slab.material_override = _mat(Color(0.42, 0.44, 0.46))
	slab.position = Vector3(0, -0.62, 0)
	slab.name = "CityFoundation"
	add_child(slab)

	# ground collision + house collisions
	var body := StaticBody3D.new()
	body.name = "Collisions"
	add_child(body)
	_add_box_collision(body, Vector3(0, -0.5, 0), Vector3(bounds * 2 + 80, 1, bounds * 2 + 80))
	for h in houses:
		var aabb: Array = h.get("aabb", [])
		if aabb.size() == 4:
			var cx := (float(aabb[0]) + float(aabb[2])) / 2.0
			var cz := (float(aabb[1]) + float(aabb[3])) / 2.0
			var sx := absf(float(aabb[2]) - float(aabb[0]))
			var sz := absf(float(aabb[3]) - float(aabb[1]))
			_add_box_collision(body, Vector3(cx, 3, cz), Vector3(sx, 6, sz))
	# invisible boundary walls
	var b := bounds
	_add_box_collision(body, Vector3(0, 3, -b), Vector3(b * 2, 6, 1))
	_add_box_collision(body, Vector3(0, 3, b), Vector3(b * 2, 6, 1))
	_add_box_collision(body, Vector3(-b, 3, 0), Vector3(1, 6, b * 2))
	_add_box_collision(body, Vector3(b, 3, 0), Vector3(1, 6, b * 2))

	# mosque / shop row / depot collision blocks (from city layout)
	_add_box_collision(body, Vector3(37.2, 4, -38), Vector3(18.5, 8, 18))
	_add_box_collision(body, Vector3(17, 3.5, 27.5), Vector3(9, 7, 38.4))
	_add_box_collision(body, Vector3(0, 3.5, 99), Vector3(22, 7, 16))
	_build_house_signs()
	_build_pickup_marker()

func _fix_city_materials(node: Node) -> void:
	# generated GLB materials may default to metallic=1 -> sky-tinted washout
	if node is MeshInstance3D:
		var mi := node as MeshInstance3D
		if mi.mesh:
			for i in mi.mesh.get_surface_count():
				var m := mi.get_active_material(i)
				if m is StandardMaterial3D:
					var dup: StandardMaterial3D = m.duplicate()
					dup.metallic = 0.0
					dup.roughness = 0.9
					var ac := dup.albedo_color
					dup.albedo_color = Color.from_hsv(ac.h,
						clampf(ac.s * 1.18, 0.0, 1.0), ac.v * 0.97, ac.a)
					mi.set_surface_override_material(i, dup)
	for c in node.get_children():
		_fix_city_materials(c)

func _v3(a: Array) -> Vector3:
	return Vector3(float(a[0]), float(a[1]), float(a[2]))

func _add_box_collision(body: StaticBody3D, pos: Vector3, size: Vector3) -> void:
	var cs := CollisionShape3D.new()
	var shape := BoxShape3D.new()
	shape.size = size
	cs.shape = shape
	cs.position = pos
	body.add_child(cs)

func _make_label(text: String, pos: Vector3, size := 96, color := Color.WHITE,
		bg := Color(0.1, 0.1, 0.15, 0.75), billboard := true) -> Label3D:
	var l := Label3D.new()
	l.text = text
	l.font_size = size
	l.modulate = color
	l.outline_size = 12
	l.outline_modulate = Color(0, 0, 0, 0.85)
	l.position = pos
	l.pixel_size = 0.01
	if billboard:
		l.billboard = BaseMaterial3D.BILLBOARD_ENABLED
	l.no_depth_test = false
	add_child(l)
	return l

func _build_house_signs() -> void:
	for h in houses:
		var door := _v3(h["door"])
		var text := "%s\n#%d  %s" % [h["name"], int(h["number"]), h["area"]]
		_make_label(text, door + Vector3(0, 3.4, 0), 72, Color(1, 0.95, 0.6))

func _build_area_signs(areas: Array) -> void:
	for a in areas:
		var c := _v3(a["center"])
		# sign board posts near area center, offset toward middle of city
		var pos := c * 0.55
		pos.y = 0
		var pole := MeshInstance3D.new()
		var cyl := CylinderMesh.new()
		cyl.top_radius = 0.09; cyl.bottom_radius = 0.09; cyl.height = 4.2
		pole.mesh = cyl
		pole.position = pos + Vector3(0, 2.1, 0)
		pole.material_override = _mat(Color(0.3, 0.3, 0.35))
		add_child(pole)
		_make_label("AREA " + str(a["name"]), pos + Vector3(0, 4.6, 0), 128, Color(1, 0.85, 0.2))

func _build_shop_signs(shops: Array) -> void:
	for s in shops:
		var p := _v3(s["sign"]) if s.has("sign") else _v3(s["pos"]) + Vector3(0, 5.2, 0)
		_make_label(str(s["name"]), p, 110, Color(0.4, 1, 0.9))

var pickup_marker: MeshInstance3D
func _build_pickup_marker() -> void:
	pickup_marker = MeshInstance3D.new()
	var cyl := CylinderMesh.new()
	cyl.top_radius = 1.6; cyl.bottom_radius = 1.6; cyl.height = 0.12
	pickup_marker.mesh = cyl
	var m := _mat(Color(1, 0.75, 0.1, 0.65))
	m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	m.emission_enabled = true
	m.emission = Color(1, 0.6, 0.05)
	pickup_marker.material_override = m
	pickup_marker.position = pickup_pos + Vector3(0, 0.08, 0)
	add_child(pickup_marker)
	_make_label("📦 PARCEL DEPOT", depot_pos + Vector3(0, 7.5, 0), 128, Color(1, 0.8, 0.25))
	# floating parcel at pickup
	var parcel := _make_parcel_mesh(0.55)
	parcel.position = pickup_pos + Vector3(0, 1.1, 0)
	parcel.name = "FloatingParcel"
	add_child(parcel)

func _mat(color: Color) -> StandardMaterial3D:
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.roughness = 0.85
	return m

func _box(parent: Node, pos: Vector3, size: Vector3, color: Color, rot_y := 0.0) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	var mesh := BoxMesh.new()
	mesh.size = size
	mi.mesh = mesh
	mi.material_override = _mat(color)
	mi.position = pos
	mi.rotation.y = rot_y
	parent.add_child(mi)
	return mi

func _make_parcel_mesh(s: float) -> Node3D:
	# Kenney Furniture Kit cardboardBoxClosed (CC0), AABB 0.2125 x 0.281 x 0.2125,
	# origin at a corner -> recenter. Falls back to a procedural box.
	var root := Node3D.new()
	if ResourceLoader.exists(PARCEL_PATH):
		var inst: Node3D = (load(PARCEL_PATH) as PackedScene).instantiate()
		var sc := s / 0.2125
		inst.scale = Vector3.ONE * sc
		inst.position = -Vector3(0.10625, 0.1405, -0.10625) * sc
		# Kenney wood albedo renders near-white under our sun; deepen to cardboard.
		for mi in inst.find_children("*", "MeshInstance3D", true, false):
			(mi as MeshInstance3D).set_surface_override_material(0, _mat(Color(0.70, 0.50, 0.30)))
			if (mi as MeshInstance3D).mesh.get_surface_count() > 1:
				(mi as MeshInstance3D).set_surface_override_material(1, _mat(Color(0.52, 0.36, 0.21)))
		root.add_child(inst)
		return root
	var mi := MeshInstance3D.new()
	var mesh := BoxMesh.new()
	mesh.size = Vector3(s, s * 0.75, s)
	mi.mesh = mesh
	mi.material_override = _mat(Color(0.76, 0.58, 0.35))
	root.add_child(mi)
	_box(root, Vector3(0, s * 0.39, 0), Vector3(s * 1.02, 0.03, s * 0.22), Color(0.9, 0.85, 0.7))
	_box(root, Vector3(0, s * 0.39, 0), Vector3(s * 0.22, 0.03, s * 1.02), Color(0.9, 0.85, 0.7))
	return root

func _make_delivery_bag() -> Node3D:
	# Orange delivery bag with teal flap + white logo stripe + straps.
	# Deliberately a different shape/colour from the cardboard parcel.
	var root := Node3D.new()
	root.name = "DeliveryBag"
	_box(root, Vector3(0, 0, 0), Vector3(0.40, 0.48, 0.24), Color(0.96, 0.48, 0.08))
	_box(root, Vector3(0, 0.20, -0.02), Vector3(0.42, 0.16, 0.27), Color(0.85, 0.35, 0.04)) # flap
	_box(root, Vector3(0, -0.02, -0.135), Vector3(0.30, 0.10, 0.02), Color(0.0, 0.62, 0.62)) # logo stripe
	_box(root, Vector3(0, -0.02, -0.145), Vector3(0.16, 0.045, 0.02), Color(0.85, 0.15, 0.15))
	_box(root, Vector3(0.13, 0.30, 0.05), Vector3(0.07, 0.22, 0.03), Color(0.15, 0.15, 0.18)) # straps
	_box(root, Vector3(-0.13, 0.30, 0.05), Vector3(0.07, 0.22, 0.03), Color(0.15, 0.15, 0.18))
	_box(root, Vector3(0, -0.26, 0), Vector3(0.42, 0.05, 0.26), Color(0.75, 0.32, 0.04)) # base
	return root

# ---------------- character loading (swap-ready) ----------------
func _find_char_files() -> Array:
	var files: Array = []
	var dir := DirAccess.open(CHAR_DIR)
	if dir:
		dir.list_dir_begin()
		var f := dir.get_next()
		while f != "":
			if f.to_lower().ends_with(".glb") or f.to_lower().ends_with(".gltf"):
				files.append(f)
			f = dir.get_next()
	files.sort()
	return files

func _load_character(file: String) -> Node3D:
	var path := CHAR_DIR + file
	if not ResourceLoader.exists(path):
		return null
	var scene: PackedScene = load(path)
	if scene == null:
		return null
	return scene.instantiate()

func _find_anim_player(root: Node) -> AnimationPlayer:
	if root is AnimationPlayer:
		return root
	for c in root.get_children():
		var found := _find_anim_player(c)
		if found:
			return found
	return null

## Map semantic actions to whatever clip names the model ships with
## (Kenney/KayKit/Quaternius/Mixamo all name clips differently).
func _map_clips(ap: AnimationPlayer) -> Dictionary:
	var result := {}
	if ap == null:
		return result
	var names := ap.get_animation_list()
	var wanted := {
		"idle": ["idle", "stand"],
		"walk": ["walk"],
		"run": ["run", "jog", "sprint"],
		"jump": ["jump"],
		"fall": ["fall", "falling"],
		"wave": ["wave", "greet", "emote-yes", "interact"],
		"cheer": ["cheer", "celebrate"],
		"slip": ["slip", "stumble"],
		"sit": ["sit", "sitting", "drive", "driving"],
		"die": ["die", "death", "fall_down", "knock"],
	}
	for semantic in wanted:
		for clip in names:
			var low := clip.to_lower()
			for key in wanted[semantic]:
				if key in low and not result.has(semantic):
					# avoid "run" matching inside other words badly; first match wins
					result[semantic] = clip
	# loop locomotion clips
	for semantic in ["idle", "walk", "run", "sit"]:
		if result.has(semantic):
			ap.get_animation(result[semantic]).loop_mode = Animation.LOOP_LINEAR
	return result

func _play(ap: AnimationPlayer, clip_map: Dictionary, semantic: String, blend := 0.18, speed := 1.0) -> void:
	if ap == null or not clip_map.has(semantic):
		return
	var clip: String = clip_map[semantic]
	if ap.current_animation != clip:
		ap.play(clip, blend, speed)
	else:
		ap.speed_scale = speed

func _find_skeleton(root: Node) -> Skeleton3D:
	if root is Skeleton3D:
		return root
	for c in root.get_children():
		var found := _find_skeleton(c)
		if found:
			return found
	return null

func _bone_attach(model: Node3D, keywords: Array, fallback_pos: Vector3) -> Node3D:
	var skel := _find_skeleton(model)
	if skel:
		for i in skel.get_bone_count():
			var bname := skel.get_bone_name(i).to_lower()
			for k in keywords:
				if k in bname:
					var att := BoneAttachment3D.new()
					att.bone_name = skel.get_bone_name(i)
					skel.add_child(att)
					return att
	var holder := Node3D.new()
	holder.position = fallback_pos
	model.add_child(holder)
	return holder

# ---------------- player ----------------
const MODEL_SCALE := 2.15

func _build_player() -> void:
	char_files = _find_char_files()
	player = CharacterBody3D.new()
	player.name = "Player"
	player.position = pickup_pos + Vector3(0, 0.2, -3)
	add_child(player)
	var cs := CollisionShape3D.new()
	var cap := CapsuleShape3D.new()
	cap.radius = 0.42
	cap.height = 1.7
	cs.shape = cap
	cs.position = Vector3(0, 0.9, 0)
	player.add_child(cs)

	model_root = Node3D.new()
	model_root.name = "Model"
	player.add_child(model_root)
	var model: Node3D = null
	var is_remy := false
	if ResourceLoader.exists(COURIER_PATH):
		model = (load(COURIER_PATH) as PackedScene).instantiate()
		is_remy = model != null
	if model == null and not char_files.is_empty():
		model = _load_character(COURIER_FILE if char_files.has(COURIER_FILE) else char_files[0])
	if model:
		# Remy GLB is normalized to 1.80m tall; Kenney minis need MODEL_SCALE.
		model.scale = Vector3.ONE * (1.0 if is_remy else MODEL_SCALE)
		model_root.add_child(model)
		anim = _find_anim_player(model)
		clips = _map_clips(anim)
		# BoneAttachment inherits the armature node scale (Remy: 0.004757,
		# Kenney: MODEL_SCALE via model root). Compensate with a scaled holder
		# so attachment sizes/offsets below are in real meters.
		var comp := 210.2 if is_remy else 1.0 / MODEL_SCALE
		# red cap on head bone
		var head := _bone_attach(model, ["mixamorig_head", "head"], Vector3(0, 1.62, 0))
		var head_holder := Node3D.new()
		head_holder.scale = Vector3.ONE * comp
		head.add_child(head_holder)
		cap_mesh = MeshInstance3D.new()
		var capm := SphereMesh.new()
		capm.radius = 0.125; capm.height = 0.17
		capm.radial_segments = 20; capm.rings = 10
		cap_mesh.mesh = capm
		cap_mesh.material_override = _mat(cap_color)
		cap_mesh.position = Vector3(0, 0.15, -0.01)
		cap_mesh.scale = Vector3(1, 0.72, 1)
		head_holder.add_child(cap_mesh)
		_box(head_holder, Vector3(0, 0.11, 0.16), Vector3(0.17, 0.018, 0.13), cap_color)
		# Delivery BAG on upper-spine bone: orange/teal bag with flap, clearly
		# NOT a cardboard parcel (user bug: courier looked like he had 2 parcels;
		# the only parcel is the one in his hands while carrying).
		var torso := _bone_attach(model, ["spine2", "chest", "spine", "torso"], Vector3(0, 1.25, -0.2))
		var torso_holder := Node3D.new()
		torso_holder.scale = Vector3.ONE * comp
		torso.add_child(torso_holder)
		delivery_bag = _make_delivery_bag()
		delivery_bag.position = Vector3(0, 0.10, -0.27)
		torso_holder.add_child(delivery_bag)
		# parcel in hands (hidden until carrying)
		parcel_in_hands = _make_parcel_mesh(0.42)
		parcel_in_hands.name = "HandParcel"
		parcel_in_hands.position = Vector3(0, 1.02, 0.42)
		parcel_in_hands.visible = false
		model_root.add_child(parcel_in_hands)
	else:
		push_warning("No character model found!")
		_box(model_root, Vector3(0, 0.9, 0), Vector3(0.6, 1.8, 0.4), Color.ORANGE)

	# camera rig: yaw -> pitch -> spring arm -> camera
	cam_yaw = Node3D.new()
	add_child(cam_yaw)
	cam_pitch = Node3D.new()
	cam_yaw.add_child(cam_pitch)
	spring = SpringArm3D.new()
	spring.spring_length = 6.8
	spring.margin = 0.55
	spring.collision_mask = 1
	cam_pitch.add_child(spring)
	camera = Camera3D.new()
	camera.fov = 62
	camera.near = 0.08
	camera.far = 420.0
	spring.add_child(camera)
	_play(anim, clips, "idle")

func _clamp_camera() -> void:
	cam_pitch_angle = clampf(cam_pitch_angle, CAM_PITCH_MIN, CAM_PITCH_MAX)

func _update_camera(delta: float) -> void:
	_clamp_camera()
	var target := player.global_position + Vector3(0, 1.7, 0)
	cam_yaw.global_position = cam_yaw.global_position.lerp(target, minf(1.0, delta * 14.0))
	cam_yaw.rotation.y = cam_yaw_angle
	cam_pitch.rotation.x = cam_pitch_angle
	# Hard floor: camera itself must always stay above the ground plane.
	if camera and camera.global_position.y < 0.65:
		cam_pitch_angle = clampf(cam_pitch_angle - 0.03, CAM_PITCH_MIN, CAM_PITCH_MAX)
		cam_pitch.rotation.x = cam_pitch_angle

# ---------------- vehicles (procedural Godot meshes) ----------------
func _build_scooter() -> Node3D:
	var root := Node3D.new()
	var body_c := Color(0.95, 0.55, 0.1)
	_box(root, Vector3(0, 0.45, 0.1), Vector3(0.42, 0.35, 1.5), body_c) # floor/body
	_box(root, Vector3(0, 0.78, -0.35), Vector3(0.5, 0.18, 0.85), Color(0.15, 0.13, 0.13)) # seat
	_box(root, Vector3(0, 0.72, 0.78), Vector3(0.46, 0.75, 0.22), body_c) # front shield
	var bar := MeshInstance3D.new()
	var cyl := CylinderMesh.new()
	cyl.top_radius = 0.035; cyl.bottom_radius = 0.035; cyl.height = 0.62
	bar.mesh = cyl
	bar.rotation.z = PI / 2
	bar.position = Vector3(0, 1.18, 0.72)
	bar.material_override = _mat(Color(0.2, 0.2, 0.22))
	root.add_child(bar)
	_box(root, Vector3(0.34, 1.32, 0.72), Vector3(0.16, 0.11, 0.03), Color(0.7, 0.85, 0.95))
	_box(root, Vector3(-0.34, 1.32, 0.72), Vector3(0.16, 0.11, 0.03), Color(0.7, 0.85, 0.95))
	# headlight
	var hl := MeshInstance3D.new()
	var sph := SphereMesh.new()
	sph.radius = 0.11; sph.height = 0.22
	hl.mesh = sph
	var hlm := _mat(Color(1, 0.95, 0.7))
	hlm.emission_enabled = true; hlm.emission = Color(1, 0.9, 0.55)
	hl.material_override = hlm
	hl.position = Vector3(0, 1.02, 0.92)
	root.add_child(hl)
	for wz in [0.78, -0.68]:
		var wheel := MeshInstance3D.new()
		var tor := TorusMesh.new()
		tor.inner_radius = 0.17; tor.outer_radius = 0.30
		wheel.mesh = tor
		wheel.rotation.y = PI / 2
		wheel.position = Vector3(0, 0.30, wz)
		wheel.material_override = _mat(Color(0.08, 0.08, 0.09))
		wheel.name = "Wheel"
		root.add_child(wheel)
	_box(root, Vector3(0, 0.62, -0.85), Vector3(0.55, 0.5, 0.45), Color(0.85, 0.2, 0.15)) # delivery box
	return root

func _build_bicycle() -> Node3D:
	var root := Node3D.new()
	var frame_c := Color(0.15, 0.55, 0.85)
	_box(root, Vector3(0, 0.62, 0.05), Vector3(0.07, 0.07, 1.05), frame_c)
	_box(root, Vector3(0, 0.95, -0.42), Vector3(0.34, 0.09, 0.4), Color(0.2, 0.15, 0.1)) # seat
	var bar := MeshInstance3D.new()
	var cyl := CylinderMesh.new()
	cyl.top_radius = 0.03; cyl.bottom_radius = 0.03; cyl.height = 0.55
	bar.mesh = cyl
	bar.rotation.z = PI / 2
	bar.position = Vector3(0, 1.08, 0.55)
	bar.material_override = _mat(Color(0.25, 0.25, 0.28))
	root.add_child(bar)
	for wz in [0.62, -0.62]:
		var wheel := MeshInstance3D.new()
		var tor := TorusMesh.new()
		tor.inner_radius = 0.30; tor.outer_radius = 0.36
		wheel.mesh = tor
		wheel.rotation.y = PI / 2
		wheel.position = Vector3(0, 0.36, wz)
		wheel.material_override = _mat(Color(0.08, 0.08, 0.09))
		wheel.name = "Wheel"
		root.add_child(wheel)
	_box(root, Vector3(0, 0.78, 0.72), Vector3(0.42, 0.3, 0.3), Color(0.76, 0.58, 0.35)) # basket
	return root

func _build_vehicles() -> void:
	scooter_node = _build_scooter()
	scooter_node.position = pickup_pos + Vector3(3.2, 0, 1.5)
	scooter_node.rotation.y = 0.4
	scooter_node.visible = owned.has("scooter")
	add_child(scooter_node)
	bicycle_node = _build_bicycle()
	bicycle_node.position = pickup_pos + Vector3(-3.2, 0, 1.5)
	bicycle_node.rotation.y = -0.4
	bicycle_node.visible = owned.has("bicycle")
	add_child(bicycle_node)

# ---------------- living city: traffic + pedestrians ----------------
var _car_idx := 0
func _build_car(color: Color) -> Node3D:
	# Kenney Car Kit (CC0) sedan/taxi/hatchback, AABB ~1.5 x 1.3 x 2.6.
	var path: String = CAR_PATHS[_car_idx % CAR_PATHS.size()]
	_car_idx += 1
	if ResourceLoader.exists(path):
		var root := Node3D.new()
		var inst: Node3D = (load(path) as PackedScene).instantiate()
		inst.scale = Vector3.ONE * 1.4
		root.add_child(inst)
		return root
	var root := Node3D.new()
	_box(root, Vector3(0, 0.55, 0), Vector3(1.8, 0.62, 4.1), color)
	_box(root, Vector3(0, 1.08, -0.2), Vector3(1.62, 0.55, 2.1), Color(0.16, 0.22, 0.3))
	for wx in [-0.82, 0.82]:
		for wz in [-1.35, 1.35]:
			var wheel := MeshInstance3D.new()
			var cyl := CylinderMesh.new()
			cyl.top_radius = 0.34; cyl.bottom_radius = 0.34; cyl.height = 0.24
			wheel.mesh = cyl
			wheel.rotation.z = PI / 2
			wheel.position = Vector3(wx, 0.34, wz)
			wheel.material_override = _mat(Color(0.07, 0.07, 0.08))
			root.add_child(wheel)
	_box(root, Vector3(0.55, 0.62, 2.06), Vector3(0.42, 0.2, 0.05), Color(1, 0.95, 0.7))
	_box(root, Vector3(-0.55, 0.62, 2.06), Vector3(0.42, 0.2, 0.05), Color(1, 0.95, 0.7))
	_box(root, Vector3(0.55, 0.62, -2.06), Vector3(0.42, 0.2, 0.05), Color(0.9, 0.15, 0.15))
	_box(root, Vector3(-0.55, 0.62, -2.06), Vector3(0.42, 0.2, 0.05), Color(0.9, 0.15, 0.15))
	return root

func _build_traffic_and_peds() -> void:
	var car_colors := [Color(0.85, 0.2, 0.2), Color(0.2, 0.4, 0.9), Color(0.95, 0.8, 0.15),
		Color(0.9, 0.9, 0.92), Color(0.2, 0.7, 0.35), Color(0.95, 0.5, 0.1),
		Color(0.55, 0.3, 0.8), Color(0.15, 0.75, 0.8)]
	var lanes: Array = []
	for rx in roads_x:
		lanes.append({"axis": "z", "fixed": float(rx) + 3.0, "dir": 1.0})
		lanes.append({"axis": "z", "fixed": float(rx) - 3.0, "dir": -1.0})
	for rz in roads_z:
		lanes.append({"axis": "x", "fixed": float(rz) - 3.0, "dir": 1.0})
		lanes.append({"axis": "x", "fixed": float(rz) + 3.0, "dir": -1.0})
	if lanes.is_empty():
		lanes = [{"axis": "z", "fixed": 2.4, "dir": 1.0}]
	for i in 8:
		var lane: Dictionary = lanes[rng.randi() % lanes.size()]
		var car := _build_car(car_colors[i % car_colors.size()])
		add_child(car)
		traffic.append({"node": car, "lane": lane, "t": rng.randf_range(-bounds, bounds),
			"speed": rng.randf_range(7.0, 11.0), "honk_cd": 0.0})
	# pedestrians: character clones walking sidewalk lines
	var npc_files := char_files.filter(func(f): return f != COURIER_FILE)
	if npc_files.is_empty():
		npc_files = char_files
	for i in 8:
		if npc_files.is_empty():
			break
		var ped := Node3D.new()
		var model := _load_character(npc_files[i % npc_files.size()])
		if model == null:
			continue
		model.scale = Vector3.ONE * MODEL_SCALE
		ped.add_child(model)
		add_child(ped)
		var ap := _find_anim_player(model)
		var cm := _map_clips(ap)
		_play(ap, cm, "walk", 0.1, rng.randf_range(0.85, 1.1))
		var on_x_road := rng.randf() < 0.5
		var fixed := 0.0
		if on_x_road and not roads_z.is_empty():
			fixed = float(roads_z[rng.randi() % roads_z.size()]) + (7.0 if rng.randf() < 0.5 else -7.0)
		elif not roads_x.is_empty():
			fixed = float(roads_x[rng.randi() % roads_x.size()]) + (7.0 if rng.randf() < 0.5 else -7.0)
		pedestrians.append({"node": ped, "axis": "x" if on_x_road else "z", "fixed": fixed,
			"t": rng.randf_range(-bounds * 0.8, bounds * 0.8),
			"dir": 1.0 if rng.randf() < 0.5 else -1.0, "speed": rng.randf_range(1.2, 1.9)})

func _build_bananas() -> void:
	for i in 14:
		var peel := Node3D.new()
		for a in [0.0, 2.1, 4.2]:
			var flap := _box(peel, Vector3(sin(a) * 0.16, 0.07, cos(a) * 0.16),
				Vector3(0.13, 0.04, 0.34), Color(0.98, 0.85, 0.15), a)
			flap.rotation.x = -0.5
		peel.position = _random_road_pos()
		add_child(peel)
		bananas.append(peel)

func _random_road_pos() -> Vector3:
	if not roads_x.is_empty() and rng.randf() < 0.5:
		return Vector3(float(roads_x[rng.randi() % roads_x.size()]) + rng.randf_range(-3, 3),
			0, rng.randf_range(-bounds * 0.85, bounds * 0.85))
	elif not roads_z.is_empty():
		return Vector3(rng.randf_range(-bounds * 0.85, bounds * 0.85), 0,
			float(roads_z[rng.randi() % roads_z.size()]) + rng.randf_range(-3, 3))
	return Vector3(rng.randf_range(-40, 40), 0, rng.randf_range(-40, 40))

# ---------------- UI ----------------
func _style(color: Color, radius := 14, border := Color(0, 0, 0, 0)) -> StyleBoxFlat:
	var s := StyleBoxFlat.new()
	s.bg_color = color
	s.corner_radius_top_left = radius; s.corner_radius_top_right = radius
	s.corner_radius_bottom_left = radius; s.corner_radius_bottom_right = radius
	s.content_margin_left = 16; s.content_margin_right = 16
	s.content_margin_top = 10; s.content_margin_bottom = 10
	if border.a > 0:
		s.border_color = border
		s.set_border_width_all(3)
	return s

func _label(parent: Node, text: String, size := 24, color := Color.WHITE) -> Label:
	var l := Label.new()
	l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	l.text = text
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", color)
	l.add_theme_color_override("font_shadow_color", Color(0, 0, 0, 0.6))
	l.add_theme_constant_override("shadow_offset_x", 2)
	l.add_theme_constant_override("shadow_offset_y", 2)
	parent.add_child(l)
	return l

func _button(parent: Node, text: String, color := Color(0.95, 0.5, 0.1), size := 24) -> Button:
	var b := Button.new()
	b.mouse_filter = Control.MOUSE_FILTER_STOP
	b.focus_mode = Control.FOCUS_NONE
	b.text = text
	b.add_theme_font_size_override("font_size", size)
	b.add_theme_stylebox_override("normal", _style(color, 14))
	b.add_theme_stylebox_override("hover", _style(color.lightened(0.15), 14))
	b.add_theme_stylebox_override("pressed", _style(color.darkened(0.15), 14))
	b.add_theme_color_override("font_color", Color.WHITE)
	parent.add_child(b)
	return b

func _touchable(b: Button, fn: Callable) -> void:
	# Buttons must respond to a real finger touch even if touch->mouse
	# emulation is unavailable/delayed on the device. Handle ScreenTouch
	# in gui_input AND button_down (mouse/emulated), debounced so one
	# tap never fires twice.
	touch_buttons.append([b, fn])
	var fire := func(): _fire_touchable(b, fn)
	b.button_down.connect(fire)
	b.gui_input.connect(func(event: InputEvent):
		if event is InputEventScreenTouch and event.pressed:
			fire.call()
			b.accept_event())

func _fire_touchable(b: Button, fn: Callable) -> void:
	var now := Time.get_ticks_msec()
	if now - int(b.get_meta("last_press_ms", 0)) < 300:
		return
	b.set_meta("last_press_ms", now)
	fn.call()

func _pill(parent: Node, anchor: Vector2, offset: Vector2) -> PanelContainer:
	var p := PanelContainer.new()
	p.add_theme_stylebox_override("panel", _style(Color(0.08, 0.1, 0.16, 0.72), 16))
	p.set_anchors_preset(Control.PRESET_TOP_LEFT)
	p.anchor_left = anchor.x; p.anchor_right = anchor.x
	p.anchor_top = anchor.y; p.anchor_bottom = anchor.y
	p.position = offset
	parent.add_child(p)
	return p

func _center_panel(width: float) -> PanelContainer:
	var p := PanelContainer.new()
	p.add_theme_stylebox_override("panel", _style(Color(1, 0.98, 0.93, 0.98), 24, Color(0.98, 0.62, 0.1)))
	p.set_anchors_preset(Control.PRESET_CENTER)
	p.custom_minimum_size = Vector2(width, 0)
	p.grow_horizontal = Control.GROW_DIRECTION_BOTH
	p.grow_vertical = Control.GROW_DIRECTION_BOTH
	hud.add_child(p)
	return p

func _build_ui() -> void:
	hud = CanvasLayer.new()
	add_child(hud)
	# top-left: deliveries/score
	var tl := _pill(hud, Vector2(0, 0), Vector2(14, 12))
	var tl_box := VBoxContainer.new()
	tl.add_child(tl_box)
	objective_label = _label(tl_box, "📦 Deliveries: 0", 22)
	_label(tl_box, "⭐ Mahar Games", 17, Color(1, 0.85, 0.4))
	# top-center timer
	var tc := _pill(hud, Vector2(0.5, 0), Vector2(-80, 12))
	timer_label = _label(tc, "⏰ --:--", 30, Color(1, 0.9, 0.5))
	# top-right wallet + shop
	var tr := VBoxContainer.new()
	tr.set_anchors_preset(Control.PRESET_TOP_RIGHT)
	tr.grow_horizontal = Control.GROW_DIRECTION_BEGIN
	tr.position = Vector2(-14, 12)
	tr.alignment = BoxContainer.ALIGNMENT_BEGIN
	hud.add_child(tr)
	var wallet_pill := PanelContainer.new()
	wallet_pill.add_theme_stylebox_override("panel", _style(Color(0.08, 0.35, 0.16, 0.85), 16))
	tr.add_child(wallet_pill)
	wallet_label = _label(wallet_pill, "💵 Rs 500", 26, Color(0.75, 1, 0.8))
	var shop_btn := _button(tr, "SHOP", Color(0.95, 0.5, 0.1), 26)
	shop_btn.name = "ShopButton"
	_touchable(shop_btn, _toggle_shop)
	var row := HBoxContainer.new()
	tr.add_child(row)
	var voice_btn := _button(row, "VOICE", Color(0.25, 0.35, 0.6), 16)
	voice_btn.name = "VoiceButton"
	_touchable(voice_btn, func():
		voice_on = not voice_on
		_toast("Voice " + ("ON" if voice_on else "OFF")))
	var mute_btn := _button(row, "SOUND", Color(0.25, 0.35, 0.6), 16)
	mute_btn.name = "MuteButton"
	_touchable(mute_btn, _toggle_mute)
	var pause_btn := _button(row, "PAUSE", Color(0.25, 0.35, 0.6), 16)
	pause_btn.name = "PauseButton"
	_touchable(pause_btn, _toggle_pause)
	# GPS
	gps_label = _label(hud, "", 26, Color(0.6, 1, 0.95))
	gps_label.set_anchors_preset(Control.PRESET_CENTER_TOP)
	gps_label.position = Vector2(-90, 74)
	gps_label.visible = false
	# stamina bottom-left
	var st := _pill(hud, Vector2(0, 1), Vector2(14, -58))
	st.grow_vertical = Control.GROW_DIRECTION_BEGIN
	var st_box := VBoxContainer.new()
	st.add_child(st_box)
	_label(st_box, "⚡ STAMINA", 15, Color(1, 0.9, 0.5))
	stamina_bar = ProgressBar.new()
	stamina_bar.min_value = 0; stamina_bar.max_value = 100; stamina_bar.value = 100
	stamina_bar.custom_minimum_size = Vector2(210, 16)
	stamina_bar.show_percentage = false
	stamina_bar.add_theme_stylebox_override("background", _style(Color(0.15, 0.15, 0.2, 0.8), 8))
	stamina_bar.add_theme_stylebox_override("fill", _style(Color(0.35, 0.9, 0.4), 8))
	st_box.add_child(stamina_bar)
	# center prompt + toast
	prompt_label = _label(hud, "", 27, Color(1, 0.95, 0.6))
	prompt_label.set_anchors_preset(Control.PRESET_CENTER_BOTTOM)
	prompt_label.grow_horizontal = Control.GROW_DIRECTION_BOTH
	prompt_label.grow_vertical = Control.GROW_DIRECTION_BEGIN
	prompt_label.position = Vector2(0, -130)
	prompt_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	toast_label = _label(hud, "", 34, Color.WHITE)
	toast_label.set_anchors_preset(Control.PRESET_CENTER)
	toast_label.grow_horizontal = Control.GROW_DIRECTION_BOTH
	toast_label.grow_vertical = Control.GROW_DIRECTION_BOTH
	toast_label.position = Vector2(0, -170)
	toast_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	toast_label.modulate.a = 0
	_build_receipt()
	_build_shop()
	_build_menu()
	_build_gameover()
	_build_pause()
	_build_touch_controls()
	_make_hud_touch_transparent(hud)
	_refresh_wallet()

func _make_hud_touch_transparent(node: Node) -> void:
	# ROOT CAUSE of dead joystick/buttons on phone: decorative Panels/Labels/
	# containers default to MOUSE_FILTER_STOP and swallow touches meant for
	# the joystick (its own child circle panel!) and buttons underneath.
	# Everything that is not a Button/ScrollContainer must ignore touches.
	for c in node.get_children():
		if c is Control and not (c is Button) and not (c is ScrollContainer):
			(c as Control).mouse_filter = Control.MOUSE_FILTER_IGNORE
		_make_hud_touch_transparent(c)

func _build_receipt() -> void:
	receipt_panel = PanelContainer.new()
	receipt_panel.add_theme_stylebox_override("panel", _style(Color(1, 0.99, 0.95, 0.97), 10, Color(0.75, 0.7, 0.6)))
	receipt_panel.set_anchors_preset(Control.PRESET_CENTER_RIGHT)
	receipt_panel.grow_horizontal = Control.GROW_DIRECTION_BEGIN
	receipt_panel.grow_vertical = Control.GROW_DIRECTION_BOTH
	receipt_panel.position = Vector2(-16, 0)
	receipt_panel.visible = false
	hud.add_child(receipt_panel)
	receipt_label = _label(receipt_panel, "", 21, Color(0.15, 0.15, 0.2))

func _build_shop() -> void:
	shop_panel = _center_panel(880)
	shop_panel.visible = false
	var margin := MarginContainer.new()
	margin.add_theme_constant_override("margin_left", 22)
	margin.add_theme_constant_override("margin_right", 22)
	margin.add_theme_constant_override("margin_top", 16)
	margin.add_theme_constant_override("margin_bottom", 16)
	shop_panel.add_child(margin)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 10)
	margin.add_child(box)
	var title := _label(box, "PANIC PARCEL SHOP", 40, Color(0.9, 0.42, 0.05))
	title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	shop_balance_label = _label(box, "💵 Balance: Rs 500", 24, Color(0.1, 0.5, 0.2))
	shop_balance_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	var sub := _label(box, "Delivery se paisay kamao, apne liye shopping karo! Scooter sirf Rs 1,800 🛵", 18, Color(0.3, 0.3, 0.35))
	sub.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	var scroll := ScrollContainer.new()
	scroll.custom_minimum_size = Vector2(820, 380)
	box.add_child(scroll)
	shop_grid = GridContainer.new()
	shop_grid.columns = 4
	shop_grid.add_theme_constant_override("h_separation", 12)
	shop_grid.add_theme_constant_override("v_separation", 12)
	scroll.add_child(shop_grid)
	var close := _button(box, "CLOSE SHOP", Color(0.8, 0.25, 0.2), 24)
	close.name = "CloseShopButton"
	_touchable(close, _toggle_shop)

func _refresh_shop() -> void:
	for c in shop_grid.get_children():
		c.queue_free()
	shop_balance_label.text = "💵 Balance: Rs %d" % wallet
	for item in SHOP_ITEMS:
		var card := PanelContainer.new()
		card.add_theme_stylebox_override("panel", _style(Color.WHITE, 16, Color(0.92, 0.85, 0.7)))
		card.custom_minimum_size = Vector2(192, 0)
		shop_grid.add_child(card)
		var vb := VBoxContainer.new()
		vb.add_theme_constant_override("separation", 4)
		card.add_child(vb)
		var icon := _label(vb, item.icon, 44)
		icon.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		var nm := _label(vb, item.name, 20, Color(0.15, 0.15, 0.2))
		nm.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		var ds := _label(vb, item.desc, 14, Color(0.4, 0.4, 0.45))
		ds.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		ds.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		var id: String = item.id
		if id == "drink" and drinks > 0:
			ds.text += "\nYou have: %d (Q to use)" % drinks
		var btn: Button
		if owned.has(id) and id != "drink":
			if id.begins_with("cap_"):
				btn = _button(vb, "EQUIP 🧢", Color(0.3, 0.5, 0.9), 19)
			else:
				btn = _button(vb, "OWNED ✅", Color(0.45, 0.45, 0.5), 19)
				btn.disabled = true
		elif wallet >= int(item.price):
			btn = _button(vb, "BUY • Rs %d" % int(item.price), Color(0.2, 0.72, 0.3), 19)
		else:
			btn = _button(vb, "Rs %d 🔒" % int(item.price), Color(0.65, 0.4, 0.35), 19)
		btn.pressed.connect(_buy_item.bind(id))

func _build_menu() -> void:
	menu_panel = _center_panel(640)
	var margin := MarginContainer.new()
	for m in ["margin_left", "margin_right", "margin_top", "margin_bottom"]:
		margin.add_theme_constant_override(m, 26)
	menu_panel.add_child(margin)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 12)
	margin.add_child(box)
	if ResourceLoader.exists("res://assets/logo.png"):
		var logo := TextureRect.new()
		logo.texture = load("res://assets/logo.png")
		logo.custom_minimum_size = Vector2(560, 209)
		logo.expand_mode = TextureRect.EXPAND_IGNORE_SIZE
		logo.stretch_mode = TextureRect.STRETCH_KEEP_ASPECT_CENTERED
		logo.mouse_filter = Control.MOUSE_FILTER_IGNORE
		box.add_child(logo)
	else:
		var title := _label(box, "PANIC PARCEL", 52, Color(0.9, 0.42, 0.05))
		title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	var sub := _label(box, "3D Delivery Simulator - Mahar Games", 20, Color(0.35, 0.35, 0.4))
	sub.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	var how := _label(box, "🏃 Depot se parcel uthao (E), receipt dekho (F)\n🏠 Sahi naam + number wala ghar dhoondo, doorbell bajao (E)\n💵 Har delivery par paisay milenge — SHOP se scooter khareedo! 🛵\n⏰ 3 minute me delivery karo, warna city blast! 💥\n🍌 Banana peel se bachna!", 19, Color(0.2, 0.2, 0.25))
	how.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	var play := _button(box, "PLAY", Color(0.2, 0.72, 0.3), 34)
	play.name = "PlayButton"
	_touchable(play, _start_game)
	var shop_b := _button(box, "SHOP", Color(0.95, 0.5, 0.1), 26)
	_touchable(shop_b, _toggle_shop)

func _build_gameover() -> void:
	gameover_panel = _center_panel(560)
	gameover_panel.visible = false
	var margin := MarginContainer.new()
	for m in ["margin_left", "margin_right", "margin_top", "margin_bottom"]:
		margin.add_theme_constant_override(m, 26)
	gameover_panel.add_child(margin)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 12)
	margin.add_child(box)
	var title := _label(box, "💥 CITY BLAST!", 46, Color(0.85, 0.2, 0.15))
	title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	gameover_label = _label(box, "", 23, Color(0.2, 0.2, 0.25))
	gameover_label.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	var again := _button(box, "PLAY AGAIN", Color(0.2, 0.72, 0.3), 30)
	_touchable(again, _start_game)

func _build_pause() -> void:
	pause_panel = _center_panel(420)
	pause_panel.visible = false
	var margin := MarginContainer.new()
	for m in ["margin_left", "margin_right", "margin_top", "margin_bottom"]:
		margin.add_theme_constant_override(m, 24)
	pause_panel.add_child(margin)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 12)
	margin.add_child(box)
	var title := _label(box, "⏸️ PAUSED", 38, Color(0.9, 0.42, 0.05))
	title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	var resume := _button(box, "RESUME", Color(0.2, 0.72, 0.3), 26)
	_touchable(resume, _toggle_pause)
	var shop_b := _button(box, "SHOP", Color(0.95, 0.5, 0.1), 24)
	_touchable(shop_b, _toggle_shop)
	var restart := _button(box, "RESTART", Color(0.4, 0.45, 0.6), 24)
	_touchable(restart, _start_game)

func _build_touch_controls() -> void:
	# joystick bottom-left above stamina
	joy_base = Control.new()
	joy_base.set_anchors_preset(Control.PRESET_BOTTOM_LEFT)
	joy_base.grow_vertical = Control.GROW_DIRECTION_BEGIN
	joy_base.position = Vector2(36, -250)
	joy_base.custom_minimum_size = Vector2(170, 170)
	joy_base.size = Vector2(170, 170)
	hud.add_child(joy_base)
	var base_circle := Panel.new()
	base_circle.add_theme_stylebox_override("panel", _style(Color(1, 1, 1, 0.14), 85, Color(1, 1, 1, 0.35)))
	base_circle.set_anchors_preset(Control.PRESET_FULL_RECT)
	joy_base.add_child(base_circle)
	joy_knob = Panel.new()
	joy_knob.add_theme_stylebox_override("panel", _style(Color(1, 1, 1, 0.4), 38))
	joy_knob.size = Vector2(76, 76)
	joy_knob.position = Vector2(47, 47)
	joy_base.add_child(joy_knob)
	joy_base.name = "Joystick"
	# NOTE: joystick touch is handled in _input() with manual hit-testing.
	# The old gui_input approach was dead on phones because the child
	# circle/knob Panels (MOUSE_FILTER_STOP) swallowed every touch.
	# action buttons bottom-right
	var actions := VBoxContainer.new()
	actions.set_anchors_preset(Control.PRESET_BOTTOM_RIGHT)
	actions.grow_horizontal = Control.GROW_DIRECTION_BEGIN
	actions.grow_vertical = Control.GROW_DIRECTION_BEGIN
	actions.position = Vector2(-24, -24)
	actions.add_theme_constant_override("separation", 10)
	hud.add_child(actions)
	touch_controls = [joy_base, actions]
	var use_btn := _button(actions, "USE (E)", Color(0.2, 0.72, 0.3), 25)
	use_btn.name = "UseButton"
	use_button = use_btn
	use_btn.custom_minimum_size = Vector2(170, 64)
	_touchable(use_btn, _on_interact)
	var row2 := HBoxContainer.new()
	row2.add_theme_constant_override("separation", 10)
	actions.add_child(row2)
	var jump_btn := _button(row2, "JUMP", Color(0.3, 0.5, 0.9), 21)
	jump_btn.name = "JumpButton"
	jump_btn.custom_minimum_size = Vector2(80, 56)
	_touchable(jump_btn, func(): _touch_jump = true)
	var run_btn := _button(row2, "RUN", Color(0.85, 0.45, 0.15), 21)
	run_btn.name = "RunButton"
	run_btn.custom_minimum_size = Vector2(80, 56)
	run_btn.toggle_mode = true
	run_btn.toggled.connect(func(on): touch_run = on)
	run_btn.gui_input.connect(func(event: InputEvent):
		if event is InputEventScreenTouch and event.pressed:
			run_btn.button_pressed = not run_btn.button_pressed
			run_btn.accept_event())
	var row3 := HBoxContainer.new()
	row3.add_theme_constant_override("separation", 10)
	actions.add_child(row3)
	var rec_btn := _button(row3, "RECEIPT", Color(0.45, 0.45, 0.55), 17)
	rec_btn.name = "ReceiptButton"
	rec_btn.custom_minimum_size = Vector2(80, 50)
	_touchable(rec_btn, _toggle_receipt)
	var horn_btn := _button(row3, "HORN", Color(0.45, 0.45, 0.55), 17)
	horn_btn.name = "HornButton"
	horn_btn.custom_minimum_size = Vector2(80, 50)
	_touchable(horn_btn, _on_horn)

var _touch_jump := false

func _joy_rect() -> Rect2:
	# Generous hit area around the joystick (easier on phones).
	return joy_base.get_global_rect().grow(36)

func _input(event: InputEvent) -> void:
	# Multitouch: joystick, camera drag and buttons each track their own
	# touch index, so they all work simultaneously.
	if event is InputEventScreenTouch:
		if event.pressed:
			# Manual button hit-test: a tap on any registered button fires it
			# directly, so no HUD layer/GUI routing can ever swallow it.
			for pair in touch_buttons:
				var b: Button = pair[0]
				if b.is_visible_in_tree() and b.get_global_rect().has_point(event.position):
					_fire_touchable(b, pair[1])
					get_viewport().set_input_as_handled()
					return
			if joy_touch_id == -1 and joy_base.visible and _joy_rect().has_point(event.position):
				joy_touch_id = event.index
				_update_joy(event.position - joy_base.get_global_rect().position)
				get_viewport().set_input_as_handled()
		else:
			if event.index == joy_touch_id:
				joy_touch_id = -1
				joy_vector = Vector2.ZERO
				joy_knob.position = Vector2(47, 47)
			if event.index == cam_touch_id:
				cam_touch_id = -1
	elif event is InputEventScreenDrag:
		if event.index == joy_touch_id:
			_update_joy(event.position - joy_base.get_global_rect().position)
			get_viewport().set_input_as_handled()
		elif event.index == cam_touch_id:
			cam_yaw_angle -= event.relative.x * 0.006
			cam_pitch_angle = clampf(cam_pitch_angle - event.relative.y * 0.005,
				CAM_PITCH_MIN, CAM_PITCH_MAX)

func _update_joy(local_pos: Vector2) -> void:
	var center := Vector2(85, 85)
	var offset := local_pos - center
	if offset.length() > 62:
		offset = offset.normalized() * 62
	joy_vector = offset / 62.0
	joy_knob.position = center + offset - Vector2(38, 38)

func _toast(text: String, color := Color.WHITE) -> void:
	toast_label.text = text
	toast_label.add_theme_color_override("font_color", color)
	if toast_tween:
		toast_tween.kill()
	toast_label.modulate.a = 1.0
	toast_label.scale = Vector2(0.7, 0.7)
	toast_label.pivot_offset = toast_label.size / 2
	toast_tween = create_tween()
	toast_tween.tween_property(toast_label, "scale", Vector2.ONE, 0.22).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	toast_tween.tween_interval(1.6)
	toast_tween.tween_property(toast_label, "modulate:a", 0.0, 0.5)

func _refresh_wallet() -> void:
	if wallet_label:
		wallet_label.text = "💵 Rs %d" % wallet
	if objective_label:
		objective_label.text = "📦 Deliveries: %d   ⭐ %d" % [deliveries, score]

# ---------------- game flow ----------------
func _show_menu() -> void:
	state = "menu"
	menu_panel.visible = true
	gameover_panel.visible = false

func _start_game() -> void:
	menu_panel.visible = false
	gameover_panel.visible = false
	pause_panel.visible = false
	paused_game = false
	deliveries = 0
	score = 0
	stamina = 100
	stamina_locked = false
	slip_left = 0
	cheer_left = 0
	boost_left = 0
	riding = ""
	shop_open = false
	shop_panel.visible = false
	receipt_panel.visible = false
	target_house = {}
	timer_left = 0
	joy_vector = Vector2.ZERO
	joy_touch_id = -1
	cam_touch_id = -1
	touch_run = false
	engine_player.stop()
	if parcel_in_hands:
		parcel_in_hands.visible = false
	player.global_position = pickup_pos + Vector3(0, 0.2, -3)
	cam_yaw.global_position = player.global_position + Vector3(0, 1.7, 0)
	player.velocity = Vector3.ZERO
	player_facing = PI
	cam_yaw_angle = 0.0
	_clear_npc()
	state = "idle"
	_refresh_wallet()
	_toast("Depot se parcel uthao! 📦")
	speak("Parcel uthao aur delivery shuru karo!")
	play_sound("shop")

func _toggle_pause() -> void:
	if state == "menu" or state == "gameover":
		return
	paused_game = not paused_game
	pause_panel.visible = paused_game

func _toggle_mute() -> void:
	muted = not muted
	if muted:
		engine_player.stop()
		birds_player.stop()
	elif sounds.has("birds"):
		birds_player.play()
	_toast("Sound " + ("OFF 🔇" if muted else "ON 🔊"))

func _toggle_shop() -> void:
	shop_open = not shop_open
	shop_panel.visible = shop_open
	if shop_open:
		_refresh_shop()
		play_sound("shop")
		speak("Welcome to the shop!")
		if menu_panel.visible:
			menu_panel.visible = false
	elif state == "menu":
		menu_panel.visible = true
	elif paused_game:
		pause_panel.visible = true

func _toggle_receipt() -> void:
	if state != "carrying":
		_toast("Pehle parcel uthao 📦")
		return
	receipt_panel.visible = not receipt_panel.visible
	_update_receipt()

func _update_receipt() -> void:
	if target_house.is_empty():
		return
	receipt_label.text = "🧾 DELIVERY RECEIPT\n———————————\n👤 %s\n🏠 House #%d\n📍 Area %s\n📦 Status: Out for delivery\n🎒 Carrying: YES" % [
		target_house["name"], int(target_house["number"]), target_house["area"]]

func _buy_item(id: String) -> void:
	var item: Dictionary = {}
	for it in SHOP_ITEMS:
		if it.id == id:
			item = it
	if item.is_empty():
		return
	if id.begins_with("cap_") and owned.has(id):
		cap_color = {"cap_blue": Color(0.15, 0.4, 0.95), "cap_green": Color(0.15, 0.75, 0.3),
			"cap_purple": Color(0.55, 0.25, 0.85)}[id]
		if cap_mesh:
			cap_mesh.material_override = _mat(cap_color)
		_save()
		_toast("Cap equip ho gayi 🧢")
		return
	if owned.has(id) and id != "drink":
		return
	if wallet < int(item.price):
		play_sound("wrong")
		_toast("Paisay kam hain! 💸 Delivery karo", Color(1, 0.6, 0.5))
		speak("Paisay kam hain!")
		return
	wallet -= int(item.price)
	if id == "drink":
		drinks += 1
	else:
		owned[id] = true
	if id == "scooter":
		scooter_node.visible = true
		scooter_node.global_position = pickup_pos + Vector3(3.2, 0, 1.5)
		speak("Wah! Naya scooter!")
	elif id == "bicycle":
		bicycle_node.visible = true
		bicycle_node.global_position = pickup_pos + Vector3(-3.2, 0, 1.5)
	elif id.begins_with("cap_"):
		_buy_item(id) # equip immediately (owned now)
	play_sound("purchase")
	play_sound("cash", -4)
	_toast("%s %s mil gaya! 🎉" % [item.icon, item.name], Color(0.7, 1, 0.75))
	_save()
	_refresh_wallet()
	_refresh_shop()

func _on_horn() -> void:
	if riding == "scooter":
		play_sound("horn")
	elif riding == "bicycle":
		play_sound("bell")
	else:
		play_sound("bell", -6)

func _on_interact() -> void:
	if shop_open or paused_game or state == "menu" or state == "gameover" or state == "delivering":
		return
	# mount / dismount first
	if riding != "":
		_dismount()
		return
	if owned.has("scooter") and player.global_position.distance_to(scooter_node.global_position) < 2.6:
		_mount("scooter")
		return
	if owned.has("bicycle") and player.global_position.distance_to(bicycle_node.global_position) < 2.6:
		_mount("bicycle")
		return
	if state == "idle" and player.global_position.distance_to(pickup_pos) < 3.2:
		_pickup()
		return
	if state == "carrying":
		var nearest := _nearest_house_door(3.4)
		if not nearest.is_empty():
			_ring_doorbell(nearest)

func _mount(kind: String) -> void:
	riding = kind
	play_sound("pickup")
	_toast("🛵 Scooter chalao! E = utro, H = horn" if kind == "scooter" else "🚲 Bicycle chalao! E = utro")
	if kind == "scooter" and not muted:
		engine_player.play()

func _dismount() -> void:
	var node := scooter_node if riding == "scooter" else bicycle_node
	node.global_position = player.global_position
	player.global_position += Vector3(cos(player_facing), 0, -sin(player_facing)) * 1.1
	node.rotation.y = player_facing
	riding = ""
	engine_player.stop()
	play_sound("pickup", -6)

func _pickup() -> void:
	if houses.is_empty():
		return
	target_house = houses[rng.randi() % houses.size()]
	state = "carrying"
	timer_total = DELIVERY_TIME + (30.0 if owned.has("backpack") else 0.0)
	timer_left = timer_total
	tick_second = -1
	parcel_in_hands.visible = true
	play_sound("pickup")
	_play(anim, clips, "idle")
	_update_receipt()
	receipt_panel.visible = true
	_toast("📦 Parcel mil gaya! %s #%d (%s)" % [target_house["name"], int(target_house["number"]), target_house["area"]])
	speak("Parcel mil gaya! Jaldi delivery karo!")

func _nearest_house_door(max_dist: float) -> Dictionary:
	var best_h: Dictionary = {}
	var best_d := max_dist
	for h in houses:
		var d := player.global_position.distance_to(_v3(h["door"]))
		if d < best_d:
			best_d = d
			best_h = h
	return best_h

func _ring_doorbell(house: Dictionary) -> void:
	play_sound("doorbell")
	if int(house["number"]) != int(target_house["number"]):
		wallet = maxi(0, wallet - 20)
		timer_left = maxf(1.0, timer_left - 5.0)
		play_sound("wrong", -2)
		_toast("❌ WRONG HOUSE! -Rs 20, -5s", Color(1, 0.55, 0.5))
		speak("Wrong house!", 0.9)
		_save()
		_refresh_wallet()
		return
	state = "delivering"
	receipt_panel.visible = false
	_spawn_customer(house)

func _spawn_customer(house: Dictionary) -> void:
	_clear_npc()
	var npc_files := char_files.filter(func(f): return f != COURIER_FILE)
	if npc_files.is_empty():
		npc_files = char_files
	npc_node = Node3D.new()
	var door := _v3(house["door"])
	var facing := deg_to_rad(float(house.get("facing_deg", 0)))
	var out_dir := Vector3(sin(facing), 0, cos(facing))
	npc_node.position = door - out_dir * 0.6
	npc_node.rotation.y = facing
	add_child(npc_node)
	if not npc_files.is_empty():
		var model := _load_character(npc_files[rng.randi() % npc_files.size()])
		if model:
			model.scale = Vector3.ONE * MODEL_SCALE
			npc_node.add_child(model)
			npc_anim = _find_anim_player(model)
			npc_clips = _map_clips(npc_anim)
			_play(npc_anim, npc_clips, "walk")
	npc_state = "walk_out"
	npc_timer = 0.0
	speak("Parcel aa gaya!", 1.25)

func _clear_npc() -> void:
	if npc_node:
		npc_node.queue_free()
		npc_node = null
	npc_state = ""

func _complete_delivery() -> void:
	var door := _v3(target_house["door"])
	var dist := pickup_pos.distance_to(door)
	var pay := 220 + int(minf(180.0, dist * 1.1)) + int(minf(120.0, timer_left * 0.7))
	wallet += pay
	deliveries += 1
	score += 100 + int(timer_left)
	parcel_in_hands.visible = false
	play_sound("cash")
	play_sound("success", -3)
	play_sound("happy", -5)
	_toast("🎉 DELIVERY SUCCESSFUL! +Rs %d 💵" % pay, Color(0.65, 1, 0.7))
	speak("Shukriya! Delivery successful!", 1.2)
	state = "idle"
	target_house = {}
	cheer_left = 1.6
	_play(anim, clips, "cheer", 0.12)
	_save()
	_refresh_wallet()

func _blast() -> void:
	state = "gameover"
	engine_player.stop()
	play_sound("blast")
	speak("Time khatam! City blast!", 0.85)
	# explosion particles at player
	var p := GPUParticles3D.new()
	p.amount = 160
	p.lifetime = 1.4
	p.one_shot = true
	p.explosiveness = 0.95
	var pm := ParticleProcessMaterial.new()
	pm.direction = Vector3(0, 1, 0)
	pm.spread = 55.0
	pm.initial_velocity_min = 7.0
	pm.initial_velocity_max = 16.0
	pm.gravity = Vector3(0, -9, 0)
	pm.scale_min = 0.25
	pm.scale_max = 0.6
	pm.color = Color(1, 0.55, 0.12)
	p.process_material = pm
	var quad := QuadMesh.new()
	quad.size = Vector2(0.5, 0.5)
	var qm := StandardMaterial3D.new()
	qm.albedo_color = Color(1, 0.6, 0.15)
	qm.emission_enabled = true
	qm.emission = Color(1, 0.45, 0.05)
	qm.billboard_mode = BaseMaterial3D.BILLBOARD_ENABLED
	quad.material = qm
	p.draw_pass_1 = quad
	p.position = player.global_position + Vector3(0, 1.2, 0)
	add_child(p)
	p.emitting = true
	parcel_in_hands.visible = false
	if deliveries > best:
		best = deliveries
		_save()
	gameover_label.text = "⏰ Time khatam ho gaya!\n📦 Deliveries: %d\n⭐ Score: %d\n💵 Wallet: Rs %d\n🏆 Best: %d deliveries" % [
		deliveries, score, wallet, best]
	await get_tree().create_timer(1.4).timeout
	if state == "gameover":
		gameover_panel.visible = true

# ---------------- per-frame ----------------
var dragging := false
func _unhandled_input(event: InputEvent) -> void:
	# Only touches/mouse that no Button consumed reach here -> camera drag.
	# (Emulated mouse events from touch have device == -2; skip them so
	# touch camera drag is not applied twice.)
	if event is InputEventScreenTouch and event.pressed:
		if cam_touch_id == -1 and event.index != joy_touch_id:
			cam_touch_id = event.index
	elif event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT \
			and event.device != -2:
		dragging = event.pressed
	elif event is InputEventMouseMotion and dragging and event.device != -2:
		cam_yaw_angle -= event.relative.x * 0.005
		cam_pitch_angle = clampf(cam_pitch_angle - event.relative.y * 0.004,
			CAM_PITCH_MIN, CAM_PITCH_MAX)
	if event.is_action_pressed("interact"):
		_on_interact()
	elif event.is_action_pressed("receipt"):
		_toggle_receipt()
	elif event.is_action_pressed("shop"):
		_toggle_shop()
	elif event.is_action_pressed("horn"):
		_on_horn()
	elif event.is_action_pressed("mute"):
		_toggle_mute()
	elif event.is_action_pressed("voice"):
		voice_on = not voice_on
		_toast("Voice " + ("ON 🗣️" if voice_on else "OFF 🔇"))
	elif event.is_action_pressed("drink"):
		_use_drink()
	elif event.is_action_pressed("ui_cancel"):
		_toggle_pause()

func _use_drink() -> void:
	if drinks <= 0:
		_toast("Energy drink nahi hai — SHOP se lo ⚡")
		return
	drinks -= 1
	stamina = 100
	stamina_locked = false
	boost_left = 10.0
	play_sound("drink")
	_toast("⚡ Energy boost!")
	_save()

func _physics_process(delta: float) -> void:
	_update_camera(delta)
	var show_touch := state in ["idle", "carrying", "delivering"] \
		and not shop_open and not paused_game
	for c in touch_controls:
		(c as Control).visible = show_touch
	if player and player.global_position.y < -6.0:
		player.global_position = pickup_pos + Vector3(0, 0.5, -3)
		player.velocity = Vector3.ZERO
	_update_traffic(delta)
	_update_peds(delta)
	_update_npc(delta)
	if pickup_marker:
		var s := 1.0 + 0.12 * sin(Time.get_ticks_msec() / 280.0)
		pickup_marker.scale = Vector3(s, 1, s)
	var fp := get_node_or_null("FloatingParcel")
	if fp:
		fp.position.y = 1.1 + 0.18 * sin(Time.get_ticks_msec() / 400.0)
		fp.rotation.y += delta * 1.4
	if state == "menu" or state == "gameover" or shop_open or paused_game:
		_play(anim, clips, "idle")
		if state == "menu":
			cam_yaw_angle += delta * 0.12 # cinematic orbit behind menu
		return
	_update_player(delta)
	_update_timer(delta)
	_update_prompt()
	_update_gps()

func _update_player(delta: float) -> void:
	var input_vec := Vector2(
		Input.get_action_strength("move_right") - Input.get_action_strength("move_left"),
		Input.get_action_strength("move_back") - Input.get_action_strength("move_forward"))
	if joy_vector.length() > 0.12:
		input_vec = joy_vector
	var want_run := Input.is_action_pressed("sprint") or touch_run
	var speed := WALK_SPEED
	if riding == "scooter":
		speed = SCOOTER_SPEED
	elif riding == "bicycle":
		speed = BICYCLE_SPEED
	elif want_run and not stamina_locked and input_vec.length() > 0.1:
		speed = RUN_SPEED * (1.25 if owned.has("shoes") else 1.0)
	if boost_left > 0:
		boost_left -= delta
		speed *= 1.35
	# stamina
	if riding == "" and want_run and input_vec.length() > 0.1 and player.is_on_floor():
		stamina -= delta * (11.0 if owned.has("shoes") else 15.0)
		if stamina <= 0:
			stamina = 0
			stamina_locked = true
			_toast("😮‍💨 Thak gaye! Thora ruko")
	else:
		stamina = minf(100.0, stamina + delta * 13.0)
		if stamina_locked and stamina > 32:
			stamina_locked = false
	stamina_bar.value = stamina

	var move_dir := Vector3.ZERO
	if input_vec.length() > 0.08 and slip_left <= 0:
		var basis_yaw := Basis(Vector3.UP, cam_yaw_angle)
		move_dir = (basis_yaw * Vector3(input_vec.x, 0, input_vec.y))
		move_dir.y = 0
		move_dir = move_dir.normalized() * minf(1.0, input_vec.length())
	var vel := player.velocity
	vel.x = move_dir.x * speed
	vel.z = move_dir.z * speed
	if slip_left > 0:
		slip_left -= delta
		vel.x *= 0.25
		vel.z *= 0.25
	if player.is_on_floor():
		if (Input.is_action_just_pressed("jump") or _touch_jump) and riding == "":
			vel.y = JUMP_VEL
			play_sound("jump", -8)
			_play(anim, clips, "jump", 0.08)
		elif vel.y < 0:
			vel.y = -1.0
	else:
		vel.y -= GRAVITY * delta
	_touch_jump = false
	player.velocity = vel
	player.move_and_slide()
	# keep inside bounds
	player.global_position.x = clampf(player.global_position.x, -bounds + 1, bounds - 1)
	player.global_position.z = clampf(player.global_position.z, -bounds + 1, bounds - 1)

	var h_speed := Vector2(vel.x, vel.z).length()
	if move_dir.length() > 0.05:
		var target_facing := atan2(move_dir.x, move_dir.z)
		player_facing = lerp_angle(player_facing, target_facing, minf(1.0, delta * 12.0))
	model_root.rotation.y = player_facing
	# vehicle follows rider
	if riding != "":
		var node := scooter_node if riding == "scooter" else bicycle_node
		node.global_position = player.global_position
		node.rotation.y = player_facing
		model_root.position.y = 0.52
		_play(anim, clips, "sit", 0.15)
		for w in node.get_children():
			if w.name == "Wheel":
				w.rotation.x += h_speed * delta * 2.6
		if riding == "scooter" and engine_player.playing:
			engine_player.pitch_scale = 0.75 + h_speed / SCOOTER_SPEED * 1.15
	else:
		model_root.position.y = 0.0
		if slip_left > 0:
			if clips.has("slip"):
				_play(anim, clips, "slip", 0.08, 2.6) # Mixamo Stumble Backwards
				model_root.rotation.x = 0
			else:
				_play(anim, clips, "die", 0.08)
				model_root.rotation.x = -1.25 * minf(1.0, slip_left)
		else:
			model_root.rotation.x = 0
			if not player.is_on_floor():
				_play(anim, clips, "fall" if vel.y < -2 else "jump", 0.1)
			elif cheer_left > 0:
				cheer_left -= delta
				_play(anim, clips, "cheer", 0.12)
			elif state == "carrying" and h_speed < 0.4:
				# holding pose if available
				if clips.has("idle"):
					_play(anim, clips, "idle")
			elif h_speed > RUN_SPEED * 0.72:
				_play(anim, clips, "run", 0.14, 1.05)
			elif h_speed > 0.5:
				_play(anim, clips, "walk", 0.14, clampf(h_speed / WALK_SPEED, 0.7, 1.5))
			else:
				_play(anim, clips, "idle")
	_check_bananas()

func _check_bananas() -> void:
	if riding != "" or slip_left > 0 or player.global_position.y > 0.7:
		return
	for peel in bananas:
		if player.global_position.distance_to(peel.global_position) < 0.85:
			slip_left = 1.05
			play_sound("slip")
			_toast("🍌 Phisal gaye!", Color(1, 0.9, 0.4))
			speak("Aray! Phisal gaya!", 1.15)
			peel.global_position = _random_road_pos()
			return

func _update_timer(delta: float) -> void:
	if state != "carrying" and state != "delivering":
		timer_label.text = "⏰ --:--"
		return
	if state == "carrying":
		timer_left -= delta
		var sec := int(ceil(timer_left))
		if sec != tick_second:
			tick_second = sec
			if sec == 30:
				speak("Jaldi karo! Sirf tees second!", 1.05, 1.1)
				_toast("⚠️ Sirf 30 second!", Color(1, 0.6, 0.45))
			if sec <= 10 and sec > 0:
				play_sound("tick", -4)
		if timer_left <= 0:
			timer_left = 0
			_blast()
			return
	var t := int(timer_left)
	timer_label.text = "⏰ %d:%02d" % [t / 60, t % 60]
	timer_label.add_theme_color_override("font_color",
		Color(1, 0.4, 0.35) if timer_left <= 30 else Color(1, 0.9, 0.5))

func _update_prompt() -> void:
	var text := ""
	if riding != "":
		text = "E / USE = utro   •   H = horn 📯"
	elif owned.has("scooter") and player.global_position.distance_to(scooter_node.global_position) < 2.6:
		text = "🛵 E / USE = Scooter chalao"
	elif owned.has("bicycle") and player.global_position.distance_to(bicycle_node.global_position) < 2.6:
		text = "🚲 E / USE = Bicycle chalao"
	elif state == "idle" and player.global_position.distance_to(pickup_pos) < 3.2:
		text = "📦 E / USE = Parcel uthao"
	elif state == "idle":
		text = "📦 Depot jao, parcel uthao"
	elif state == "carrying":
		var near := _nearest_house_door(3.4)
		if not near.is_empty():
			text = "🔔 E / USE = Doorbell (%s #%d)" % [near["name"], int(near["number"])]
		else:
			text = "🏠 %s #%d, Area %s dhoondo (F = receipt)" % [
				target_house["name"], int(target_house["number"]), target_house["area"]]
	prompt_label.text = text

func _update_gps() -> void:
	if not owned.has("gps") or state != "carrying" or target_house.is_empty():
		gps_label.visible = false
		return
	gps_label.visible = true
	var door := _v3(target_house["door"])
	var to := door - player.global_position
	var dist := to.length()
	var ang := atan2(to.x, to.z) - cam_yaw_angle
	var arrows := ["⬆", "↗", "➡", "↘", "⬇", "↙", "⬅", "↖"]
	var idx := int(round(wrapf(ang, -PI, PI) / (PI / 4.0))) % 8
	if idx < 0:
		idx += 8
	gps_label.text = "🧭 %s %dm" % [arrows[idx], int(dist)]

func _update_npc(delta: float) -> void:
	if npc_node == null or npc_state == "":
		return
	npc_timer += delta
	if npc_state == "walk_out":
		var door := _v3(target_house["door"])
		var facing := deg_to_rad(float(target_house.get("facing_deg", 0)))
		var out_pos := door + Vector3(sin(facing), 0, cos(facing)) * 1.7
		npc_node.global_position = npc_node.global_position.move_toward(out_pos, delta * 1.7)
		if npc_node.global_position.distance_to(out_pos) < 0.08 or npc_timer > 2.2:
			npc_state = "wave"
			npc_timer = 0
			_play(npc_anim, npc_clips, "wave", 0.12)
	elif npc_state == "wave" and npc_timer > 1.15:
		npc_state = "done"
		_complete_delivery()
		# customer walks back inside
		npc_state = "walk_in"
		npc_timer = 0
		_play(npc_anim, npc_clips, "walk")
	elif npc_state == "walk_in":
		npc_node.global_position += npc_node.global_transform.basis.z * -delta * 1.7
		if npc_timer > 1.8:
			_clear_npc()

func _update_traffic(delta: float) -> void:
	for car in traffic:
		var lane: Dictionary = car.lane
		car.t += car.speed * lane.dir * delta
		if car.t > bounds + 14:
			car.t = -bounds - 14
		elif car.t < -bounds - 14:
			car.t = bounds + 14
		var node: Node3D = car.node
		if lane.axis == "z":
			node.global_position = Vector3(lane.fixed, 0, car.t)
			node.rotation.y = 0 if lane.dir > 0 else PI
		else:
			node.global_position = Vector3(car.t, 0, lane.fixed)
			node.rotation.y = PI / 2 if lane.dir > 0 else -PI / 2
		car.honk_cd = maxf(0.0, car.honk_cd - delta)
		if player and riding == "" and state in ["idle", "carrying"]:
			var d := player.global_position - node.global_position
			d.y = 0
			if d.length() < 2.0 and d.length() > 0.01:
				player.global_position += d.normalized() * delta * 6.0
		if player and car.honk_cd <= 0 and node.global_position.distance_to(player.global_position) < 6.5:
			play_sound("car_horn", -13, rng.randf_range(0.92, 1.08))
			car.honk_cd = rng.randf_range(4.0, 9.0)

func _update_peds(delta: float) -> void:
	for ped in pedestrians:
		ped.t += ped.speed * ped.dir * delta
		if ped.t > bounds * 0.9:
			ped.dir = -1.0
		elif ped.t < -bounds * 0.9:
			ped.dir = 1.0
		var node: Node3D = ped.node
		if ped.axis == "x":
			node.global_position = Vector3(ped.t, 0, ped.fixed)
			node.rotation.y = PI / 2 if ped.dir > 0 else -PI / 2
		else:
			node.global_position = Vector3(ped.fixed, 0, ped.t)
			node.rotation.y = 0 if ped.dir > 0 else PI

# ---------------- self test ----------------
func _run_selftest() -> void:
	owned = {}
	wallet = 500
	drinks = 0
	deliveries = 0
	var results: Array = []
	var check := func(name: String, ok: bool):
		results.append(ok)
		print("SELFTEST %s: %s" % [name, "PASS" if ok else "FAIL"])
	check.call("houses>=50", houses.size() >= 50)
	var numbers := {}
	var areas := {}
	for h in houses:
		numbers[int(h["number"])] = true
		areas[h["area"]] = true
	check.call("unique numbers", numbers.size() == houses.size())
	check.call("4 areas", areas.size() == 4)
	check.call("character loaded", anim != null)
	check.call("clips idle/walk/run/jump", clips.has("idle") and clips.has("walk")
		and clips.has("run") and clips.has("jump"))
	check.call("remy clips slip/sit/wave/cheer/fall", clips.has("slip") and clips.has("sit")
		and clips.has("wave") and clips.has("cheer") and clips.has("fall"))
	check.call("courier is remy (mixamo bones)", _find_skeleton(model_root) != null
		and _find_skeleton(model_root).find_bone("mixamorig_Head") >= 0)
	check.call("parcel box model", ResourceLoader.exists(PARCEL_PATH))
	check.call("kenney cars loaded", traffic.size() > 0)
	check.call("city node exists", get_node_or_null("City") != null)
	_start_game()
	check.call("start idle", state == "idle")
	player.global_position = pickup_pos + Vector3(0, 0.2, 1)
	_on_interact()
	check.call("pickup carrying", state == "carrying")
	check.call("timer set", timer_left > 170)
	var wallet_before := wallet
	# wrong house
	var wrong: Dictionary = {}
	for h in houses:
		if int(h["number"]) != int(target_house["number"]):
			wrong = h
			break
	_ring_doorbell(wrong)
	check.call("wrong house fine", wallet == maxi(0, wallet_before - 20))
	# shop buy scooter (give money)
	wallet = 5000
	_toggle_shop()
	check.call("shop opens", shop_open)
	_buy_item("scooter")
	check.call("scooter bought", owned.has("scooter") and wallet == 3200)
	_toggle_shop()
	player.global_position = scooter_node.global_position + Vector3(1, 0.2, 0)
	_on_interact()
	check.call("scooter mount", riding == "scooter")
	_on_interact()
	check.call("scooter dismount", riding == "")
	_buy_item("gps")
	check.call("gps bought", owned.has("gps"))
	# delivery success via doorbell + npc fast-forward
	player.global_position = _v3(target_house["door"]) + Vector3(0, 0.2, 1)
	var w2 := wallet
	_ring_doorbell(target_house)
	check.call("delivering state", state == "delivering" and npc_node != null)
	for i in 40:
		_update_npc(0.2)
		if state == "idle":
			break
	check.call("delivery paid", state == "idle" and wallet > w2 and deliveries == 1)
	# banana slip
	slip_left = 0
	player.global_position = pickup_pos + Vector3(0, 0.1, 3)
	for i in 6:
		await get_tree().physics_frame
	bananas[0].global_position = player.global_position
	_check_bananas()
	check.call("banana slip", slip_left > 0)
	# timer blast
	_pickup()
	timer_left = 0.01
	_update_timer(0.05)
	check.call("blast gameover", state == "gameover")
	# ---- v3.2 input simulation (phone controls) ----
	_start_game()
	await get_tree().physics_frame
	await get_tree().physics_frame
	# joystick: simulated touch press+drag inside joystick rect
	var joy_center := joy_base.get_global_rect().get_center()
	var t1 := InputEventScreenTouch.new()
	t1.index = 3; t1.pressed = true; t1.position = joy_center
	_input(t1)
	var d1 := InputEventScreenDrag.new()
	d1.index = 3; d1.position = joy_center + Vector2(45, -45)
	d1.relative = Vector2(45, -45)
	_input(d1)
	check.call("joystick touch drag moves vector", joy_touch_id == 3 and joy_vector.length() > 0.5)
	# simultaneous camera touch (different index) must not break joystick
	var t2 := InputEventScreenTouch.new()
	t2.index = 4; t2.pressed = true
	t2.position = Vector2(900, 300)
	_unhandled_input(t2)
	var d2 := InputEventScreenDrag.new()
	d2.index = 4; d2.position = Vector2(940, 260); d2.relative = Vector2(40, -40)
	var yaw_before := cam_yaw_angle
	_input(d2)
	check.call("multitouch camera+joystick", cam_touch_id == 4 \
		and absf(cam_yaw_angle - yaw_before) > 0.1 and joy_vector.length() > 0.5)
	var t1r := InputEventScreenTouch.new()
	t1r.index = 3; t1r.pressed = false; t1r.position = joy_center
	_input(t1r)
	check.call("joystick release resets", joy_touch_id == -1 and joy_vector == Vector2.ZERO)
	# USE button via real viewport input routing (touch -> emulated mouse)
	player.global_position = pickup_pos + Vector3(0, 0.2, 1)
	await get_tree().physics_frame
	var use_center := use_button.get_global_rect().get_center()
	var bt := InputEventScreenTouch.new()
	bt.index = 5; bt.pressed = true; bt.position = use_center
	_input(bt)
	await get_tree().physics_frame
	await get_tree().process_frame
	var bt2 := InputEventScreenTouch.new()
	bt2.index = 5; bt2.pressed = false; bt2.position = use_center
	_input(bt2)
	await get_tree().physics_frame
	check.call("USE button touch picks up parcel", state == "carrying")
	# camera clamp: forcing pitch positive must clamp above ground
	cam_pitch_angle = 0.9
	_update_camera(0.016)
	await get_tree().physics_frame
	check.call("camera pitch clamped", cam_pitch_angle <= CAM_PITCH_MAX \
		and camera.global_position.y > 0.6)
	cam_pitch_angle = -3.0
	_clamp_camera()
	check.call("camera pitch min clamped", cam_pitch_angle >= CAM_PITCH_MIN)
	cam_pitch_angle = -0.42
	# single parcel: hand parcel visible only carrying, bag is a bag
	check.call("single parcel + delivery bag", parcel_in_hands.visible \
		and delivery_bag != null and delivery_bag.name == "DeliveryBag")
	# logo + icon present
	check.call("logo exists", ResourceLoader.exists("res://assets/logo.png") \
		and ResourceLoader.exists("res://icon.png"))
	# shop button routing
	_toggle_shop()
	check.call("shop reopen/close", shop_open)
	_toggle_shop()
	check.call("shop closes", not shop_open)
	var passed := results.count(true)
	print("SELFTEST RESULT: %d/%d %s" % [passed, results.size(),
		"ALL PASS" if passed == results.size() else "SOME FAILED"])
	get_tree().quit(0 if passed == results.size() else 1)
