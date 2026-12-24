"""Verifica seleção de canal e proteção contra colisões de APKs."""
import hashlib
import importlib.util
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location("package_update", Path(__file__).parents[1] / "scripts/package-update.py")
package = importlib.util.module_from_spec(spec)
spec.loader.exec_module(package)


class DistributionTest(unittest.TestCase):
    def test_b6_archive_checks_the_old_and_new_locations(self):
        spec = importlib.util.spec_from_file_location("package_lab", Path(__file__).parents[1] / "scripts/package-lab.py")
        lab = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(lab)
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            version = "0.13.9-b.6-lab.4"
            target = lab.archive_path(root, version, "a")
            self.assertEqual(target.parent, root / "Lab/Lab-b.6")
            self.assertEqual(lab.archive_path(root, "0.13.9-b.5-lab.1", "a").parent, root / "Lab")
            self.assertEqual(lab.archive_path(root, "0.13.9-b.7-lab.1", "a").parent, root / "Lab/Lab-b.7")
            target.parent.mkdir(parents=True)
            target.touch()
            for archived in (target, root / "Lab" / target.name):
                if archived != target:
                    target.rename(archived)
                self.assertEqual(lab.archive_path(root, version, "a"), archived)
                with self.assertRaises(SystemExit):
                    lab.archive_path(root, version, "b")

    def test_channel_and_version_must_agree(self):
        root = Path("/project")
        for channel, version, path in (
            ("beta", "1.2.3-b.1", "Beta-teste"),
            ("rc", "1.2.3-rc.2", "Beta-teste/Rc-estável"),
            ("release", "1.2.3", "Oficial-release"),
        ):
            with self.subTest(channel=channel):
                self.assertEqual(package.channel_for(channel, version, root), root / path)
        for channel, version in (("beta", "1.2.3.b.1"), ("beta", "1.2.3-b.0"),
                                 ("rc", "1.2.3-b.1"), ("release", "1.2.3-rc.1")):
            with self.subTest(channel=channel, version=version), self.assertRaises(SystemExit):
                package.channel_for(channel, version, root)

    def test_existing_distribution_is_not_replaced(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source, destination = root / "new.apk", root / "published.apk"
            source.write_bytes(b"new")
            destination.write_bytes(b"existing")
            with self.assertRaises(SystemExit):
                package.preserve(source, destination, hashlib.sha256(b"new").hexdigest())
            self.assertEqual(destination.read_bytes(), b"existing")


if __name__ == "__main__":
    unittest.main()
