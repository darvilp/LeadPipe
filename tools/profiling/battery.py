#!/usr/bin/env python3
"""Capture aggregate counters from the opt-in LeadPipe battery debug build over ADB."""

import argparse
import collections
import json
import os
import secrets
import struct
import subprocess
import sys
import time
from pathlib import Path

PACKAGE = "InfinityLoop1309.NewPipeEnhanced.debug.allfeatures.energy"
APP_NAMESPACES = ("org.schabi.newpipe.", "us.shandian.giga.", "org.pipepipe.")


def hotspots(trace):
    """Attribute intervals between ART events to the deepest sampled client/extractor frame."""
    header, marker, records = trace.partition(b"*end\n")
    if not marker or not records.startswith(b"SLOW") or len(records) < 18:
        raise ValueError("unrecognized trace header")
    version, offset = struct.unpack_from("<HH", records, 4)
    if version != 3 or offset < 18 or offset > len(records):
        raise ValueError(f"unsupported ART trace version or offset ({version}, {offset})")
    if b"data-file-overflow=true" in header:
        raise ValueError("trace overflow, try a shorter capture")
    size = struct.unpack_from("<H", records, 16)[0]
    if size < 10 or (len(records) - offset) % size:
        raise ValueError("incomplete ART records")
    if b"clock=dual\n" not in header and b"clock=thread-cpu\n" not in header:
        raise ValueError("trace does not contain per-thread CPU time")

    methods = {}
    for line in header.partition(b"*methods\n")[2].decode(errors="replace").splitlines():
        fields = line.split("\t")
        if len(fields) >= 3:
            owner = fields[1].replace("/", ".")
            if owner.startswith("L") and owner.endswith(";"):
                owner = owner[1:-1]
            if owner.startswith(APP_NAMESPACES):
                methods[int(fields[0], 0)] = f"{owner}.{fields[2]}"
    # ART emits a stack difference, not a full frame list, on each sample.
    # The first and final partial interval of a thread have no reliable duration.
    stacks = collections.defaultdict(list)
    last = {}
    cpu = collections.Counter()
    for pos in range(offset, len(records), size):
        thread, event, now = struct.unpack_from("<HII", records, pos)
        stack = stacks[thread]
        if stack and now > last[thread] and stack[-1][1]:
            cpu[stack[-1][1]] += now - last[thread]
        last[thread] = now
        method, action = event & ~3, event & 3
        if action == 0:
            parent = stack[-1][1] if stack else None
            stack.append((method, methods.get(method, parent)))
        elif stack and stack[-1][0] == method:
            stack.pop()
        else:
            stack.clear()
    return [{"method": name, "estimated_cpu_ms": round(us / 1000, 3)}
            for name, us in cpu.most_common(15)]


def capture(serial, seconds, trace_path):
    def adb(*args):
        return subprocess.run(["adb", "-s", serial, *args], stdout=subprocess.PIPE,
                              check=True, timeout=45).stdout

    def read(name):
        return adb("exec-out", "run-as", PACKAGE, "cat", "cache/" + name)

    if not adb("exec-out", "run-as", PACKAGE, "id").startswith(b"uid="):
        raise RuntimeError("Install the batteryProfiling debug APK on this device first.")
    token = secrets.token_hex(8)
    reply = adb("shell", "am", "broadcast", "-a", PACKAGE + ".PROFILE", "-p", PACKAGE,
                "--ei", "seconds", str(seconds), "--es", "token", token,
                "--ez", "sample", str(bool(trace_path)).lower())
    if token.encode() not in reply:
        raise RuntimeError("Open LeadPipe Energy and check that another capture isn't running.")
    print(f"Capturing for {seconds} seconds. Keep the same workload.", file=sys.stderr)
    time.sleep(seconds)
    # Allow for a busy main thread. No periodic ADB queries during the measured window.
    for _ in range(15):
        try:
            report = json.loads(read("battery.json"))
            if report.get("token") == token:
                break
        except (ValueError, subprocess.CalledProcessError):
            pass
        time.sleep(1)
    else:
        raise RuntimeError("No matching report. Check for process restart or device sleep.")
    del report["token"]
    if report.get("elapsed_ms") and "process_cpu_ms" in report:
        report["cpu_ms_per_minute"] = round(
            report["process_cpu_ms"] * 60000 / report["elapsed_ms"], 1)
    if trace_path:
        if not report["sampled"]:
            raise RuntimeError("ART sampling failed. Try a capture without --trace.")
        trace = read("battery.trace")
        if not trace.startswith(b"*version"):
            raise RuntimeError("Could not read ART trace")
        with open(trace_path, "xb", opener=lambda path, flags: os.open(path, flags, 0o600)) as stream:
            stream.write(trace)
        try:
            report["hotspots"] = hotspots(trace)
        except ValueError as exc:
            report["trace_note"] = f"{exc}. Inspect the trace in Android Studio."
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="explicit device serial from adb devices")
    parser.add_argument("--seconds", type=int, default=30, help="5 to 1800 seconds, up to 60 for sampling")
    parser.add_argument("--trace", type=Path, help="also collect a private ART method sample at 10 ms")
    args = parser.parse_args()
    if not 5 <= args.seconds <= (60 if args.trace else 1800):
        parser.error("capture length out of range")
    if args.trace and args.trace.exists():
        parser.error("choose a new trace path")
    try:
        print(json.dumps(capture(args.serial, args.seconds, args.trace), indent=2))
    except (subprocess.SubprocessError, OSError, RuntimeError) as exc:
        parser.exit(1, f"Profile failed: {exc}\n")


if __name__ == "__main__":
    main()
