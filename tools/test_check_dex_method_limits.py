#!/usr/bin/env python3
"""Unit tests for tools/check_dex_method_limits.py."""

from __future__ import annotations

from pathlib import Path
import struct
import tempfile
import unittest
import zipfile

import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_dex_method_limits as checker  # noqa: E402


def _encode_uleb128(value: int) -> bytes:
    out = bytearray()
    while True:
        byte = value & 0x7F
        value >>= 7
        if value:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def build_minimal_dex(insns_units: int, registers: int = 4, tries: int = 0) -> bytes:
    """Construct a minimal valid DEX 035 binary with one class and one method."""
    strings = ["La/B;", "foo", "V"]
    string_data = bytearray()
    string_data_offsets: list[int] = []
    # Header is 0x70 bytes; reserve space for ids after header.
    header_size = 0x70
    string_ids_off = header_size
    type_ids_off = string_ids_off + len(strings) * 4
    proto_ids_off = type_ids_off + 2 * 4
    method_ids_off = proto_ids_off + 12
    class_defs_off = method_ids_off + 8
    data_off = class_defs_off + 32

    cursor = data_off
    for text in strings:
        string_data_offsets.append(cursor)
        encoded = text.encode("utf-8")
        entry = _encode_uleb128(len(text)) + encoded + b"\x00"
        string_data.extend(entry)
        cursor += len(entry)

    # Align code_item to 4 bytes
    while cursor % 4 != 0:
        string_data.append(0)
        cursor += 1
    code_off = cursor
    code_header = struct.pack("<HHHHII", registers, 1, 0, tries, 0, insns_units)
    insns_bytes = b"\x00\x00" * insns_units
    code_item = code_header + insns_bytes
    cursor += len(code_item)

    class_data_off = cursor
    class_data = (
        _encode_uleb128(0)  # static_fields
        + _encode_uleb128(0)  # instance_fields
        + _encode_uleb128(0)  # direct_methods
        + _encode_uleb128(1)  # virtual_methods
        + _encode_uleb128(0)  # method_idx_diff
        + _encode_uleb128(0x0001)  # ACC_PUBLIC
        + _encode_uleb128(code_off)
    )
    cursor += len(class_data)

    buf = bytearray(cursor)
    # Header
    buf[0:8] = b"dex\n035\x00"
    struct.pack_into("<I", buf, 32, cursor)  # file_size
    struct.pack_into("<I", buf, 36, header_size)
    struct.pack_into("<I", buf, 40, 0x12345678)  # endian_tag
    struct.pack_into("<II", buf, 56, len(strings), string_ids_off)
    struct.pack_into("<II", buf, 64, 2, type_ids_off)
    struct.pack_into("<II", buf, 72, 1, proto_ids_off)
    struct.pack_into("<II", buf, 88, 1, method_ids_off)
    struct.pack_into("<II", buf, 96, 1, class_defs_off)
    struct.pack_into("<II", buf, 104, cursor - data_off, data_off)

    for i, off in enumerate(string_data_offsets):
        struct.pack_into("<I", buf, string_ids_off + i * 4, off)
    struct.pack_into("<I", buf, type_ids_off, 0)  # La/B;
    struct.pack_into("<I", buf, type_ids_off + 4, 2)  # V
    struct.pack_into("<III", buf, proto_ids_off, 2, 1, 0)
    struct.pack_into("<HHI", buf, method_ids_off, 0, 0, 1)  # La/B;.foo
    struct.pack_into("<IIIIIIII", buf, class_defs_off, 0, 1, 0xFFFFFFFF, 0, 0xFFFFFFFF, 0, class_data_off, 0)

    buf[data_off : data_off + len(string_data)] = string_data
    buf[code_off : code_off + len(code_item)] = code_item
    buf[class_data_off : class_data_off + len(class_data)] = class_data
    return bytes(buf)


class CheckDexMethodLimitsTest(unittest.TestCase):
    def test_parses_method_metrics_and_enforces_threshold(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            apk = Path(tmp) / "test.apk"
            mapping = Path(tmp) / "mapping.txt"
            mapping.write_text(
                "com.example.Demo -> a.B:\n"
                "    10:20:void run():0:0 -> foo\n",
                encoding="utf-8",
            )
            with zipfile.ZipFile(apk, "w") as zf:
                zf.writestr("classes.dex", build_minimal_dex(insns_units=500, registers=12, tries=3))

            metrics = checker.scan_artifact(apk)
            self.assertEqual(len(metrics), 1)
            self.assertEqual(metrics[0].dotted_class, "a.B")
            self.assertEqual(metrics[0].method_name, "foo")
            self.assertEqual(metrics[0].insns_size, 500)
            self.assertEqual(metrics[0].registers_size, 12)
            self.assertEqual(metrics[0].tries_size, 3)

            self.assertEqual(checker.main([str(apk), "--max-insns", "500", "--mapping", str(mapping)]), 0)
            self.assertEqual(checker.main([str(apk), "--max-insns", "499", "--mapping", str(mapping)]), 1)


if __name__ == "__main__":
    unittest.main()
