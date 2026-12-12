#!/usr/bin/env python3
"""Stage a reviewed UI-only candidate. Never runs candidate code, installs it, or touches a signing key."""
from __future__ import annotations
import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import subprocess
import tarfile

UI_PREFIXES = (
    "app/src/main/java/com/labteto/dshmobile/ui/pocket/",
    "sharedUi/src/commonMain/kotlin/com/labteto/dshmobile/ui/pocket/",
)
PROTECTED = {
    "app/src/main/java/com/labteto/dshmobile/ui/pocket/PocketLayoutStore.kt",
}
COUNT_LIMIT = 40
PATCH_LIMIT = 480_000
SAFE_PATH = re.compile(r"[A-Za-z0-9._/-]+\.kt\Z")


def git(repo, *args, check=True):
    return subprocess.run(
        ["git", "-c", "core.hooksPath=/dev/null", "-C", str(repo), *args],
        check=check, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
    )


def resolve(repo, ref):
    return git(repo, "rev-parse", "--verify", "--end-of-options", ref + "^{commit}").stdout.decode().strip()


def approved_path(path: str) -> bool:
    return bool(SAFE_PATH.fullmatch(path)) and not any(
        p in ("", ".", "..") for p in path.split("/")
    ) and path not in PROTECTED and path.startswith(UI_PREFIXES)


def inspect(repo: Path, base_ref: str, candidate_ref: str):
    base, candidate = [resolve(repo, ref) for ref in (base_ref, candidate_ref)]
    if base == candidate or git(repo, "merge-base", "--is-ancestor", base, candidate, check=False).returncode:
        raise ValueError("Кандидат должен продолжать принятый коммит, а не заменять историю.")
    result = git(repo, "diff", "--name-status", "-z", "--no-renames", base, candidate).stdout
    fields = result.rstrip(b"\x00").decode("utf-8").split("\x00")
    if len(fields) % 2:
        raise ValueError("Не удалось однозначно определить список файлов.")
    changes = list(zip(fields[::2], fields[1::2]))
    if not 1 <= len(changes) <= COUNT_LIMIT:
        raise ValueError("Пустой или слишком большой набор правок.")
    for status, path in changes:
        if status not in {"A", "M", "D"} or not approved_path(path):
            raise ValueError(f"За пределами UI: {path!r}")
        if status != "D":
            mode = git(repo, "ls-tree", candidate, "--", path).stdout.split(b" ", 1)[0]
            if mode != b"100644":
                raise ValueError(f"Допустим только обычный Kotlin-файл: {path!r}")
    patch = git(repo, "diff", "--binary", "--no-ext-diff", "--no-textconv", base, candidate).stdout
    if len(patch) > PATCH_LIMIT or b"GIT binary patch" in patch:
        raise ValueError("Патч слишком большой или содержит бинарные данные.")
    return base, candidate, changes, patch


def stage(repo, base_ref, candidate_ref, output):
    base, candidate, changes, patch = inspect(repo, base_ref, candidate_ref)
    out = output.resolve()
    # Do not unpack over a working checkout or overwrite a previous review.
    if out == repo or repo in out.parents or out.exists():
        raise ValueError("Выбери новую пустую папку вне рабочего Git-репозитория.")
    out.mkdir(parents=True, exist_ok=False)
    (out / "candidate.patch").write_bytes(patch)
    manifest = {
        "base": base, "candidate": candidate,
        "patch_sha256": hashlib.sha256(patch).hexdigest(),
        "changed_files": [{"status": s, "path": p} for s, p in changes],
        "build": "not_run", "installed": False,
    }
    (out / "review.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n")
    blob = git(repo, "archive", "--format=tar", candidate).stdout
    with tarfile.open(fileobj=io.BytesIO(blob), mode="r:") as ar:
        ar.extractall(out / "source", filter="data")
    return manifest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path.cwd())
    parser.add_argument("--base", required=True, help="Доверенный коммит; задаёт владелец, не агент.")
    parser.add_argument("--candidate", required=True, help="Отдельный коммит, предложенный агентом.")
    parser.add_argument("--out", required=True, type=Path)
    args = parser.parse_args()
    try:
        manifest = stage(args.repo.resolve(), args.base, args.candidate, args.out)
    except (ValueError, OSError, subprocess.SubprocessError) as err:
        parser.exit(2, f"{err}\n")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
