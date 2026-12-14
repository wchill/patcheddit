#!/usr/bin/env python3
"""Build the static Patcheddit catalog from the checked-in release metadata."""

import argparse
from html import escape
from itertools import groupby
import json
from pathlib import Path
import re
import shutil
from urllib.parse import quote

ROOT = Path(__file__).resolve().parents[1]
PROJECT = "https://github.com/wchill/patcheddit"
GUIDE = f"{PROJECT}#-get-started"
SETTINGS_TEST = f"{PROJECT}/blob/main/test/record_settings_e2e.py"


def version_targets(compatibility):
    rows = []
    for target in compatibility.get("targets") or []:
        notes = [
            "Experimental" if target.get("isExperimental") else "",
            f"Android API {target['minSdk']}+" if target.get("minSdk") else "",
            target.get("description"),
        ]
        label = target.get("version") or "No version pinned"
        codes = target.get("versionCodes")
        if codes:
            label += " (version codes: " + ", ".join(map(str, codes)) + ")"
        rows.append((label, tuple(filter(None, notes))))
    return list(dict.fromkeys(rows)) or [("No version pinned", ())]


def catalog(metadata):
    apps = {}
    for patch in metadata["patches"]:
        if not patch.get("name"):
            continue
        compatible = patch.get("compatiblePackages")
        if not compatible:
            raise ValueError(f"No named app targets for {patch['name']}")
        for app in compatible:
            package = app["packageName"]
            if not re.fullmatch(r"[a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+", package):
                raise ValueError(f"Invalid package name: {package!r}")
            entry = apps.setdefault(package, {"name": app.get("name") or package, "patches": [], "versions": set()})
            targets = version_targets(app)
            entry["patches"].append((patch, targets))
            entry["versions"].update(label for label, _ in targets)
    return sorted(apps.items(), key=lambda item: (item[1]["name"].casefold(), item[0]))


def page(title, body, base=""):
    return f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="description" content="Explore Patcheddit patches, compatible apps and real-device test recordings.">
  <title>{escape(title)}</title>
  <link rel="stylesheet" href="{base}catalog.css">
  <script defer src="{base}filter.js"></script>
</head>
<body>
  <a class="skip" href="#main">Skip to content</a>
  <header class="site-header wrap">
    <a class="wordmark" href="{base}index.html"><span aria-hidden="true">P</span> Patcheddit</a>
    <nav aria-label="Project links"><a href="{GUIDE}">Install guide</a><a href="{PROJECT}">GitHub</a></nav>
  </header>
  <main class="wrap" id="main">
    {body}
  </main>
  <footer class="wrap">Patcheddit is an independent patch bundle for Morphe.</footer>
</body>
</html>
"""


def home(apps, version, records, patch_count):
    cards = []
    for package, app in apps:
        count = len(app["patches"])
        targets = " · ".join(sorted(app["versions"]))
        recording = "Recording available" if package in records else "No recording yet"
        cards.append(f"""<li class="app-card" data-filter-item>
          <a href="apps/{package}.html">
            <h3>{escape(app['name'])}</h3>
            <p class="muted">{escape(targets)}</p>
            <span class="pill">{count} {'patch' if count == 1 else 'patches'}</span>
            <span class="record-status">{recording}</span>
            <code>{escape(package)}</code>
          </a>
        </li>""")
    return page("Patcheddit patch catalog", f"""
    <section class="hero">
      <p class="eyebrow">Morphe patch bundle · <a href="{PROJECT}/releases/tag/v{quote(version, safe='')}">v{escape(version)}</a></p>
      <h1>Patcheddit patch catalog</h1>
      <p>Find the patches for your app, compare supported versions and options, and watch tested flows on a real phone.</p>
      <p class="stats"><strong>{len(apps)}</strong> app variants <span aria-hidden="true">/</span>
        <strong>{patch_count}</strong> patches <span aria-hidden="true">/</span> <strong>{len(records)}</strong> with recordings</p>
    </section>
    <section aria-labelledby="apps">
      <h2 id="apps">Choose your app</h2>
      <p class="muted">“No version pinned” means the bundle doesn't specify a version, not that every version has been tested.</p>
      {search_field('Search apps', 'Filter by app or package name')}
      <ul class="app-grid" data-filter-list>{''.join(cards)}</ul>
    </section>""")


def search_field(label, placeholder):
    return f"""<div class="filter" data-filter hidden>
      <label for="filter-query">{label}</label>
      <input id="filter-query" type="search" placeholder="{placeholder}">
      <p class="muted" role="status"></p>
    </div>"""


def option_value(value):
    text = value if isinstance(value, str) else json.dumps(value, ensure_ascii=False)
    return f"<code>{escape(text)}</code>"


def options_list(options):
    if not options:
        return ""
    rows = []
    for option in options:
        title = option.get("title") or option["key"]
        default = option.get("default")
        choices = option.get("values")
        values = ""
        if choices:
            rendered = (f"{escape(label)}: {option_value(value)}" for label, value in choices.items())
            values = f"<div>Choices: {', '.join(rendered)}</div>"
        rows.append(f"""<dt>{escape(title)} <span class="pill">{'Required' if option['required'] else 'Optional'}</span></dt>
        <dd><p>{escape(option.get('description') or '')}</p>
          <code>{escape(option['key'])}</code> · Default: {option_value(default) if default is not None else 'Not set'}
          {values}
        </dd>""")
    return f"<details><summary>Patch-time options ({len(options)})</summary><dl>{''.join(rows)}</dl></details>"


def patch_card(patch, targets, used_ids):
    name = patch["name"]
    slug = "patch-" + re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")
    anchor = slug
    index = 2
    while anchor in used_ids:
        anchor = f"{slug}-{index}"
        index += 1
    used_ids.add(anchor)
    versions = "; ".join(escape(" · ".join((label, *notes))) for label, notes in targets)
    return f"""<article class="patch" id="{anchor}" data-filter-item>
      <div class="patch-heading"><h4><a href="#{anchor}">{escape(name)}</a></h4>
      <span class="pill">{'On by default' if patch['default'] else 'Opt-in'}</span></div>
      <p>{escape(patch.get('description') or 'No description provided.')}</p>
      <p class="muted">Targets: {versions}</p>
      {options_list(patch.get('options'))}
    </article>"""


def recording_section(package, recording, version):
    if not recording:
        return """<section class="evidence" aria-labelledby="recordings">
          <h2 id="recordings">Real-device recording</h2>
          <p>No recording for this app variant yet. Its patch listing comes from the release metadata, not from test results.</p>
        </section>"""
    status = "Recorded test passed"
    if recording["bundle"] != version:
        status += " · Recorded on a different bundle version"
    clip = f"../recordings/{package}.mp4"
    return f"""<section class="evidence" aria-labelledby="recordings">
      <video controls playsinline preload="none" aria-labelledby="recordings">
        <source src="{clip}" type="video/mp4">
      </video>
      <div>
        <p class="eyebrow">{status}</p>
        <h2 id="recordings">Open Patcheddit settings and verify the installed version</h2>
        <p>{escape(recording['device'])} · Android {escape(recording['android'])} ·
          App {escape(recording['app_version'])} · Bundle {escape(recording['bundle'])} ·
          <time datetime="{escape(recording['date'])}">{escape(recording['date'])}</time></p>
        <p>The test opens the Patcheddit entry in the app’s settings, opens About, verifies the app and bundle versions, and opens the bundled License notices. This silent recording covers that flow, not every patch or live service.</p>
        <p><a href="{clip}">Download MP4</a> · <a href="{SETTINGS_TEST}">Test source</a></p>
      </div>
    </section>"""


def category(entry):
    return entry[0].get("category") or "Other"


def app_page(package, app, version, records):
    patches = sorted(app["patches"], key=lambda entry: (category(entry).casefold(), category(entry),
                                                       entry[0]["name"].casefold()))
    groups = []
    used_ids = set()
    for name, entries in groupby(patches, key=category):
        groups.append(f"""<section class="patch-group" data-filter-group>
          <h3 class="category">{escape(name)}</h3>
          {''.join(patch_card(patch, targets, used_ids) for patch, targets in entries)}
        </section>""")
    return page(f"{app['name']} · Patcheddit", f"""
    <p class="back"><a href="../index.html">← All apps</a></p>
    <section class="hero app-hero">
      <p class="eyebrow">App guide · Bundle v{escape(version)}</p>
      <h1>{escape(app['name'])}</h1>
      <p><code>{escape(package)}</code> · {escape(' · '.join(sorted(app['versions'])))}</p>
      <p><a href="#patches">Browse {len(patches)} patches</a> · <a href="#recordings">Device evidence</a></p>
    </section>
    {recording_section(package, records.get(package), version)}
    <section aria-labelledby="patches">
      <h2 id="patches">Available patches</h2>
      {search_field('Search patches', 'Filter by patch, category, or option')}
      <div data-filter-list>{''.join(groups)}</div>
    </section>""", base="../")


def build(metadata_path, site, output):
    metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
    version = metadata["version"]
    apps = catalog(metadata)
    records = json.loads((site / "recordings.json").read_text(encoding="utf-8"))
    packages = dict(apps)
    for package, recording in records.items():
        if package not in packages:
            raise ValueError(f"Recording has no app in the catalog: {package}")
        if any(not recording.get(field) for field in ("device", "android", "app_version", "bundle", "date")):
            raise ValueError(f"Recording metadata is incomplete: {package}")
        clip = site / "recordings" / f"{package}.mp4"
        if not clip.is_file() or clip.stat().st_size == 0:
            raise ValueError(f"Recording is missing or empty: {clip}")

    (output / "apps").mkdir(parents=True, exist_ok=True)
    (output / "index.html").write_text(
        home(apps, version, records, sum(bool(patch.get("name")) for patch in metadata["patches"])),
        encoding="utf-8",
    )
    for package, app in apps:
        (output / "apps" / f"{package}.html").write_text(app_page(package, app, version, records), encoding="utf-8")
    for asset in ("catalog.css", "filter.js"):
        shutil.copyfile(site / asset, output / asset)
    (output / "recordings").mkdir(exist_ok=True)
    for package in records:
        clip = f"{package}.mp4"
        shutil.copyfile(site / "recordings" / clip, output / "recordings" / clip)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--metadata", type=Path, default=ROOT / "patches-list.json")
    parser.add_argument("--output", type=Path, default=ROOT / "build" / "patch-catalog")
    args = parser.parse_args()
    build(args.metadata, ROOT / "site", args.output)
