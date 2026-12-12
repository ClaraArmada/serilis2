# Renders living stromatolite forms from the generated block models as isometric voxel pictures (one voxel a model
# pixel), joined the way the block joins them, to check shapes without starting the game.
#
#   python tools/strom_render.py <generated assets root> <out.png> [old|new] [heads]
#
# <root> is the folder holding assets/ (build/generated/serilis-assets after `gradlew generateAssets`). "old" joins
# every neighbouring stromatolite at any height (the rule before 3 December 2026, second pass); "new" joins sideways
# only where both blocks stand on a full floor (the ground, or a block below that fills its cell), as
# StromatoliteBlock does. "heads" draws every head variant of every form, larger, instead of the arrangements.
# Rows: forms; columns: a lone head, a two-high column, a pair, a two-high pair (the old arch), a row of heights
# 1-2-3, a 2x2 clump two high, and two columns with a block placed over the gap between them.
import json, os, sys
from PIL import Image, ImageDraw

root, out = sys.argv[1], sys.argv[2]
mode = sys.argv[3] if len(sys.argv) > 3 else 'new'
heads_only = len(sys.argv) > 4 and sys.argv[4] == 'heads'
M = root + '/assets/serilis/models/block/biogenic/'
T = root + '/assets/serilis/textures/block/biogenic/'
# STROM_BLOCK=fossil_stromatolite_head draws the fossil heads (same models, lithified textures)
STROM_BLOCK = os.environ.get('STROM_BLOCK', 'stromatolite')
side_tex = Image.open(T + STROM_BLOCK + '_side.png').convert('RGB')
top_tex = Image.open(T + STROM_BLOCK + '_top.png').convert('RGB')
SAND = (196, 178, 128)
FORMS = ['columnar', 'conical', 'branching', 'domal', 'stemmed']
FULL_UNDER = {'domal'}  # forms whose block under another fills its cell (StromatoliteForm.fillsUnder)


def load(name):
    p = M + STROM_BLOCK + '_' + name + '.json'
    if not os.path.exists(p): return None
    els = json.load(open(p))['elements']
    return [(e['from'], e['to'], (e['faces']['up']['texture'] == '#top', e['faces']['north']['texture'] == '#top')) for e in els]


def turn(f, t, q):
    x0, y0, z0 = f; x1, y1, z1 = t
    for _ in range(q):
        x0, x1, z0, z1 = 16 - z1, 16 - z0, x0, x1
    return [x0, y0, z0], [x1, y1, z1]


U = 2  # voxels to a model pixel (models use half pixels)
B = 16 * U


def place(vox, ox, oy, oz, boxes, q=0):
    for f, t, mat in boxes or []:
        f, t = turn(f, t, q)
        for x in range(int(round(f[0] * U)), int(round(t[0] * U))):
            for y in range(int(round(f[1] * U)), int(round(t[1] * U))):
                for z in range(int(round(f[2] * U)), int(round(t[2] * U))):
                    vox[(ox * B + x, oy * B + y, oz * B + z)] = mat


def variant(x, y, z, n):
    h = (x * 3129871) ^ (z * 116129781) ^ y
    h = h * h * 42317861 + h * 11
    return (h >> 16) % n


def build(form, cells):
    """cells: set of (x, y, z) stromatolite blocks standing on ground at y = 0 (y = -1 is the floor)."""
    vox = {}
    xs = [c[0] for c in cells]; zs = [c[2] for c in cells]
    for gx in range(min(xs), max(xs) + 1):
        for gz in range(min(zs), max(zs) + 1):
            for x in range(B):
                for z in range(B):
                    vox[(gx * B + x, -1, gz * B + z)] = 'ground'

    def floor(c):
        x, y, z = c
        if y == 0: return 'full'
        if (x, y - 1, z) in cells: return 'full' if form in FULL_UNDER else 'shaft'
        return 'open'

    heads = [n for n in ['', '_v1', '_v2', '_v3'] if load(form + '_head' + n) is not None]
    for c in cells:
        x, y, z = c
        up = (x, y + 1, z) in cells; down = (x, y - 1, z) in cells
        name = form + ('_shaft' if up else '_head') + ('' if down else '_base')
        if not up and mode == 'new': name += heads[variant(x, y, z, len(heads))]
        place(vox, x, y, z, load(name))
        for q, (dx, dz) in enumerate([(0, -1), (1, 0), (0, 1), (-1, 0)]):
            n = (x + dx, y, z + dz)
            if n not in cells: continue
            if mode == 'new' and not (floor(c) == 'full' and floor(n) == 'full'): continue
            place(vox, x, y, z, load(form + '_side' + ('_under' if up else '')), q)
    return vox


def draw(vox, s=2):
    # only voxels with a face toward the viewer (+x, +y, +z)
    pts = [p for p in vox if (p[0] + 1, p[1], p[2]) not in vox or (p[0], p[1] + 1, p[2]) not in vox or (p[0], p[1], p[2] + 1) not in vox]
    xs = [(x - z) for x, y, z in pts]; ys = [((x + z) / 2 - y) for x, y, z in pts]
    W = int((max(xs) - min(xs) + 4) * s) + 4; H = int((max(ys) - min(ys) + 4) * s) + 4
    img = Image.new('RGB', (W, H), (70, 110, 140)); px = img.load()
    mx, my = min(xs), min(ys)
    for (x, y, z) in sorted(pts, key=lambda p: (p[0] + p[2], p[1])):
        mat = vox[(x, y, z)]
        cx = (x - z - mx) * s + 2; cy = ((x + z) / 2 - y - my) * s + 2
        if mat == 'ground':
            upc = lc = rc = SAND
        else:
            tx, ty, tz = (x // U) % 16, (y // U) % 16, (z // U) % 16
            upc = top_tex.getpixel((tx, tz)) if mat[0] else side_tex.getpixel((tx, tz))
            st = top_tex if mat[1] else side_tex
            lc = st.getpixel((tx, 15 - ty)); rc = st.getpixel((tz, 15 - ty))
        shade = lambda c, f: tuple(int(v * f) for v in c)
        exposed_up = (x, y + 1, z) not in vox
        for i in range(2 * s):
            for j in range(2 * s):
                X = int(cx + i - s); Y = int(cy + j - s // 2)
                if 0 <= X < W and 0 <= Y < H:
                    if j < s: c = upc if exposed_up else shade(upc, 0.8)
                    else: c = shade(lc, 0.75) if i < s else shade(rc, 0.6)
                    px[X, Y] = c
    return img


def column(x, z, h): return {(x, y, z) for y in range(h)}


SCENES = [
    ('lone head', column(0, 0, 1)),
    ('two high', column(0, 0, 2)),
    ('pair', column(0, 0, 1) | column(1, 0, 1)),
    ('pair two high', column(0, 0, 2) | column(1, 0, 2)),
    ('heights 1-2-3', column(0, 0, 1) | column(1, 0, 2) | column(2, 0, 3)),
    ('2x2 clump', column(0, 0, 2) | column(1, 0, 2) | column(0, 1, 2) | column(1, 1, 2)),
    ('over a gap', column(0, 0, 2) | column(2, 0, 2) | {(1, 1, 0)}),
]


def sheet(rows, labels):
    pad = 10
    W = max(sum(p.size[0] for p in r) + pad * (len(r) + 1) for r in rows) + 90
    H = sum(max(p.size[1] for p in r) + pad for r in rows) + pad + 16
    img = Image.new('RGB', (W, H), (30, 30, 30)); d = ImageDraw.Draw(img)
    y = pad + 16
    for k, r in enumerate(rows):
        h = max(p.size[1] for p in r); x = 90
        d.text((6, y + h // 2), labels[k], fill=(230, 230, 230))
        for p in r:
            img.paste(p, (x, y + h - p.size[1])); x += p.size[0] + pad
        y += h + pad
    return img


if heads_only:
    rows = []
    for f in FORMS:
        row = []
        for n in ['', '_v1', '_v2', '_v3']:
            for base in ['_base', '']:
                boxes = load(f + '_head' + base + n)
                if boxes is None: continue
                vox = {}
                place(vox, 0, 0, 0, boxes)
                row.append(draw(vox, 4))
        rows.append(row)
    img = sheet(rows, FORMS)
else:
    rows = [[draw(build(f, cells)) for _, cells in SCENES] for f in FORMS]
    img = sheet(rows, FORMS)
    d = ImageDraw.Draw(img); x = 90
    for k, (label, _) in enumerate(SCENES):
        d.text((x, 4), label, fill=(230, 230, 230)); x += rows[0][k].size[0] + 10
img.save(out)
print('wrote', out, img.size)
