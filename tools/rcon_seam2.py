"""Light and entity checks across the seam (x = +-16384). Usage: python rcon_seam2.py tools  (the folder holding rcon_check.py)"""
import sys, time
sys.path.insert(0, sys.argv[1])
from rcon_check import Rcon

r = Rcon()
E, W, Y, Z = 16384, -16384, 500, 8


def ok(cmd):
    out = r.cmd(cmd)
    return "passed" in out.lower(), out.strip()


def light_at(x, y, z):
    for level in range(15, -1, -1):
        passed, _ = ok(f'execute positioned {x} {y} {z} if predicate {{type:"minecraft:location_check",predicate:{{light:{{light:{{min:{level}}}}}}}}}')
        if passed:
            return level
    return 0


print(r.cmd(f"forceload add {E - 32} 0 {E - 1} 31").strip())
print(r.cmd(f"forceload add {W} 0 {W + 31} 31").strip())
t0 = time.time()
while time.time() - t0 < 300 and not (ok(f"execute if loaded {E - 1} 0 {Z}")[0] and ok(f"execute if loaded {W} 0 {Z}")[0]):
    time.sleep(1)
time.sleep(3)

# a sealed dark box of stone straddling the seam, high in the sky, with a light source just east of it
print(r.cmd(f"fill {E - 6} {Y - 3} {Z - 3} {E + 6} {Y + 3} {Z + 3} minecraft:stone").strip())
print(r.cmd(f"fill {E - 5} {Y - 2} {Z - 2} {E + 5} {Y + 2} {Z + 2} minecraft:air").strip())
time.sleep(2)
before = [light_at(x, Y, Z) for x in (E - 2, E - 1, W, W + 1, W + 2)]
r.cmd(f"setblock {E - 2} {Y} {Z} minecraft:glowstone")
time.sleep(3)
after = [light_at(x, Y, Z) for x in (E - 1, E - 1, W, W + 1, W + 2)]
print("block light before (E-2 E-1 | W W+1 W+2):", before)
print("block light after  (E-1 E-1 | W W+1 W+2):", after)
print("light crossed the seam:", after[2] >= 12 and after[3] >= 11, "(expect W=13, W+1=12)")

# distance across the seam: the pig 2 blocks away over the seam is nearer than the one 9 blocks away on this side
r.cmd(f"summon minecraft:pig {W + 0.5} {Y - 1} {Z + 0.5} {{NoAI:1b,Tags:[\"seampig\",\"across\"]}}")
r.cmd(f"summon minecraft:pig {E - 10.5} {Y - 1} {Z + 0.5} {{NoAI:1b,Tags:[\"seampig\",\"same\"]}}")
time.sleep(1)
print("nearest pig is the one across the seam:", ok(f"execute positioned {E - 1.5} {Y - 1} {Z + 0.5} as @e[tag=seampig,sort=nearest,limit=1] if entity @s[tag=across]")[0])
r.cmd("kill @e[tag=seampig]")

# area query across the seam: a hopper in the last column picks up an item lying just over the seam
HY = Y + 10
r.cmd(f"fill {E - 3} {HY - 1} {Z - 2} {E + 3} {HY - 1} {Z + 2} minecraft:glass")
r.cmd(f"setblock {E - 1} {HY} {Z} minecraft:hopper")
r.cmd(f"summon minecraft:item {W + 0.05} {HY + 1} {Z + 0.5} {{Item:{{id:\"minecraft:diamond\",count:1}},NoGravity:1b,Motion:[0d,0d,0d],PickupDelay:0}}")
time.sleep(3)
print("hopper picked up the item across the seam:", ok(f"execute if items block {E - 1} {HY} {Z} container.* minecraft:diamond")[0])
print(r.cmd("forceload remove all").strip())
