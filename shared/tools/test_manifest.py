"""manifest.py 단위 테스트: python -m unittest discover -s shared/tools"""
import copy
import json
import tempfile
import unittest
from pathlib import Path

import manifest

EXAMPLE = Path(__file__).resolve().parent.parent / "manifest.example.json"


class ValidateTest(unittest.TestCase):
    def setUp(self):
        self.good = json.loads(EXAMPLE.read_text(encoding="utf-8"))

    def errors(self, mutate):
        data = copy.deepcopy(self.good)
        mutate(data)
        return manifest.validate(data)

    def test_example_is_valid(self):
        self.assertEqual(manifest.validate(self.good), [])

    def test_path_characters_in_name_rejected(self):
        for bad in ("../mayhem.jar", "mods/mayhem.jar", "..\\x.jar", "a..b.jar", "mayhem.zip", ".hidden.jar"):
            with self.subTest(name=bad):
                self.assertTrue(self.errors(lambda d: d["files"][0].__setitem__("name", bad)))

    def test_http_url_rejected(self):
        self.assertTrue(self.errors(lambda d: d["files"][0].__setitem__("url", "http://example.com/x.jar")))

    def test_uppercase_hash_rejected(self):
        self.assertTrue(self.errors(lambda d: d["files"][0].__setitem__("sha256", "A" * 64)))

    def test_exactly_one_mod_file(self):
        self.assertTrue(self.errors(lambda d: d["files"][1].__setitem__("type", "mod")))
        self.assertTrue(self.errors(lambda d: d["files"].pop(0)))

    def test_duplicate_names_rejected(self):
        self.assertTrue(self.errors(lambda d: d["files"][1].__setitem__("name", d["files"][0]["name"])))

    def test_version_and_unknown_fields(self):
        self.assertTrue(self.errors(lambda d: d.__setitem__("version", "1.0")))
        self.assertTrue(self.errors(lambda d: d.__setitem__("extra", 1)))
        self.assertTrue(self.errors(lambda d: d.__setitem__("schemaVersion", 2)))
        self.assertTrue(self.errors(lambda d: d["files"][0].__setitem__("size", True)))


class GenerateTest(unittest.TestCase):
    def test_generate_hashes_real_files_and_verifies(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            (folder / "mayhem-0.1.0.jar").write_bytes(b"mod bytes")
            (folder / "fabric-api-0.169.3+26.4.jar").write_bytes(b"api bytes")
            out = folder / "manifest.json"
            code = manifest.main(["generate", "--version", "0.1.0", "--minecraft", "26.4", "--fabric-loader", "0.20.1",
                                  "--url-base", "https://example.invalid/releases/download/v0.1.0/",
                                  "--mod", str(folder / "mayhem-0.1.0.jar"),
                                  "--dependency", str(folder / "fabric-api-0.169.3+26.4.jar"), "https://example.invalid/api.jar",
                                  "--out", str(out)])
            self.assertEqual(code, 0)
            data = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual(data["files"][0]["url"], "https://example.invalid/releases/download/v0.1.0/mayhem-0.1.0.jar")
            self.assertEqual(data["files"][0]["sha256"], manifest.sha256_of(folder / "mayhem-0.1.0.jar"))
            self.assertEqual(manifest.verify_files(data, folder), [])
            (folder / "mayhem-0.1.0.jar").write_bytes(b"tampered")
            self.assertTrue(manifest.verify_files(data, folder))


if __name__ == "__main__":
    unittest.main()
