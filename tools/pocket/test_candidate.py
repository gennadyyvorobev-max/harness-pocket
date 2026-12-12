from pathlib import Path
import subprocess
import tempfile
import unittest

from candidate import approved_path, inspect, stage

TARGET = "app/src/main/java/com/labteto/dshmobile/ui/pocket/Widget.kt"


class CandidateTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.repo = self.root / "repo"
        self.repo.mkdir()
        self.git("init", "-q")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "user.name", "Test")
        self.write("README.md", "base")
        self.commit("baseline")
        self.base = self.git("rev-parse", "HEAD").strip()

    def git(self, *args):
        return subprocess.check_output(["git", "-C", str(self.repo), *args], text=True)

    def write(self, name, text):
        p = self.repo / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)

    def commit(self, title):
        self.git("add", ".")
        self.git("commit", "-qm", title)

    def test_allowed_source_stages_without_runtime(self):
        self.write(TARGET, "fun widget() = 1")
        self.commit("widget")
        out = self.root / "preview"
        status = stage(self.repo, self.base, "HEAD", out)
        self.assertEqual(status["build"], "not_run")
        self.assertFalse(status["installed"])
        self.assertTrue((out / "source" / TARGET).is_file())
        self.assertTrue((out / "candidate.patch").stat().st_size)
        self.assertEqual(self.git("status", "--porcelain"), "")

    def test_auth_and_build_are_outside_allowlist(self):
        for name in ("app/build.gradle.kts", "app/src/main/AndroidManifest.xml",
                     "app/src/main/java/com/labteto/dshmobile/ui/AppRoot.kt"):
            self.assertFalse(approved_path(name))
        self.write("app/build.gradle.kts", "change")
        self.commit("forbidden")
        with self.assertRaises(ValueError):
            inspect(self.repo, self.base, "HEAD")

    def test_symlink_rejected(self):
        target = self.repo / TARGET
        target.parent.mkdir(parents=True)
        target.symlink_to("/etc/passwd")
        self.commit("link")
        with self.assertRaises(ValueError):
            inspect(self.repo, self.base, "HEAD")

    def test_executable_kotlin_rejected(self):
        self.write(TARGET, "fun widget() = 1")
        (self.repo / TARGET).chmod(0o755)
        self.commit("executable")
        with self.assertRaises(ValueError):
            inspect(self.repo, self.base, "HEAD")

    def test_no_traversal_or_non_kotlin(self):
        for p in ("../" + TARGET, TARGET.replace("Widget", "../Widget"), TARGET + ".dex", TARGET + "\n"):
            self.assertFalse(approved_path(p))

    def test_destination_inside_repository_disallowed(self):
        self.write(TARGET, "fun widget() = 1")
        self.commit("widget")
        with self.assertRaises(ValueError):
            stage(self.repo, self.base, "HEAD", self.repo / "inside")


if __name__ == "__main__":
    unittest.main()
