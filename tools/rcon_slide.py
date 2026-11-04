"""Loose-block sliding tests and a timed save on the dev server. Usage: python rcon_slide.py tools  (the folder holding rcon_check.py)"""
import sys, time
sys.path.insert(0, sys.argv[1])
from rcon_check import Rcon

r = Rcon()
Y = 400  # platform level, high in the air


def block_at(x, y, z, block):
    return "passed" in r.cmd(f"execute if block {x} {y} {z} {block}").lower()


print(r.cmd("forceload add 0 0 95 95").strip())
time.sleep(5)
print(r.cmd(f"fill 0 {Y} 0 95 {Y} 95 minecraft:stone").strip())
print(r.cmd(f"fill 0 {Y + 1} 0 95 {Y + 8} 95 minecraft:air").strip())
time.sleep(1)

# 1. straight down
r.cmd(f"setblock 2 {Y + 6} 2 serilis:soil/sand")
time.sleep(3)
print("falls straight down:", block_at(2, Y + 1, 2, "serilis:soil/sand"), "(expect True)")

# 2. two-high pillars: the top block sees a drop of 2 on every side and holds with its cohesion
for name, block, cohesion in [("sand", "serilis:soil/sand", 0.1), ("clay", "serilis:soil/clay", 0.8), ("gravel", "serilis:granite/granite_gravel", 0.2)]:
    zs = {"sand": 10, "clay": 30, "gravel": 50}[name]
    spots = [(x, zs + dz) for x in range(4, 94, 6) for dz in (0, 8)]
    for x, z in spots:
        r.cmd(f"setblock {x} {Y + 1} {z} {block}")
    for x, z in spots:
        r.cmd(f"setblock {x} {Y + 2} {z} {block}")
    time.sleep(4)
    held = sum(block_at(x, Y + 2, z, block) for x, z in spots)
    print(f"{name}: {held}/{len(spots)} two-high pillars held (expect ~{cohesion:.0%})")

# 3. a five-high loam pillar always collapses into a low pile
r.cmd(f"fill 60 {Y + 1} 70 60 {Y + 5} 70 serilis:soil/loam")
time.sleep(6)
heights = [y for y in range(Y + 1, Y + 6) if block_at(60, y, 70, "serilis:soil/loam")]
around = sum(block_at(60 + dx, Y + 1, 70 + dz, "serilis:soil/loam") for dx in (-1, 0, 1) for dz in (-1, 0, 1))
print(f"tall pillar: column now {len(heights)} high (expect <= 3), {around} loam blocks on the ground around it")

# 4. timed flush of everything generated so far
t0 = time.time()
print(r.cmd("save-all flush").strip())
print(f"save-all flush took {time.time() - t0:.2f}s")
