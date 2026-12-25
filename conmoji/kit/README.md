# Avatar art kit

Makes the pictures in `app/src/main/assets/avatar` that every avatar is stacked from: 278 parts in two sizes, 1.9 MB.

The people are based on a head model made from real face scans, with real proportions, eyes and teeth. The scripts add
skin, strand-by-strand hair, clothes, hats and glasses, and light it all once in Blender.

| Third-party part | Licence |
|---|---|
| Head: ICT-FaceKit, USC Institute for Creative Technologies | MIT, text in `app/src/main/assets/licenses/ict_facekit_MIT.txt` |
| Neck and shoulders: MakeHuman base body | CC0 |

## Run it

    BLENDER=/Applications/Blender.app/Contents/MacOS/Blender
    $BLENDER -b --factory-startup -P bake.py -- renders 0 1                  # whatever is missing in renders/ (all: about half an hour on the M4)
    $BLENDER -b --factory-startup -P bake.py -- renders 0 1 hair3 'hat*'     # only these parts, again
    python3 pack.py renders ../../app/src/main/assets/avatar                 # 20 seconds; needs numpy, opencv-python, pillow

    $BLENDER -b --factory-startup -P portrait.py -- '{"a":{"b":1,"tone":3,"hair":13,"clothes":1}}' 600 60 previews    # one person as a whole

One Blender job at a time: two at once ran out of graphics memory.

`cache/` (solid shapes) and `renders/` (the parts before packing) are big and stay out of git. Without `renders/`, run
`bake.py` again. Without `cache/`, or after changing a face shape, a build, a hat or a garment, delete that shape's file in
`cache/` and run `bake.py` for it once with a normal Python: `pip install bpy scipy scikit-image`, then
`python3 bake.py -- renders 0 1 hat2`. Blender's own Python has no SciPy, so it can only read the shapes.

## Files

| File | What it holds |
|---|---|
| `model.py`, `human.npz` | the scan model (`prepare.py` makes the file from ICT-FaceKit) |
| `skin.py`, `tones.py` | skin, lips, eyes, teeth; the 12 skin tones |
| `builds.py`, `faces.py` | feminine, neutral and masculine builds; face shapes, noses, mouths, eyes, brows |
| `strands.py`, `space.py`, `hair.py`, `beards.py` | lashes and brows; how hair falls; the 19 haircuts; beards |
| `body.py`, `cloth.py`, `wear.py`, `glasses.py` | shoulders, clothes, hats, earrings, glasses |
| `studio.py` | light, camera, and how light becomes screen colour |
| `bake.py` | renders each part on its own, see-through |
| `pack.py` | cuts and compresses the parts, measures the colour matrices, writes `index.txt` and `tints.txt` |
| `outlines.py` | writes `faces.txt` (jaws) and `geo.json` (lips); run it after changing a face shape or a mouth |

## Names

The number is the choice in `AvatarSpec.Part`: `hair3` is haircut 3. `head2_1` is face shape 2 in build 1 and `top6_2`
clothes 6 on build 2 (0 neutral, 1 feminine, 2 masculine). A head already has the first eyelids, nose and mouth in it.

| Picture | What it is |
|---|---|
| `nose`, `mouth`, `lid` | the others, laid over the head with soft edges; `in…` is the inside of an open mouth |
| `eye` | eyeballs and lashes: red is the picture without iris, green the light on the iris, blue the redness |
| `back`, `hatback`, `topb` | hair, scarf or collar behind the head or neck |
| `extra` | what never takes the outfit colour: cords, gold thread, the white tee, white stripes |
| `sh_…` | the shadow a thing throws on the person |
| `cut…`, `gap…` | hair a hat hides; the room a beard leaves for a mouth |
| `shine` | the light deep skin catches |

Hair and cloth are stored as three greys and get their colour in the app from `tints.txt`, so a new colour needs no new
render: add it to the list at the top of `pack.py` and pack again.

## What fits what

Everyone has the same skull, eyes and ears, so hair, hats and glasses fit every face. Only the lower face, neck and
shoulders differ. Beards are rendered once and fitted to each jaw by the app.

New choices go at the end of a list. Raise the count in `AvatarSpec` and on the server (`AVATAR_PARTS`) too.
