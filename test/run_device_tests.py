#!/usr/bin/env python3
"""Run native fixture suites inside installed, Morphe-signed Android apps."""

import argparse
import json
import shlex
import os
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent
ANDROID = "http://schemas.android.com/apk/res/android"
INSTRUMENTATION = "app.patcheddit.fixture"
ET.register_namespace("android", ANDROID)


def run(*command: str) -> str:
    result = subprocess.run(command, check=True, text=True, capture_output=True)
    return result.stdout + result.stderr


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--build-tools", default="36.1.0")
    parser.add_argument("--platform", default="android-36")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--package", action="append", required=True)
    parser.add_argument("--suite", required=True)
    parser.add_argument("--source", type=Path, action="append", required=True)
    parser.add_argument("--asset", type=Path, action="append", default=[])
    parser.add_argument("--keystore", type=Path,
                        help="PKCS12 test key (Morphe password); defaults to .cache/device-signers/PACKAGE.p12")
    parser.add_argument("--arg", action="append", default=[], metavar="KEY=VALUE")
    parser.add_argument("--synthetic-ime", action="store_true",
                        help="Use the included dictionary-free fixture IME; restore all original IME settings before uninstall")
    args = parser.parse_args()
    if args.synthetic_ime and len(args.package) != 1:
        parser.error("--synthetic-ime requires exactly one target package")
    tools = args.sdk / "build-tools" / args.build_tools
    android = args.sdk / "platforms" / args.platform / "android.jar"
    libraries = [android]
    mock = android.parent / "optional" / "android.test.mock.jar"
    if mock.is_file():
        libraries.append(mock)
    output = ROOT / "output" / "device-tests"
    classes = output / args.suite / "classes"
    dex = output / args.suite / "dex"
    classes.mkdir(parents=True, exist_ok=True)
    dex.mkdir(parents=True, exist_ok=True)
    sources = [ROOT / "device" / "PatchedditInstrumentation.java", *args.source]
    if args.synthetic_ime:
        sources.extend([ROOT / "device" / "FixtureInputMethodService.java", ROOT / "device" / "FixtureGifProvider.java"])
    sources = list(dict.fromkeys(sources))
    run("javac", "--release", "17", "-cp", os.pathsep.join(map(str, libraries)), "-d", str(classes),
        *(str(path) for path in sources))
    run(str(tools / "d8"), *(argument for library in libraries for argument in ("--lib", str(library))),
        "--output", str(dex),
        *(str(path) for path in classes.rglob("*.class")))
    adb = ["adb", "-s", args.serial]
    run(*adb, "shell", "svc", "power", "stayon", "true")
    run(*adb, "shell", "input", "keyevent", "KEYCODE_WAKEUP")
    extras = []
    for argument in args.arg:
        key, value = argument.split("=", 1)
        extras.extend(("-e", key, value))
    installed = False
    ime_state = None
    ime_state_path = output / "fixture-ime-state.json"
    try:
        for package in args.package:
            manifest = ET.Element("manifest", {"package": INSTRUMENTATION})
            ET.SubElement(manifest, "uses-sdk", {
                f"{{{ANDROID}}}minSdkVersion": "23",
                f"{{{ANDROID}}}targetSdkVersion": "36",
            })
            application = ET.SubElement(manifest, "application", {
                f"{{{ANDROID}}}label": "Patcheddit fixtures",
                f"{{{ANDROID}}}debuggable": "true",
            })
            resources = []
            if args.synthetic_ime:
                ET.SubElement(application, "provider", {
                    f"{{{ANDROID}}}name": f"{INSTRUMENTATION}.FixtureGifProvider",
                    f"{{{ANDROID}}}authorities": INSTRUMENTATION + ".content",
                    f"{{{ANDROID}}}exported": "false",
                    f"{{{ANDROID}}}grantUriPermissions": "true",
                })
                service = ET.SubElement(application, "service", {
                    f"{{{ANDROID}}}name": f"{INSTRUMENTATION}.FixtureInputMethodService",
                    f"{{{ANDROID}}}exported": "true",
                    f"{{{ANDROID}}}permission": "android.permission.BIND_INPUT_METHOD",
                })
                intent = ET.SubElement(service, "intent-filter")
                ET.SubElement(intent, "action", {f"{{{ANDROID}}}name": "android.view.InputMethod"})
                ET.SubElement(service, "meta-data", {
                    f"{{{ANDROID}}}name": "android.view.im",
                    f"{{{ANDROID}}}resource": "@xml/fixture_input_method",
                })
                resource_dir = output / "ime-res"
                (resource_dir / "xml").mkdir(parents=True, exist_ok=True)
                (resource_dir / "xml/fixture_input_method.xml").write_text(
                    '<input-method xmlns:android="http://schemas.android.com/apk/res/android" '
                    'android:supportsSwitchingToNextInputMethod="true">'
                    '<subtype android:imeSubtypeLocale="en_US" android:imeSubtypeMode="keyboard" '
                    'android:isAsciiCapable="true"/></input-method>')
                compiled = output / "fixture-ime-res.zip"
                run(str(tools / "aapt2"), "compile", "--dir", str(resource_dir), "-o", str(compiled))
                resources = ["-R", str(compiled)]
            ET.SubElement(application, "uses-library", {
                f"{{{ANDROID}}}name": "android.test.mock",
                f"{{{ANDROID}}}required": "false",
            })
            ET.SubElement(manifest, "instrumentation", {
                f"{{{ANDROID}}}name": f"{INSTRUMENTATION}.PatchedditInstrumentation",
                f"{{{ANDROID}}}targetPackage": package,
            })
            manifest_path = output / "AndroidManifest.xml"
            ET.ElementTree(manifest).write(manifest_path, encoding="utf-8", xml_declaration=True)
            unsigned = output / "fixture-unsigned.apk"
            signed = output / "fixture.apk"
            run(str(tools / "aapt2"), "link", "-I", str(android),
                "--manifest", str(manifest_path), *resources, "-o", str(unsigned))
            with zipfile.ZipFile(unsigned, "a") as apk:
                apk.write(dex / "classes.dex", "classes.dex")
                for asset in args.asset:
                    apk.write(asset, "assets/" + asset.name)
            run(str(tools / "zipalign"), "-f", "-p", "4", str(unsigned), str(signed))
            run(str(tools / "apksigner"), "sign", "--ks",
                str(args.keystore or ROOT / ".cache" / "device-signers" / f"{package}.p12"),
                "--ks-pass", "pass:Morphe", "--key-pass", "pass:Morphe", str(signed))
            if installed:
                run(*adb, "uninstall", INSTRUMENTATION)
                installed = False
            run(*adb, "install", "--no-incremental", "-r", str(signed))
            installed = True
            if args.synthetic_ime:
                if ime_state_path.exists():
                    pending = json.loads(ime_state_path.read_text())
                    if pending["serial"] != args.serial:
                        raise RuntimeError("Pending fixture IME restoration belongs to another device")
                    for key, value in pending["settings"].items():
                        run(*adb, "shell", "settings", "delete" if value == "null" else "put",
                            "secure", key, *([] if value == "null" else [shlex.quote(value)]))
                    run(*adb, "shell", "ime", "set", pending["settings"]["default_input_method"])
                    ime_state_path.unlink()
                ime_state = {key: run(*adb, "shell", "settings", "get", "secure", key).strip()
                             for key in ("default_input_method", "enabled_input_methods", "selected_input_method_subtype",
                                         "input_methods_subtype_history")}
                if ime_state["default_input_method"] in ("", "null"):
                    raise RuntimeError("Cannot preserve the original default input method")
                ime_state_path.write_text(json.dumps({"serial": args.serial, "settings": ime_state}, indent=2) + "\n")
                component = INSTRUMENTATION + "/.FixtureInputMethodService"
                run(*adb, "shell", "ime", "enable", component)
                run(*adb, "shell", "ime", "set", component)
            result = run(*adb, "shell", "am", "instrument", "-r", "-w",
                         "-e", "suite", args.suite, *extras,
                         f"{INSTRUMENTATION}/.PatchedditInstrumentation")
            print(f"{package}: {result}", flush=True)
            if "INSTRUMENTATION_CODE: -1" not in result or "PASS " + package not in result:
                raise RuntimeError(f"Device fixture failed for {package}")
    finally:
        if ime_state is not None:
            run(*adb, "shell", "ime", "set", ime_state["default_input_method"])
            for key, value in ime_state.items():
                if value == "null":
                    run(*adb, "shell", "settings", "delete", "secure", key)
                else:
                    run(*adb, "shell", "settings", "put", "secure", key, shlex.quote(value))
            for key, value in ime_state.items():
                if run(*adb, "shell", "settings", "get", "secure", key).strip() != value:
                    raise RuntimeError("Original input-method setting was not restored: " + key)
            ime_state_path.unlink(missing_ok=True)
        if installed:
            print(run(*adb, "uninstall", INSTRUMENTATION), end="")


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        print(error.stdout or "", end="")
        print(error.stderr or "", end="")
        raise
