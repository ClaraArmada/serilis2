"""Server-side checks of east-west wrapping (seam at x = +-16384). Usage: python rcon_wrap.py tools  (the folder holding rcon_check.py)"""
import re, sys, time
sys.path.insert(0, sys.argv[1])
from rcon_check import Rcon

r = Rcon()
E, W = 16384, -16384


def ok(cmd):
    return "passed" in r.cmd(cmd).lower()


def report(name, value, expect=True):
    print(f"{'OK ' if value == expect else 'BAD'} {name}: {value}")


print(r.cmd(f"forceload add {E - 48} 0 {E - 1} 47").strip())
print(r.cmd(f"forceload add {W} 0 {W + 47} 47").strip())
t0 = time.time()
while time.time() - t0 < 300 and not (ok(f"execute if loaded {E - 1} 0 40") and ok(f"execute if loaded {W} 0 40")):
    time.sleep(1)
print(f"seam chunks loaded after {time.time() - t0:.1f}s")
time.sleep(3)

# 1. block access past the seam is the canonical block
r.cmd(f"setblock {E + 2} 400 10 minecraft:gold_block")
report("setblock 2 past the east edge lands at the west edge", ok(f"execute if block {W + 2} 400 10 minecraft:gold_block"))
r.cmd(f"setblock {W + 4} 401 10 minecraft:diamond_block")
report("reading 4 past the east edge sees the west edge", ok(f"execute if block {E + 4} 401 10 minecraft:diamond_block"))
r.cmd(f"setblock {W - 3} 402 10 minecraft:emerald_block")
report("setblock 3 past the west edge lands at the east edge", ok(f"execute if block {E - 3} 402 10 minecraft:emerald_block"))

# 2. water spreads over the seam
r.cmd(f"fill {E - 6} 410 4 {E + 6} 410 16 minecraft:stone")
r.cmd(f"setblock {E - 1} 411 10 minecraft:water")
time.sleep(4)
report("water from the east edge flowed onto the west edge", ok(f"execute if block {W} 411 10 minecraft:water")
       or ok(f"execute if block {W + 1} 411 10 minecraft:water"))

# 3. an entity drifting east crosses the seam and is wrapped
r.cmd(f"summon minecraft:armor_stand {E - 5} 420 10 {{NoGravity:1b,Tags:[\"wrapprobe\"],Motion:[0.6d,0.0d,0.0d]}}")
xs = []
for _ in range(16):
    out = r.cmd("data get entity @e[tag=wrapprobe,limit=1] Pos[0]")
    m = re.search(r"(-?\d+\.\d+)d", out)
    if m:
        xs.append(float(m.group(1)))
    time.sleep(0.25)
print("   armor stand x over time:", " ".join(f"{x:.1f}" for x in xs))
report("armor stand stayed in canonical range", all(W <= x < E for x in xs))
report("armor stand reached the west side", any(x < 0 for x in xs))

# 4. the surface continues across the seam (compare the top block of columns either side)
def top(x, z):
    for y in range(400, -200, -2):
        if not ok(f"execute if block {x} {y} {z} minecraft:air"):
            return y
    return None

steps = []
for z in range(20, 44, 6):
    a, b, c = top(E - 2, z), top(E - 1, z), top(W, z)
    steps.append((z, a, b, c))
print("   tops (x=E-2, E-1, W):", steps)
print(r.cmd("forceload remove all").strip())
