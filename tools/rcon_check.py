"""Minimal RCON client used to inspect the dev server's terran world. Usage: python rcon_check.py <command|check>"""
import os
import socket
import struct
import sys
import time

HOST, PORT = "127.0.0.1", 25575


class Rcon:
    def __init__(self):
        password = os.environ.get("SERILIS_RCON_PASSWORD")
        if not password:
            raise ValueError("Set SERILIS_RCON_PASSWORD to the local server's RCON password before connecting")
        self.sock = socket.create_connection((HOST, PORT), timeout=60)
        self.req = 0
        self.send(3, password)

    def send(self, kind, body):
        self.req += 1
        data = struct.pack("<ii", self.req, kind) + body.encode() + b"\x00\x00"
        self.sock.sendall(struct.pack("<i", len(data)) + data)
        length = struct.unpack("<i", self.recv(4))[0]
        payload = self.recv(length)
        return payload[8:-2].decode(errors="replace")

    def recv(self, n):
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                raise ConnectionError("closed")
            buf += chunk
        return buf

    def cmd(self, command):
        return self.send(2, command)


def is_block(r, x, y, z, block):
    return "passed" in r.cmd(f"execute if block {x} {y} {z} {block}").lower()


def top_stone(r, x, z, lo=-64, hi=319):
    """Highest y with stone, assuming solid stone below the surface (binary search)."""
    if not is_block(r, x, lo, z, "minecraft:stone"):
        return None
    while lo < hi:
        mid = (lo + hi + 1) // 2
        if is_block(r, x, mid, z, "minecraft:stone"):
            lo = mid
        else:
            hi = mid - 1
    return lo


def check(r):
    print("border:", r.cmd("worldborder get"))
    columns = {
        "spawn area": (0, 0), "east of spawn": (2000, 300), "west": (-6000, -1000),
        "near east map edge (inside)": (16370, 0), "past east map edge": (16400, 0),
        "near north pole (inside)": (0, -8180), "past north pole": (0, -8200),
    }
    for name, (x, z) in columns.items():
        r.cmd(f"forceload add {x} {z}")
    time.sleep(8)  # let the forced chunks generate
    for name, (x, z) in columns.items():
        h = top_stone(r, x, z)
        if h is None:
            air = is_block(r, x, -64, z, "minecraft:air") and is_block(r, x, 62, z, "minecraft:air")
            print(f"{name:30s} ({x:6d},{z:6d}): no stone; {'empty column (void)' if air else 'NOT empty'}")
            continue
        above = "water" if is_block(r, x, h + 1, z, "minecraft:water") else "air"
        sea = "water at y=62" if is_block(r, x, 62, z, "minecraft:water") else ("land" if h >= 62 else "air at y=62!")
        print(f"{name:30s} ({x:6d},{z:6d}): top stone y={h:4d}, above: {above:5s}, {sea}")
    # nothing but stone and water: sample some blocks at spawn for anything else
    others = 0
    for y in range(-64, 120, 8):
        if not (is_block(r, 0, y, 0, "minecraft:stone") or is_block(r, 0, y, 0, "minecraft:water") or is_block(r, 0, y, 0, "minecraft:air")):
            others += 1
    print("non stone/water/air blocks in spawn column:", others)


if __name__ == "__main__":
    r = Rcon()
    if sys.argv[1] == "check":
        check(r)
    else:
        print(r.cmd(" ".join(sys.argv[1:])))
