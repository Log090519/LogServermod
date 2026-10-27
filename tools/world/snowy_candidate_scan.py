# -*- coding: utf-8 -*-
"""Search random Minecraft 26.2 seeds for a broad, balanced snowy massif.

Uses a private vanilla server copy and loopback RCON. It never changes the
server backup or the live Prism instance. Failed candidate worlds are logged
and removed; the first passing world is retained for review.
"""
from __future__ import annotations

import argparse
import json
import math
import os
import random
import statistics
import re
import shutil
import socket
import struct
import subprocess
import sys
import time
import zlib
import gzip
import zipfile
from pathlib import Path
from typing import Any

MIN_BUILD_Y = -64
DEFAULT_MIN_HEIGHT = 140
DEFAULT_MIN_PEAK_Y = 180
DEFAULT_MIN_HIGH_COLUMNS = 18000
DEFAULT_MIN_RELIEF = 35
CHUNK_RADIUS = 16  # 32x32 chunks = 512x512 blocks
FORCELOAD_TILE_CHUNKS = 8  # 64 chunks per tile; within vanilla's 256-chunk cap
LOCATE_COMMAND = "locate biome minecraft:snowy_slopes"
COORD_RE = re.compile(r"\[\s*(-?\d+)\s*,\s*(?:-?\d+|~)\s*,\s*(-?\d+)\s*\]")
ALT_COORD_RE = re.compile(r"x\s*=\s*(-?\d+).*?z\s*=\s*(-?\d+)", re.I)


def read_exact(sock: socket.socket, count: int) -> bytes:
    chunks = bytearray()
    while len(chunks) < count:
        part = sock.recv(count - len(chunks))
        if not part:
            raise ConnectionError("RCON 연결이 예상보다 일찍 닫혔습니다.")
        chunks.extend(part)
    return bytes(chunks)


class Rcon:
    def __init__(self, host: str, port: int, password: str, timeout: float = 8.0):
        self.sock = socket.create_connection((host, port), timeout=timeout)
        self.sock.settimeout(max(timeout, 120.0))
        self.next_id = 1
        self._send(3, password)
        req_id, _, _ = self._receive()
        if req_id == -1:
            self.sock.close()
            raise PermissionError("로컬 RCON 인증에 실패했습니다.")

    def _send(self, packet_type: int, body: str) -> int:
        packet_id = self.next_id
        self.next_id += 1
        payload = body.encode("utf-8") + b"\x00\x00"
        self.sock.sendall(struct.pack("<iii", len(payload) + 8, packet_id, packet_type) + payload)
        return packet_id

    def _receive(self) -> tuple[int, int, str]:
        length = struct.unpack("<i", read_exact(self.sock, 4))[0]
        if length < 10 or length > 8192:
            raise ValueError(f"잘못된 RCON 패킷 길이: {length}")
        payload = read_exact(self.sock, length)
        packet_id, packet_type = struct.unpack("<ii", payload[:8])
        body = payload[8:-2].decode("utf-8", "replace")
        return packet_id, packet_type, body

    def command(self, command: str) -> str:
        expected = self._send(2, command)
        packet_id, _, body = self._receive()
        if packet_id != expected:
            raise ConnectionError("RCON 응답 ID가 요청과 맞지 않습니다.")
        return body

    def close(self) -> None:
        try:
            self.sock.close()
        except OSError:
            pass


def choose_port(exclude: set[int]) -> int:
    while True:
        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        if port not in exclude:
            return port


def set_properties(path: Path, values: dict[str, str]) -> None:
    path.write_text(
        "# Temporary private terrain scanner settings\n"
        + "".join(f"{key}={value}\n" for key, value in values.items()),
        encoding="ascii",
    )


def prepare_runtime(source: Path, runtime: Path) -> None:
    required = [
        source / "minecraft-server.jar",
        source / "versions" / "26.2" / "server-26.2.jar",
        source / "libraries",
    ]
    missing = [str(p) for p in required if not p.exists()]
    if missing:
        raise FileNotFoundError("서버 백업에서 월드 생성 파일을 찾지 못했습니다: " + ", ".join(missing))

    runtime.mkdir(parents=True, exist_ok=True)
    if (runtime / "world").exists():
        raise RuntimeError(
            f"이전 실행의 월드가 남아 있어 보존했습니다: {runtime / 'world'}\n"
            "내용을 검토한 뒤 직접 옮기거나 지우고 다시 실행하세요."
        )

    jar_dst = runtime / "minecraft-server.jar"
    if not jar_dst.exists():
        shutil.copy2(required[0], jar_dst)

    version_src = source / "versions" / "26.2"
    version_dst = runtime / "versions" / "26.2"
    if not version_dst.exists():
        version_dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copytree(version_src, version_dst)

    lib_src = source / "libraries"
    lib_dst = runtime / "libraries"
    if not lib_dst.exists():
        shutil.copytree(lib_src, lib_dst)

    (runtime / "eula.txt").write_text("eula=true\n", encoding="ascii")


def parse_locate(output: str) -> tuple[int, int] | None:
    match = COORD_RE.search(output)
    if match:
        return int(match.group(1)), int(match.group(2))
    match = ALT_COORD_RE.search(output)
    if match:
        return int(match.group(1)), int(match.group(2))
    return None


def wait_for_rcon(process: subprocess.Popen, port: int, password: str, log_path: Path) -> Rcon:
    deadline = time.monotonic() + 120
    last_error: Exception | None = None
    while time.monotonic() < deadline:
        if process.poll() is not None:
            tail = log_path.read_text(encoding="utf-8", errors="replace")[-3000:]
            raise RuntimeError(f"임시 서버가 시작하지 못했습니다.\n{tail}")
        try:
            return Rcon("127.0.0.1", port, password, timeout=2.0)
        except (OSError, ConnectionError, PermissionError, ValueError) as exc:
            last_error = exc
            time.sleep(1)
    raise TimeoutError(f"임시 서버 RCON 시작 대기 시간 초과: {last_error}")


def run_candidate(runtime: Path, java: str, seed: int, attempt: int, log_path: Path) -> tuple[int, int] | None:
    server_port = choose_port(set())
    rcon_port = choose_port({server_port})
    password = os.urandom(18).hex()
    set_properties(runtime / "server.properties", {
        "server-ip": "127.0.0.1",
        "server-port": str(server_port),
        "level-name": "world",
        "level-seed": str(seed),
        "level-type": "minecraft\\:normal",
        "generate-structures": "true",
        "online-mode": "false",
        "enforce-secure-profile": "false",
        "white-list": "false",
        "enable-rcon": "true",
        "rcon.password": password,
        "rcon.port": str(rcon_port),
        "spawn-protection": "0",
        "view-distance": "2",
        "simulation-distance": "2",
        "max-tick-time": "120000",
        "motd": "Private snowy terrain scan",
    })

    with log_path.open("w", encoding="utf-8", errors="replace") as log:
        process = subprocess.Popen(
            [java, "-Duser.language=en", "-Duser.country=US", "-Xms512M", "-Xmx3G",
             "-jar", str(runtime / "minecraft-server.jar"), "nogui"],
            cwd=runtime,
            stdin=subprocess.DEVNULL,
            stdout=log,
            stderr=subprocess.STDOUT,
            creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
        )
        rcon: Rcon | None = None
        try:
            rcon = wait_for_rcon(process, rcon_port, password, log_path)
            located = rcon.command(LOCATE_COMMAND)
            coords = parse_locate(located)
            if coords is None:
                print(f"  snowy_slopes를 찾지 못함: {located.strip() or '(응답 없음)'}")
                return None

            x, z = coords
            cx, cz = x >> 4, z >> 4
            min_cx, max_cx = cx - CHUNK_RADIUS, cx + CHUNK_RADIUS - 1
            min_cz, max_cz = cz - CHUNK_RADIUS, cz + CHUNK_RADIUS - 1
            x1, z1 = min_cx * 16, min_cz * 16
            x2, z2 = (max_cx + 1) * 16 - 1, (max_cz + 1) * 16 - 1
            for tile_x in range(min_cx, max_cx + 1, FORCELOAD_TILE_CHUNKS):
                for tile_z in range(min_cz, max_cz + 1, FORCELOAD_TILE_CHUNKS):
                    tile_x2 = min(tile_x + FORCELOAD_TILE_CHUNKS - 1, max_cx)
                    tile_z2 = min(tile_z + FORCELOAD_TILE_CHUNKS - 1, max_cz)
                    tx1, tz1 = tile_x * 16, tile_z * 16
                    tx2, tz2 = (tile_x2 + 1) * 16 - 1, (tile_z2 + 1) * 16 - 1
                    area_result = rcon.command(f"forceload add {tx1} {tz1} {tx2} {tz2}")
                    if "error" in area_result.lower() or "failed" in area_result.lower():
                        raise RuntimeError("후보 주변 청크를 생성하지 못했습니다: " + area_result.strip())
                    rcon.command("save-all flush")
                    rcon.command(f"forceload remove {tx1} {tz1} {tx2} {tz2}")
            print(f"  설산 좌표 ({x}, {z}), 주변 512×512블록 지형 생성 완료")
            return coords
        finally:
            if rcon is not None:
                try:
                    rcon.command("stop")
                except Exception:
                    pass
                rcon.close()
            elif process.poll() is None:
                process.terminate()
            try:
                process.wait(timeout=120)
            except subprocess.TimeoutExpired:
                process.terminate()
                try:
                    process.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()


def nbt(data: bytes) -> dict[str, Any]:
    pos = 0

    def rd(count: int) -> bytes:
        nonlocal pos
        part = data[pos:pos + count]
        if len(part) != count:
            raise ValueError("잘린 NBT 데이터")
        pos += count
        return part

    def name() -> str:
        return rd(struct.unpack(">H", rd(2))[0]).decode("utf-8", "replace")

    def payload(tag: int) -> Any:
        if tag == 1: return struct.unpack(">b", rd(1))[0]
        if tag == 2: return struct.unpack(">h", rd(2))[0]
        if tag == 3: return struct.unpack(">i", rd(4))[0]
        if tag == 4: return struct.unpack(">q", rd(8))[0]
        if tag == 5: return struct.unpack(">f", rd(4))[0]
        if tag == 6: return struct.unpack(">d", rd(8))[0]
        if tag == 7:
            count = struct.unpack(">i", rd(4))[0]
            rd(count)
            return None
        if tag == 8: return name()
        if tag == 9:
            element_tag = rd(1)[0]
            count = struct.unpack(">i", rd(4))[0]
            return [payload(element_tag) for _ in range(count)]
        if tag == 10:
            result = {}
            while True:
                child_tag = rd(1)[0]
                if child_tag == 0:
                    return result
                key = name()
                result[key] = payload(child_tag)
        if tag == 11:
            count = struct.unpack(">i", rd(4))[0]
            return list(struct.unpack(f">{count}i", rd(4 * count)))
        if tag == 12:
            count = struct.unpack(">i", rd(4))[0]
            return list(struct.unpack(f">{count}q", rd(8 * count)))
        raise ValueError(f"지원하지 않는 NBT 태그: {tag}")

    root_tag = rd(1)[0]
    name()
    root = payload(root_tag)
    if not isinstance(root, dict):
        raise ValueError("청크 NBT 루트가 compound가 아닙니다.")
    return root


def unpack_padded(values: list[int], bits: int, count: int) -> list[int]:
    per_long = 64 // bits
    mask = (1 << bits) - 1
    out = []
    for index in range(count):
        word = values[index // per_long] & 0xFFFFFFFFFFFFFFFF
        out.append((word >> ((index % per_long) * bits)) & mask)
    return out


def read_chunk(region: bytes, cx: int, cz: int) -> dict[str, Any] | None:
    index = (cx & 31) + (cz & 31) * 32
    sector = int.from_bytes(region[index * 4:index * 4 + 3], "big")
    if sector == 0:
        return None
    start = sector * 4096
    length = struct.unpack(">I", region[start:start + 4])[0]
    compression = region[start + 4] & 0x7F
    compressed = region[start + 5:start + 4 + length]
    if compression == 2:
        raw = zlib.decompress(compressed)
    elif compression == 1:
        raw = gzip.decompress(compressed)
    elif compression == 3:
        raw = compressed
    else:
        raise ValueError(f"지원하지 않는 MCA 압축 형식: {compression}")
    return nbt(raw)


def region_dir_for(world: Path) -> Path:
    options = [
        world / "dimensions" / "minecraft" / "overworld" / "region",
        world / "region",
    ]
    for path in options:
        if path.is_dir():
            return path
    raise FileNotFoundError("월드 저장본에서 오버월드 region 폴더를 찾지 못했습니다.")


def scan_heights(world: Path, center: tuple[int, int], min_y: int) -> dict[str, Any]:
    x, z = center
    cx, cz = x >> 4, z >> 4
    min_cx, max_cx = cx - CHUNK_RADIUS, cx + CHUNK_RADIUS - 1
    min_cz, max_cz = cz - CHUNK_RADIUS, cz + CHUNK_RADIUS - 1
    x0, z0 = min_cx * 16, min_cz * 16
    x1, z1 = (max_cx + 1) * 16 - 1, (max_cz + 1) * 16 - 1
    regions: dict[tuple[int, int], bytes] = {}
    samples: dict[tuple[int, int], int] = {}
    peak: tuple[int, int, int] | None = None
    high_columns = 0
    region_dir = region_dir_for(world)

    for chunk_x in range(min_cx, max_cx + 1):
        for chunk_z in range(min_cz, max_cz + 1):
            region_key = chunk_x >> 5, chunk_z >> 5
            if region_key not in regions:
                path = region_dir / f"r.{region_key[0]}.{region_key[1]}.mca"
                if not path.exists():
                    continue
                regions[region_key] = path.read_bytes()
            chunk = read_chunk(regions[region_key], chunk_x, chunk_z)
            if not chunk:
                continue
            heightmap = chunk.get("Heightmaps", {}).get("WORLD_SURFACE")
            if not heightmap:
                continue
            heights = unpack_padded(heightmap, 9, 256)
            for local_z in range(16):
                world_z = chunk_z * 16 + local_z
                if not z0 <= world_z <= z1:
                    continue
                for local_x in range(16):
                    world_x = chunk_x * 16 + local_x
                    if not x0 <= world_x <= x1:
                        continue
                    y = heights[local_z * 16 + local_x] + MIN_BUILD_Y - 1
                    samples[(world_x, world_z)] = y
                    if y >= min_y:
                        high_columns += 1
                    if peak is None or y > peak[2]:
                        peak = (world_x, world_z, y)

    if peak is None:
        raise RuntimeError("생성한 후보 구역에서 저장된 지표 높이를 읽지 못했습니다.")
    edge_heights = [y for (sx, sz), y in samples.items()
                    if sx < x0 + 16 or sx > x1 - 16 or sz < z0 + 16 or sz > z1 - 16]
    edge_median = int(statistics.median(edge_heights)) if edge_heights else MIN_BUILD_Y
    relief = peak[2] - edge_median
    # Measure one connected elevated landform, so a distant ridge or a second
    # mountain cannot make a narrow candidate look broad in plan view.
    contour_y = max(min_y, edge_median + 35)
    elevated = {(sx, sz) for (sx, sz), sy in samples.items() if sy >= contour_y}
    largest: set[tuple[int, int]] = set()
    while elevated:
        seed = elevated.pop()
        component = {seed}
        stack = [seed]
        while stack:
            sx, sz = stack.pop()
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    neighbor = (sx + dx, sz + dz)
                    if neighbor in elevated:
                        elevated.remove(neighbor)
                        component.add(neighbor)
                        stack.append(neighbor)
        if len(component) > len(largest):
            largest = component
    if largest:
        land_x = [sx for sx, _ in largest]
        land_z = [sz for _, sz in largest]
        x_min, x_max, z_min, z_max = min(land_x), max(land_x), min(land_z), max(land_z)
        width_x, width_z = x_max - x_min + 1, z_max - z_min + 1
        aspect = max(width_x, width_z) / min(width_x, width_z)
        mid_x, mid_z = (x_min + x_max) // 2, (z_min + z_max) // 2
        quadrants = {
            "northwest": sum(sx <= mid_x and sz <= mid_z for sx, sz in largest),
            "northeast": sum(sx > mid_x and sz <= mid_z for sx, sz in largest),
            "southwest": sum(sx <= mid_x and sz > mid_z for sx, sz in largest),
            "southeast": sum(sx > mid_x and sz > mid_z for sx, sz in largest),
        }
    else:
        width_x = width_z = 0
        aspect = 999.0
        quadrants = {"northwest": 0, "northeast": 0, "southwest": 0, "southeast": 0}
    return {
        "center": {"x": x, "z": z},
        "bounds": {"x_min": x0, "x_max": x1, "z_min": z0, "z_max": z1},
        "max_surface": {"x": peak[0], "z": peak[1], "y": peak[2]},
        "columns_at_or_above_threshold": high_columns,
        "edge_median_y": edge_median,
        "peak_relief": relief,
        "landform_contour_y": contour_y,
        "landform_columns": len(largest),
        "landform_width_x": width_x,
        "landform_width_z": width_z,
        "landform_aspect_ratio": round(aspect, 3),
        "landform_quadrants": quadrants,
        "sample_count": len(samples),
        "_samples": samples,
    }


def write_preview(path: Path, result: dict[str, Any], min_y: int) -> None:
    try:
        from PIL import Image, ImageDraw
    except ImportError:
        return
    bounds = result["bounds"]
    x0, x1 = bounds["x_min"], bounds["x_max"]
    z0, z1 = bounds["z_min"], bounds["z_max"]
    samples: dict[tuple[int, int], int] = result["_samples"]
    img = Image.new("RGB", (x1 - x0 + 1, z1 - z0 + 1), (25, 34, 48))
    pixels = img.load()

    def color(y: int) -> tuple[int, int, int]:
        if y < 64: return (42, 74, 113)
        if y < 100: return (73, 116, 84)
        if y < 130: return (113, 128, 112)
        if y < 160: return (117, 147, 170)
        if y < 180: return (145, 181, 208)
        if y < 200: return (191, 218, 236)
        if y < 220: return (224, 237, 247)
        return (255, 255, 255)

    for (x, z), y in samples.items():
        shade = max(0.78, min(1.18, 1.0 + (y - samples.get((x, z - 1), y)) * 0.025))
        base = color(y)
        pixels[x - x0, z - z0] = tuple(max(0, min(255, int(c * shade))) for c in base)

    draw = ImageDraw.Draw(img)
    cx, cz = result["center"]["x"], result["center"]["z"]
    px, pz = cx - x0, cz - z0
    draw.ellipse((px - 4, pz - 4, px + 4, pz + 4), fill=(255, 80, 65), outline=(0, 0, 0))
    px, pz = result["max_surface"]["x"] - x0, result["max_surface"]["z"] - z0
    draw.ellipse((px - 4, pz - 4, px + 4, pz + 4), fill=(70, 255, 140), outline=(0, 0, 0))
    img.save(path)


def remove_temporary_world(runtime: Path) -> None:
    root = runtime.resolve()
    target = (runtime / "world").resolve()
    if target.parent != root or target.name != "world":
        raise RuntimeError(f"안전 확인 실패로 월드를 삭제하지 않았습니다: {target}")
    if target.exists():
        shutil.rmtree(target)


def append_history(path: Path, record: dict[str, Any]) -> None:
    with path.open("a", encoding="utf-8") as stream:
        stream.write(json.dumps(record, ensure_ascii=False) + "\n")


def enable_commands(level_dat: Path) -> None:
    """Set Data.allowCommands in level.dat while preserving all other NBT bytes."""
    raw = bytearray(gzip.decompress(level_dat.read_bytes()))
    pos = 0
    allow_offset: int | None = None
    data_end: int | None = None

    def rd(count: int) -> bytes:
        nonlocal pos
        part = raw[pos:pos + count]
        if len(part) != count:
            raise ValueError("level.dat NBT가 잘렸습니다.")
        pos += count
        return bytes(part)

    def read_string() -> str:
        return rd(struct.unpack(">H", rd(2))[0]).decode("utf-8", "replace")

    def skip(tag: int, path: tuple[str, ...] = ()) -> None:
        nonlocal allow_offset, data_end
        if tag == 1:
            if path == ("Data", "allowCommands"):
                allow_offset = pos
            rd(1)
        elif tag == 2: rd(2)
        elif tag == 3: rd(4)
        elif tag == 4: rd(8)
        elif tag == 5: rd(4)
        elif tag == 6: rd(8)
        elif tag == 7: rd(struct.unpack(">i", rd(4))[0])
        elif tag == 8: read_string()
        elif tag == 9:
            element = rd(1)[0]
            count = struct.unpack(">i", rd(4))[0]
            for _ in range(count):
                skip(element, path)
        elif tag == 10:
            while True:
                tag_offset = pos
                child = rd(1)[0]
                if child == 0:
                    if path == ("Data",):
                        data_end = tag_offset
                    return
                name = read_string()
                skip(child, path + (name,))
        elif tag == 11: rd(struct.unpack(">i", rd(4))[0] * 4)
        elif tag == 12: rd(struct.unpack(">i", rd(4))[0] * 8)
        else:
            raise ValueError(f"알 수 없는 level.dat NBT 태그: {tag}")

    root_tag = rd(1)[0]
    read_string()
    skip(root_tag)
    if allow_offset is not None:
        raw[allow_offset] = 1
    elif data_end is not None:
        name = b"allowCommands"
        raw[data_end:data_end] = b"\x01" + struct.pack(">H", len(name)) + name + b"\x01"
    else:
        raise ValueError("level.dat의 Data compound를 찾지 못했습니다.")

    temporary = level_dat.with_name(level_dat.name + ".tmp")
    temporary.write_bytes(gzip.compress(bytes(raw), mtime=0))
    os.replace(temporary, level_dat)


def set_level_name(level_dat: Path, level_name: str) -> None:
    """Set the Minecraft singleplayer list name in Data.LevelName."""
    encoded = level_name.encode("utf-8")
    if len(encoded) > 65535:
        raise ValueError("월드 표시 이름이 너무 깁니다.")
    raw = bytearray(gzip.decompress(level_dat.read_bytes()))
    pos = 0
    name_span: tuple[int, int] | None = None

    def rd(count: int) -> bytes:
        nonlocal pos
        part = raw[pos:pos + count]
        if len(part) != count:
            raise ValueError("level.dat NBT가 잘렸습니다.")
        pos += count
        return bytes(part)

    def read_string(path: tuple[str, ...]) -> None:
        nonlocal name_span
        length_offset = pos
        length = struct.unpack(">H", rd(2))[0]
        value_offset = pos
        value = rd(length)
        if path == ("Data", "LevelName"):
            name_span = (length_offset, value_offset + length)

    def skip(tag: int, path: tuple[str, ...] = ()) -> None:
        if tag == 1: rd(1)
        elif tag == 2: rd(2)
        elif tag == 3: rd(4)
        elif tag == 4: rd(8)
        elif tag == 5: rd(4)
        elif tag == 6: rd(8)
        elif tag == 7: rd(struct.unpack(">i", rd(4))[0])
        elif tag == 8: read_string(path)
        elif tag == 9:
            element = rd(1)[0]
            count = struct.unpack(">i", rd(4))[0]
            for _ in range(count): skip(element, path)
        elif tag == 10:
            while True:
                child = rd(1)[0]
                if child == 0: return
                child_name = rd(struct.unpack(">H", rd(2))[0]).decode("utf-8", "replace")
                skip(child, path + (child_name,))
        elif tag == 11: rd(struct.unpack(">i", rd(4))[0] * 4)
        elif tag == 12: rd(struct.unpack(">i", rd(4))[0] * 8)
        else: raise ValueError(f"알 수 없는 level.dat NBT 태그: {tag}")

    root_tag = rd(1)[0]
    rd(struct.unpack(">H", rd(2))[0])
    skip(root_tag)
    if name_span is None:
        raise ValueError("level.dat의 Data.LevelName을 찾지 못했습니다.")
    start, end = name_span
    raw[start:end] = struct.pack(">H", len(encoded)) + encoded
    temporary = level_dat.with_name(level_dat.name + ".tmp")
    temporary.write_bytes(gzip.compress(bytes(raw), mtime=0))
    os.replace(temporary, level_dat)

def main() -> int:
    parser = argparse.ArgumentParser(description="설산 원정용 Minecraft 26.2 후보 월드 자동 검색")
    parser.add_argument("--max-attempts", type=int, default=0,
                        help="최대 시드 시도 수 (기본 0: 후보를 찾을 때까지 계속)")
    parser.add_argument("--seed", type=int, default=None,
                        help="지정한 시드만 재생성해 재검토 (자동 탐색 대신 1회 실행)")
    parser.add_argument("--continuous", action="store_true",
                        help="통과 후보를 ZIP으로 보존한 뒤 멈추지 않고 다음 시드 탐색")
    parser.add_argument("--start-attempt", type=int, default=1,
                        help="표시할 후보 번호의 시작값 (기본: 1)")
    parser.add_argument("--min-y", type=int, default=DEFAULT_MIN_HEIGHT,
                        help="고지대 칸을 세는 절대 높이 (기본: 140)")
    parser.add_argument("--min-peak-y", type=int, default=DEFAULT_MIN_PEAK_Y,
                        help="주변 최고 지표 높이 (기본: 180)")
    parser.add_argument("--min-high-columns", type=int, default=DEFAULT_MIN_HIGH_COLUMNS,
                        help="기준 높이 이상인 칸 수 (기본: 18000)")
    parser.add_argument("--min-relief", type=int, default=DEFAULT_MIN_RELIEF,
                        help="주변보다 솟은 최소 높이 (기본: 70)")
    parser.add_argument("--java", default="java", help="Java 실행 파일 경로")
    args = parser.parse_args()
    if args.max_attempts < 0:
        parser.error("--max-attempts는 0 이상이어야 합니다.")
    if args.start_attempt < 1:
        parser.error("--start-attempt는 1 이상이어야 합니다.")
    if args.seed is not None and args.max_attempts == 0:
        args.max_attempts = 1

    script = Path(__file__).resolve()
    work_root = script.parents[3]
    source = work_root / "server_backup"
    runtime = work_root / "scanner_runtime"
    candidates = work_root / "snowy_candidates"
    candidates.mkdir(parents=True, exist_ok=True)
    prepare_runtime(source, runtime)

    java = shutil.which(args.java) or (args.java if Path(args.java).is_file() else None)
    if not java:
        raise FileNotFoundError(f"Java 실행 파일을 찾지 못했습니다: {args.java}")

    history = work_root / "snowy_scan_history.jsonl"
    attempt = args.start_attempt - 1
    while args.max_attempts == 0 or attempt < args.max_attempts:
        attempt += 1
        seed = args.seed if args.seed is not None else random.SystemRandom().randrange(-(1 << 63), 1 << 63)
        log_path = work_root / f"snowy_scan_{attempt:04d}.log"
        print(f"[{attempt}] 시드 {seed} 후보 월드 생성 중…", flush=True)
        try:
            center = run_candidate(runtime, java, seed, attempt, log_path)
            if center is None:
                append_history(history, {"attempt": attempt, "seed": seed, "result": "no_snowy_slopes"})
                remove_temporary_world(runtime)
                continue

            result = scan_heights(runtime / "world", center, args.min_y)
            passed = (result["max_surface"]["y"] >= args.min_peak_y
                      and result["columns_at_or_above_threshold"] >= args.min_high_columns
                      and result["peak_relief"] >= args.min_relief
                      and result["landform_width_x"] >= 240
                      and result["landform_width_z"] >= 240
                      and result["landform_aspect_ratio"] <= 1.5
                      and min(result["landform_quadrants"].values()) >= 5000)
            result.pop("_samples", None)
            record = {
                "attempt": attempt,
                "seed": seed,
                "biome": "minecraft:snowy_slopes",
                "min_y": args.min_y,
                "min_peak_y": args.min_peak_y,
                "min_high_columns": args.min_high_columns,
                "min_relief": args.min_relief,
                **result,
                "result": "pass" if passed else "shape_or_height_mismatch",
            }
            append_history(history, record)
            if not passed:
                print(f"  최고 Y={record['max_surface']['y']}, 고지대 {record['columns_at_or_above_threshold']}칸, 지형 폭 X/Z={record['landform_width_x']}/{record['landform_width_z']}블록, 종횡비 {record['landform_aspect_ratio']}, 4분면 최소 {min(record['landform_quadrants'].values())}칸 — 기준 미달, 다음 후보로 이동")
                remove_temporary_world(runtime)
                continue

            world_target = candidates / f"candidate_{attempt:04d}_{seed}"
            if world_target.exists():
                raise FileExistsError(f"후보 폴더가 이미 있습니다: {world_target}")
            shutil.move(str(runtime / "world"), str(world_target))
            enable_commands(world_target / "level.dat")
            set_level_name(world_target / "level.dat",
                           f"균형형 후보 {attempt:02d} - X{center[0]}, Z{center[1]}")
            report_path = world_target / "candidate.json"
            report_path.write_text(json.dumps(record, ensure_ascii=False, indent=2), encoding="utf-8")
            preview_path = world_target / "height_preview.png"
            # Re-scan the retained world to avoid holding the whole grid in memory across loop iterations.
            preview_data = scan_heights(world_target, center, args.min_y)
            write_preview(preview_path, preview_data, args.min_y)
            print("\n조건을 만족한 후보를 찾았습니다. 자동 검색을 멈춥니다.")
            print(f"  시드: {seed}")
            print(f"  snowy_slopes: X={center[0]}, Z={center[1]}")
            print(f"  주변 최고 지표: X={record['max_surface']['x']}, Y={record['max_surface']['y']}, Z={record['max_surface']['z']}")
            print(f"  평면 폭 X/Z: {record['landform_width_x']}/{record['landform_width_z']}블록 (각 ≥240)")
            print(f"  설산 종횡비: {record['landform_aspect_ratio']} (≤1.5)")
            print(f"  4분면 최소 고지대: {min(record['landform_quadrants'].values())}칸 (기준 5000)")
            print(f"  최고점 기준: Y≥{args.min_peak_y} (형태 검증용 하한)")
            print(f"  Y≥{args.min_y} 지표 칸: {record['columns_at_or_above_threshold']} (기준 {args.min_high_columns})")
            print(f"  주변 중앙 높이 대비: {record['peak_relief']}블록 (기준 {args.min_relief})")
            print("  명령어 사용: 켜짐")
            print(f"  월드 사본: {world_target}")
            print(f"  결과 파일: {report_path}")
            if preview_path.exists():
                print(f"  고도 미리보기: {preview_path}")
            if args.continuous:
                zip_path = candidates / f"균형형_후보_{attempt:02d}_X{center[0]}_Z{center[1]}_시드{seed}.zip"
                with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=1) as archive:
                    for file_path in world_target.rglob("*"):
                        if file_path.is_file():
                            archive.write(file_path, file_path.relative_to(world_target.parent))
                print(f"  다운로드 ZIP: {zip_path}")
                print("다음 시드 탐색을 이어갑니다.", flush=True)
                continue
            print("사용자가 검토할 때까지 이 후보에서 다음 작업은 진행하지 않습니다.")
            return 0
        except Exception as exc:
            append_history(history, {"attempt": attempt, "seed": seed, "result": "error", "error": str(exc)})
            if (runtime / "world").exists():
                remove_temporary_world(runtime)
            raise

    print(f"{args.max_attempts}개 후보 안에서 기준을 만족하는 월드를 찾지 못했습니다.")
    print(f"시도 기록: {history}")
    return 1


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except KeyboardInterrupt:
        print("\n사용자 중단. 현재 실행 중인 후보 월드는 보존됩니다.", file=sys.stderr)
        raise SystemExit(130)



