"""Validate a signed Android release against source metadata and a prior official APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import zipfile


def run(*command):
    result = subprocess.run(command, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if result.returncode:
        raise RuntimeError(result.stdout + result.stderr)
    return result.stdout


def elf_load_alignments(data):
    if data[:6] != b"\x7fELF\x02\x01":
        raise ValueError("Expected a little-endian 64-bit ELF library")
    offset = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    return [struct.unpack_from("<Q", data, position + 48)[0]
            for position in range(offset, offset + size * count, size)
            if struct.unpack_from("<I", data, position)[0] == 1]


def dex_execution_method_sizes(data):
    """Read code sizes without executing DEX, guarding the oversized coroutine regression."""
    def uleb(offset):
        value = shift = 0
        while True:
            byte = data[offset]
            offset += 1
            value |= (byte & 127) << shift
            if byte < 128:
                return value, offset
            shift += 7

    string_count, string_offset, type_count, type_offset = struct.unpack_from("<IIII", data, 56)
    strings = []
    for i in range(string_count):
        offset = struct.unpack_from("<I", data, string_offset + i * 4)[0]
        _, offset = uleb(offset)
        strings.append(data[offset:data.index(0, offset)].decode("utf-8", "replace"))
    types = [strings[struct.unpack_from("<I", data, type_offset + i * 4)[0]] for i in range(type_count)]
    _, method_offset, class_count, class_offset = struct.unpack_from("<IIII", data, 88)
    result = {}
    for i in range(class_count):
        offset = class_offset + i * 32
        class_index = struct.unpack_from("<I", data, offset)[0]
        descriptor = types[class_index]
        if descriptor not in {"Lcom/lianwenqi/app/agent/execution/AgentExecutionEngine;",
                              "Lcom/lianwenqi/app/agent/execution/AgentExecutionEngine$ExecutionRun;"}:
            continue
        offset = struct.unpack_from("<I", data, offset + 24)[0]
        counts = []
        for _ in range(4):
            count, offset = uleb(offset)
            counts.append(count)
        for _ in range(counts[0] + counts[1]):
            _, offset = uleb(offset)
            _, offset = uleb(offset)
        for count in counts[2:]:
            method = 0
            for _ in range(count):
                delta, offset = uleb(offset)
                method += delta
                _, offset = uleb(offset)
                code, offset = uleb(offset)
                name_index = struct.unpack_from("<I", data, method_offset + method * 8 + 4)[0]
                if code and strings[name_index] == "execute":
                    result[descriptor] = struct.unpack_from("<I", data, code + 12)[0]
    return result


def verify(root, sdk, java, apk, baseline):
    config = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
    name = re.search(r'versionName\s*=\s*"([^"]+)"', config).group(1)
    code = int(re.search(r"versionCode\s*=\s*(\d+)", config).group(1))
    tools = sdk / "build-tools/35.0.0"
    signer = tools / "lib/apksigner.jar"
    signed = run(str(java), "-jar", str(signer), "verify", "--verbose", "--print-certs", str(apk))
    original = run(str(java), "-jar", str(signer), "verify", "--print-certs", str(baseline))
    fingerprints = lambda text: re.findall(r"certificate SHA-256 digest: ([0-9a-f]+)", text)
    assert fingerprints(signed) and fingerprints(signed) == fingerprints(original), "Release signing certificate changed"
    assert "Verified using v2 scheme (APK Signature Scheme v2): true" in signed
    badging = run(str(tools / "aapt2.exe"), "dump", "badging", str(apk))
    assert f"package: name='com.lianwenqi.app' versionCode='{code}' versionName='{name}'" in badging
    assert "application-debuggable" not in badging, "Release is debuggable"
    assert "minSdkVersion:'26'" in badging and "targetSdkVersion:'35'" in badging
    run(str(tools / "zipalign.exe"), "-c", "-P", "16", "4", str(apk))
    head = run("git", "-C", str(root), "rev-parse", "HEAD").strip()
    with zipfile.ZipFile(apk) as archive:
        assert archive.testzip() is None, "APK ZIP CRC validation failed"
        libraries = [entry for entry in archive.namelist() if entry.startswith("lib/") and entry.endswith(".so")]
        assert libraries and {entry.split("/")[1] for entry in libraries} == {"arm64-v8a"}
        alignments = {entry: elf_load_alignments(archive.read(entry)) for entry in libraries}
        assert all(values and all(value >= 16384 and value % 16384 == 0 for value in values)
                   for values in alignments.values()), f"ELF libraries need 16 KiB alignment: {alignments}"
        assert archive.read("assets/manual.txt") == (root / "app/src/main/assets/manual.txt").read_bytes()
        provenance = {entry: archive.read(entry).decode("utf-8") for entry in archive.namelist()
                      if entry.endswith(("vcs-info.textproto", "version-control-info.textproto"))}
        assert provenance and all(head in text for text in provenance.values()), "APK VCS revision differs from HEAD"
        method_sizes = {name: size for entry in archive.namelist() if re.fullmatch(r"classes\d*\.dex", entry)
                        for name, size in dex_execution_method_sizes(archive.read(entry)).items()}
        assert method_sizes and all(size <= 65535 for size in method_sizes.values()), "Execution coroutine is too large"
    metadata_path = root / "app/build/outputs/apk/release/output-metadata.json"
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    assert metadata["applicationId"] == "com.lianwenqi.app"
    element, = metadata["elements"]
    assert element["versionName"] == name and element["versionCode"] == code
    assert element["outputFile"] == "app-release.apk"
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    return {"applicationId": "com.lianwenqi.app", "versionName": name, "versionCode": code,
            "bytes": apk.stat().st_size, "sha256": digest, "certificateSha256": fingerprints(signed),
            "gitHead": head, "gitDirty": bool(run("git", "-C", str(root), "status", "--porcelain")),
            "abi": "arm64-v8a", "minSdk": 26, "targetSdk": 35, "debuggable": False,
            "zipAlignment": 16384, "elfLoadAlignments": alignments,
            "executionMethodCodeUnits": method_sizes, "provenance": provenance}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--java", type=Path, required=True)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--baseline", type=Path, required=True)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    result = verify(args.root.resolve(), args.sdk.resolve(), args.java.resolve(), args.apk.resolve(), args.baseline.resolve())
    text = json.dumps(result, ensure_ascii=False, indent=2) + "\n"
    if args.output:
        args.output.write_text(text, encoding="utf-8")
    print(text, end="")
