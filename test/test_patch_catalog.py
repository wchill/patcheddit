import json
from pathlib import Path
import tempfile
import unittest

from scripts import build_patch_catalog as tool

ROOT = Path(__file__).resolve().parents[1]


class PatchCatalogTest(unittest.TestCase):
    def test_includes_every_named_patch_under_each_compatible_package(self):
        metadata = json.loads((ROOT / "patches-list.json").read_text())
        with tempfile.TemporaryDirectory() as temp:
            output = Path(temp)
            tool.build(ROOT / "patches-list.json", ROOT / "site", output)
            home = (output / "index.html").read_text()
            apps = dict(tool.catalog(metadata))
            for package, _ in apps.items():
                self.assertIn(f'href="apps/{package}.html"', home)
            pages = {path.stem: path.read_text() for path in (output / "apps").glob("*.html")}
            for patch in metadata["patches"]:
                if patch.get("name"):
                    for app in patch["compatiblePackages"]:
                        self.assertIn(f">{tool.escape(patch['name'])}</a>", pages[app["packageName"]])

    def test_options_and_compatibility_are_rendered_as_text(self):
        patch = {
            "name": 'Example <script>',
            "description": "A & B",
            "default": False,
            "options": [
                {"key": "flag", "required": True, "default": False, "values": {"No": False}},
            ],
        }
        targets = tool.version_targets({"targets": [
            {"version": None, "isExperimental": True, "minSdk": 30},
            {"version": "1.2", "versionCodes": [42]},
        ]})
        used_ids = set()
        card = tool.patch_card(patch, targets, used_ids)
        duplicate = tool.patch_card(patch, targets, used_ids)
        self.assertIn("Example &lt;script&gt;", card)
        self.assertIn("A &amp; B", card)
        self.assertIn("Opt-in", card)
        self.assertIn("Default: <code>false</code>", card)
        self.assertIn("Choices: No: <code>false</code>", card)
        self.assertIn("No version pinned · Experimental · Android API 30+", card)
        self.assertIn("1.2 (version codes: 42)", card)
        self.assertIn('id="patch-example-script-2"', duplicate)

    def test_recordings_are_package_specific_and_show_bundle_provenance(self):
        record = {"device": "Pixel 9", "android": "17", "bundle": "2.5.0-dev.4",
                  "app_version": "1.14.4", "date": "2026-11-21"}
        package = "com.rubenmayayo.reddit"
        mismatch = tool.recording_section(package, record, "2.5.0")
        self.assertIn("Recorded on a different bundle version", mismatch)
        self.assertIn(f'src="../recordings/{package}.mp4"', mismatch)
        self.assertIn("Recorded test passed", tool.recording_section(package, record, record["bundle"]))
        self.assertNotIn("<video", tool.recording_section(package, None, "2.5.0"))


if __name__ == "__main__":
    unittest.main()
