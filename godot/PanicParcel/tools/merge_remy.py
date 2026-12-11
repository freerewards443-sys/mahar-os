"""Merge Mixamo Remy character + animation FBXs into one optimized GLB.

- Normalizes height 3.78m -> ~1.80m (armature object scale).
- Downscales textures (diffuse <=1024, others <=512), drops gloss/specular maps.
- Renames actions to semantic clip names for Godot.
Run: blender -b --python merge_remy.py
"""
import bpy, os

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "assets", "mixamo")
OUT = os.path.join(BASE, "remy_courier.glb")
ANIMS = {
    "Idle.fbx": "idle",
    "Walking.fbx": "walk",
    "Running.fbx": "run",
    "Jump.fbx": "jump",
    "Falling.fbx": "fall",
    "Stumble_Backwards.fbx": "slip",
    "Waving.fbx": "wave",
    "Cheering.fbx": "cheer",
    "Sitting_Idle.fbx": "sit",
}

bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.fbx(filepath=os.path.join(BASE, "Remy.fbx"))
arm = [o for o in bpy.data.objects if o.type == 'ARMATURE'][0]
# drop the default T-pose action
for a in list(bpy.data.actions):
    bpy.data.actions.remove(a)
if arm.animation_data:
    arm.animation_data.action = None

for fname, clip in ANIMS.items():
    before_objs = set(bpy.data.objects)
    before_acts = set(bpy.data.actions)
    bpy.ops.import_scene.fbx(filepath=os.path.join(BASE, fname))
    new_acts = [a for a in bpy.data.actions if a not in before_acts]
    for a in new_acts:
        a.name = clip
        a.use_fake_user = True
        print("ACTION", clip, a.frame_range[:])
    for o in [o for o in bpy.data.objects if o not in before_objs]:
        bpy.data.objects.remove(o, do_unlink=True)

# normalize height: 3.784m -> 1.80m
arm.scale = arm.scale * (1.80 / 3.784)

# texture optimization: drop gloss/specular, downscale
for mat in bpy.data.materials:
    if not mat.use_nodes:
        continue
    for node in list(mat.node_tree.nodes):
        if node.type == 'TEX_IMAGE' and node.image:
            nm = node.image.name.lower()
            if 'gloss' in nm or 'specular' in nm:
                mat.node_tree.nodes.remove(node)
for im in bpy.data.images:
    if im.size[0] == 0:
        continue
    limit = 512 if 'diffuse' in im.name.lower() else 256
    if max(im.size) > limit:
        ratio = limit / max(im.size)
        im.scale(int(im.size[0] * ratio), int(im.size[1] * ratio))
    # JPEG for diffuse (no alpha needed); keep PNG for opacity/normal
    if 'diffuse' in im.name.lower():
        im.file_format = 'JPEG'
    print("IMG", im.name, im.size[:], im.file_format)

bpy.ops.object.select_all(action='SELECT')
bpy.ops.export_scene.gltf(
    filepath=OUT,
    export_format='GLB',
    export_animations=True,
    export_animation_mode='ACTIONS',
    export_image_format='AUTO',
    export_jpeg_quality=82,
    export_apply=False,
    export_yup=True,
)
print("EXPORTED", OUT, os.path.getsize(OUT))
