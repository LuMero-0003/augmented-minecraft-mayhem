"""launcher_manifest.py 단위 테스트: python -m unittest discover -s shared/tools"""
import copy
import json
import tempfile
import unittest
from pathlib import Path

import launcher_manifest

EXAMPLE = Path(__file__).resolve().parent.parent / "launcher.example.json"


class LauncherManifestTest(unittest.TestCase):
    def setUp(self):
        self.good = json.loads(EXAMPLE.read_text(encoding="utf-8"))

    def errors(self, mutate):
        data = copy.deepcopy(self.good)
        mutate(data)
        return launcher_manifest.validate(data)

    def test_example_is_valid(self):
        self.assertEqual(launcher_manifest.validate(self.good), [])

    def test_bad_entries_rejected(self):
        cases = [
            lambda d: d["files"][0].__setitem__("name", "../x.exe"),
            lambda d: d["files"][0].__setitem__("name", "launcher.jar"),
            lambda d: d["files"][0].__setitem__("url", "http://x/y.exe"),
            lambda d: d["files"][0].__setitem__("sha256", "ABC"),
            lambda d: d["files"][1].__setitem__("type", "client"),
            lambda d: d.__setitem__("version", "1.1.0-beta"),
            lambda d: d.__setitem__("extra", 1),
            lambda d: d["files"][0].__setitem__("size", 0),
        ]
        for i, mutate in enumerate(cases):
            with self.subTest(case=i):
                self.assertTrue(self.errors(mutate))

    def test_generate_computes_hash(self):
        with tempfile.TemporaryDirectory() as tmp:
            exe = Path(tmp) / "Mayhem-Launcher.exe"
            exe.write_bytes(b"launcher")
            out = Path(tmp) / "launcher.json"
            code = launcher_manifest.main(["generate", "--version", "1.2.3", "--url-base", "https://h/r/",
                                           "--client", str(exe), "--out", str(out)])
            self.assertEqual(code, 0)
            data = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual(data["files"][0]["url"], "https://h/r/Mayhem-Launcher.exe")
            self.assertEqual(data["files"][0]["size"], 8)
            self.assertEqual(launcher_manifest.verify_files(data, Path(tmp)), [])


if __name__ == "__main__":
    unittest.main()
