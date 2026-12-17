#!/usr/bin/env python3
"""Verify the settings/About flow and collect a silent Android screen recording."""

import argparse
from datetime import date
import json
from pathlib import Path
import re
import subprocess
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]


class Device:
    def __init__(self, serial, user, package):
        self.adb = ["adb", "-s", serial]
        self.user = user
        self.package = package
        self.dump_path = f"/data/local/tmp/patcheddit-ui-{uuid.uuid4().hex}.xml"

    def run(self, *args):
        return subprocess.run(
            [*self.adb, *args], check=True, text=True, capture_output=True, timeout=30
        ).stdout.strip()

    def verify_user(self):
        if self.run("shell", "am", "get-current-user") != str(self.user):
            raise RuntimeError(f"Switch to test user {self.user} before recording")

    def ui(self):
        self.verify_user()
        self.run("shell", "rm", "-f", self.dump_path)
        dumped = self.run("shell", "uiautomator", "dump", self.dump_path)
        if self.dump_path not in dumped:
            return []
        root = ET.fromstring(self.run("shell", "cat", self.dump_path))
        return [node for node in root.iter("node") if node.get("package") == self.package]

    def find(self, label, prefix=False, scroll=False):
        for attempt in range(5):
            nodes = self.ui()
            for node in nodes:
                texts = (node.get("text", ""), node.get("content-desc", ""))
                if label in texts or (prefix and any(text.startswith(label) for text in texts)):
                    return node
            if scroll and nodes:
                bounds = max(
                    (list(map(int, re.findall(r"\d+", node.get("bounds", "")))) for node in nodes),
                    key=lambda box: (box[2] - box[0]) * (box[3] - box[1]),
                )
                left, top, right, bottom = bounds
                x, height = (left + right) // 2, bottom - top
                self.run("shell", "input", "swipe", str(x), str(top + height * 3 // 4),
                         str(x), str(top + height // 3), "420")
            elif attempt < 4:
                time.sleep(0.35)
        raise RuntimeError(f"{self.package}: could not find {label!r}")

    def tap(self, node):
        self.verify_user()
        left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
        self.run("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def exercise(device, bundle, app_version, entry, clip):
    # Start recording only after the app's Settings screen is confirmed.
    remote = f"/data/local/tmp/patcheddit-record-{uuid.uuid4().hex}.mp4"
    record = subprocess.Popen(
        [*device.adb, "shell", f"screenrecord --time-limit 90 {remote} & echo $!; wait"],
        text=True, stdout=subprocess.PIPE,
    )
    pid = ""
    try:
        try:
            pid = record.stdout.readline().strip()
            if not pid.isdecimal():
                raise RuntimeError("Pixel screenrecord did not start")
            time.sleep(1)
            device.tap(entry)
            device.tap(device.find("About Patcheddit", scroll=True))
            installed = device.find("Installed patches: ", prefix=True).get("text", "").splitlines()[0]
            if installed.removeprefix("Installed patches: ").removeprefix("v") != bundle:
                raise RuntimeError(f"Expected bundle {bundle}; device displayed {installed!r}")
            app = device.find("Patched app: ", prefix=True).get("text", "")
            if not app.endswith(f" {app_version}"):
                raise RuntimeError(f"Expected app version {app_version}; device displayed {app!r}")
            device.tap(device.find("Credits", scroll=True))
            device.tap(device.find("License notices", scroll=True))
            device.find("Patcheddit and its bundled components.", prefix=True)
            time.sleep(1)
            device.verify_user()
        finally:
            if record.poll() is None:
                if pid.isdecimal():
                    device.run("shell", "kill", "-2", pid)
                else:
                    record.terminate()
            try:
                status = record.wait(timeout=12)
            except subprocess.TimeoutExpired:
                record.kill()
                record.wait()
                raise
            finally:
                record.stdout.close()
            if status != 0:
                raise RuntimeError("Android screenrecord exited unsuccessfully")
        with tempfile.TemporaryDirectory() as temp:
            raw = Path(temp) / "raw.mp4"
            rendered = Path(temp) / "review.mp4"
            device.run("pull", remote, str(raw))
            subprocess.run(
                ["ffmpeg", "-hide_banner", "-loglevel", "error", "-i", str(raw), "-an",
                 "-vf", "scale=540:-2", "-c:v", "libx264", "-pix_fmt", "yuv420p",
                 "-crf", "24", "-movflags", "+faststart", str(rendered)],
                check=True, timeout=60,
            )
            clip.parent.mkdir(parents=True, exist_ok=True)
            clip.write_bytes(rendered.read_bytes())
    finally:
        device.run("shell", "rm", "-f", remote)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--user", type=int, required=True, help="Foreground account-free secondary Android user")
    parser.add_argument("--package", required=True)
    parser.add_argument("--bundle", required=True, help="Expected Patcheddit version without v")
    parser.add_argument("--output", type=Path, default=ROOT / "test" / "output" / "settings-e2e")
    args = parser.parse_args()
    if args.user <= 0:
        parser.error("Use a disposable secondary Android user, not the owner profile")
    release = json.loads((ROOT / "patches-list.json").read_text(encoding="utf-8"))
    packages = {app["packageName"] for patch in release["patches"] for app in patch["compatiblePackages"] or []}
    if args.package not in packages:
        parser.error("Package is not listed in patches-list.json")
    device = Device(args.serial, args.user, args.package)
    device.verify_user()
    package_info = device.run("shell", "dumpsys", "package", args.package)
    version = re.search(r"^\s*versionName=(.+)$", package_info, re.MULTILINE)
    if not version:
        raise RuntimeError(f"Cannot read the installed app version for {args.package}")
    app_version = version.group(1).strip()
    record = {
        "device": device.run("shell", "getprop", "ro.product.model"),
        "android": device.run("shell", "getprop", "ro.build.version.release"),
        "app_version": app_version,
        "bundle": args.bundle,
        "date": date.today().isoformat(),
    }
    try:
        entry = device.find("Patcheddit", scroll=True)
        exercise(device, args.bundle, app_version, entry, args.output / f"{args.package}.mp4")
    finally:
        device.run("shell", "rm", "-f", device.dump_path)
    (args.output / f"{args.package}.json").write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    print(f"PASS {args.package}: {app_version}, bundle {args.bundle}")


if __name__ == "__main__":
    main()
