#!/usr/bin/env python3
"""Verify no DEX method in an APK or DEX file approaches the 65,535 code-unit boundary.

Usage::

    python tools/check_dex_method_limits.py app/build/outputs/apk/release/app-release.apk
    python tools/check_dex_method_limits.py app-release.apk --mapping mapping.txt --max-insns 32768

Exit codes:
    0 = all methods within limit
    1 = one or more methods exceed --max-insns
    2 = unreadable or invalid APK / DEX input
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import struct
import sys
import zipfile


DEFAULT_MAX_INSNS = 32768


@dataclass(frozen=True)
class DexMethodMetric:
    dex_name: str
    class_descriptor: str
    method_name: str
    insns_size: int
    registers_size: int
    tries_size: int

    @property
    def dotted_class(self) -> str:
        if self.class_descriptor.startswith("L") and self.class_descriptor.endswith(";"):
            return self.class_descriptor[1:-1].replace("/", ".")
        return self.class_descriptor


def _read_uleb128(data: bytes, offset: int) -> tuple[int, int]:
    result = 0
    shift = 0
    while True:
        if offset >= len(data):
            raise ValueError("Unexpected EOF while reading ULEB128")
        byte = data[offset]
        offset += 1
        result |= (byte & 0x7F) << shift
        if (byte & 0x80) == 0:
            return result, offset
        shift += 7
        if shift > 35:
            raise ValueError("Malformed ULEB128 value")


def _decode_mutf8(raw: bytes) -> str:
    return raw.decode("utf-8", errors="replace")


def _read_string(data: bytes, string_ids_off: int, idx: int) -> str:
    (str_data_off,) = struct.unpack_from("<I", data, string_ids_off + idx * 4)
    _, pos = _read_uleb128(data, str_data_off)
    end = data.find(b"\x00", pos)
    if end < 0:
        end = len(data)
    return _decode_mutf8(data[pos:end])


def _read_type(data: bytes, type_ids_off: int, string_ids_off: int, type_idx: int) -> str:
    (descriptor_idx,) = struct.unpack_from("<I", data, type_ids_off + type_idx * 4)
    return _read_string(data, string_ids_off, descriptor_idx)


def parse_dex_methods(data: bytes, dex_name: str = "classes.dex") -> list[DexMethodMetric]:
    if len(data) < 0x70 or data[:4] != b"dex\n" or data[7:8] != b"\x00":
        raise ValueError(f"{dex_name}: not a valid DEX header")

    string_ids_size, string_ids_off = struct.unpack_from("<II", data, 56)
    type_ids_size, type_ids_off = struct.unpack_from("<II", data, 64)
    method_ids_size, method_ids_off = struct.unpack_from("<II", data, 88)
    class_defs_size, class_defs_off = struct.unpack_from("<II", data, 96)

    strings_cache: dict[int, str] = {}

    def get_string(idx: int) -> str:
        if idx >= string_ids_size:
            raise ValueError(f"{dex_name}: string index {idx} out of range")
        cached = strings_cache.get(idx)
        if cached is None:
            cached = _read_string(data, string_ids_off, idx)
            strings_cache[idx] = cached
        return cached

    def get_type(type_idx: int) -> str:
        if type_idx >= type_ids_size:
            raise ValueError(f"{dex_name}: type index {type_idx} out of range")
        (descriptor_idx,) = struct.unpack_from("<I", data, type_ids_off + type_idx * 4)
        return get_string(descriptor_idx)

    metrics: list[DexMethodMetric] = []
    for class_pos in range(class_defs_size):
        base = class_defs_off + class_pos * 32
        class_idx, _, _, _, _, _, class_data_off, _ = struct.unpack_from("<IIIIIIII", data, base)
        if class_data_off == 0:
            continue
        class_desc = get_type(class_idx)
        pos = class_data_off
        static_fields, pos = _read_uleb128(data, pos)
        instance_fields, pos = _read_uleb128(data, pos)
        direct_methods, pos = _read_uleb128(data, pos)
        virtual_methods, pos = _read_uleb128(data, pos)

        for _ in range(static_fields + instance_fields):
            _, pos = _read_uleb128(data, pos)
            _, pos = _read_uleb128(data, pos)

        for method_count in (direct_methods, virtual_methods):
            method_idx = 0
            for _ in range(method_count):
                diff, pos = _read_uleb128(data, pos)
                _, pos = _read_uleb128(data, pos)  # access_flags
                code_off, pos = _read_uleb128(data, pos)
                method_idx += diff
                if code_off == 0:
                    continue
                if method_idx >= method_ids_size:
                    raise ValueError(f"{dex_name}: method index {method_idx} out of range")
                _, _, name_idx = struct.unpack_from("<HHI", data, method_ids_off + method_idx * 8)
                method_name = get_string(name_idx)
                registers_size, _, _, tries_size, _, insns_size = struct.unpack_from("<HHHHII", data, code_off)
                metrics.append(
                    DexMethodMetric(
                        dex_name=dex_name,
                        class_descriptor=class_desc,
                        method_name=method_name,
                        insns_size=insns_size,
                        registers_size=registers_size,
                        tries_size=tries_size,
                    )
                )
    return metrics


def load_mapping(mapping_path: Path | None) -> tuple[dict[str, str], dict[tuple[str, str], set[str]]]:
    class_map: dict[str, str] = {}
    method_map: dict[tuple[str, str], set[str]] = {}
    if mapping_path is None or not mapping_path.is_file():
        return class_map, method_map

    current_obf_class: str | None = None
    with mapping_path.open("r", encoding="utf-8", errors="replace") as handle:
        for raw_line in handle:
            line = raw_line.rstrip("\r\n")
            if not line or line.lstrip().startswith("#"):
                continue
            if not line.startswith(" "):
                if " -> " in line and line.endswith(":"):
                    orig, obf = line[:-1].split(" -> ", 1)
                    current_obf_class = obf.strip()
                    class_map[current_obf_class] = orig.strip()
                else:
                    current_obf_class = None
                continue
            if current_obf_class is None or " -> " not in line or "(" not in line:
                continue
            left, obf_method = line.strip().split(" -> ", 1)
            sig_before_paren = left.split("(", 1)[0].strip()
            if ":" in sig_before_paren:
                sig_before_paren = sig_before_paren.rsplit(":", 1)[-1].strip()
            orig_method = sig_before_paren.split()[-1] if " " in sig_before_paren else sig_before_paren
            if "." in orig_method:
                continue
            method_map.setdefault((current_obf_class, obf_method.strip()), set()).add(orig_method)
    return class_map, method_map


def format_metric(
    metric: DexMethodMetric,
    class_map: dict[str, str],
    method_map: dict[tuple[str, str], set[str]],
) -> str:
    obf_class = metric.dotted_class
    orig_class = class_map.get(obf_class)
    orig_methods = sorted(method_map.get((obf_class, metric.method_name), set()))
    deobf = ""
    if orig_class:
        if orig_methods:
            joined = ", ".join(orig_methods[:3])
            if len(orig_methods) > 3:
                joined += ", ..."
            deobf = f" [{orig_class}.{joined}]"
        else:
            deobf = f" [{orig_class}]"
    return (
        f"{metric.insns_size:6d} units, {metric.registers_size:4d} regs, "
        f"{metric.tries_size:4d} tries | {metric.dex_name} {obf_class}.{metric.method_name}{deobf}"
    )


def scan_artifact(artifact_path: Path) -> list[DexMethodMetric]:
    if not artifact_path.is_file():
        raise FileNotFoundError(f"Artifact not found: {artifact_path}")
    if artifact_path.suffix.lower() == ".dex":
        return parse_dex_methods(artifact_path.read_bytes(), artifact_path.name)
    metrics: list[DexMethodMetric] = []
    with zipfile.ZipFile(artifact_path, "r") as archive:
        dex_entries = sorted(name for name in archive.namelist() if name.startswith("classes") and name.endswith(".dex"))
        if not dex_entries:
            raise ValueError(f"No classes*.dex entries found in {artifact_path}")
        for entry in dex_entries:
            metrics.extend(parse_dex_methods(archive.read(entry), entry))
    return metrics


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Check DEX method instruction sizes against safe ART bounds.")
    parser.add_argument("artifact", type=Path, help="Path to an APK or .dex file.")
    parser.add_argument("--max-insns", type=int, default=DEFAULT_MAX_INSNS,
                        help=f"Maximum allowed 16-bit code units per method (default: {DEFAULT_MAX_INSNS}).")
    parser.add_argument("--mapping", type=Path, default=None,
                        help="Optional R8 mapping.txt path to annotate obfuscated symbols.")
    parser.add_argument("--top", type=int, default=5, help="Number of largest methods to print (default: 5).")
    args = parser.parse_args(argv)

    try:
        metrics = scan_artifact(args.artifact)
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 2

    class_map, method_map = load_mapping(args.mapping)
    metrics.sort(key=lambda item: (-item.insns_size, -item.registers_size, item.dotted_class, item.method_name))

    print(f"Scanned {len(metrics)} DEX methods in {args.artifact} (limit={args.max_insns} code units).")
    for item in metrics[: max(args.top, 0)]:
        print("  top:", format_metric(item, class_map, method_map))

    violations = [item for item in metrics if item.insns_size > args.max_insns]
    if violations:
        print(f"FAIL: {len(violations)} method(s) exceed {args.max_insns} 16-bit code units:", file=sys.stderr)
        for item in violations:
            print("  violation:", format_metric(item, class_map, method_map), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
