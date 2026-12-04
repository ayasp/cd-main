import re
import subprocess
import sys
from pathlib import Path


def try_git_apply(patch_path: Path, repo_root: Path) -> bool:
    try:
        res = subprocess.run(
            ["git", "apply", "--whitespace=nowarn", str(patch_path)],
            cwd=repo_root,
            capture_output=True,
            text=True,
        )
        return res.returncode == 0
    except FileNotFoundError:
        return False


def parse_unified_diff(text: str):
    lines = text.splitlines(keepends=True)
    i = 0
    files = []
    while i < len(lines):
        if lines[i].startswith("--- "):
            old_path = lines[i][4:].strip().split("\t")[0]
            if old_path.startswith("a/"):
                old_path = old_path[2:]
            i += 1
            if i >= len(lines) or not lines[i].startswith("+++ "):
                continue
            new_path = lines[i][4:].strip().split("\t")[0]
            if new_path.startswith("b/"):
                new_path = new_path[2:]
            i += 1
            hunks = []
            while i < len(lines) and lines[i].startswith("@@ "):
                m = re.match(r"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@", lines[i])
                old_start = int(m.group(1)) if m else 1
                i += 1
                hunk_lines = []
                while i < len(lines) and not lines[i].startswith("@@ ") and not lines[i].startswith("--- "):
                    if lines[i].startswith((" ", "+", "-")):
                        hunk_lines.append((lines[i][0], lines[i][1:]))
                    i += 1
                hunks.append((old_start, hunk_lines))
            target = new_path if new_path != "/dev/null" else old_path
            files.append((old_path, new_path, target, hunks))
        else:
            i += 1
    return files


def resolve_target_file(repo_root: Path, target: str) -> Path:
    direct = repo_root / target
    if direct.exists():
        return direct
    target_norm = target.replace("\\", "/")
    matches = [p for p in repo_root.rglob(Path(target).name) if p.as_posix().endswith("/" + target_norm)]
    if matches:
        return matches[0]
    by_name = list(repo_root.rglob(Path(target).name))
    return by_name[0] if by_name else direct


def strip_eol(s: str) -> str:
    return s[:-2] if s.endswith("\r\n") else s[:-1] if s.endswith("\n") else s


def lines_match(actual_slice, expected_slice, loose_ws: bool) -> bool:
    if len(actual_slice) != len(expected_slice):
        return False
    for a, e in zip(actual_slice, expected_slice):
        sa = strip_eol(a)
        se = strip_eol(e)
        if loose_ws:
            sa = re.sub(r"\s+", " ", sa).strip()
            se = re.sub(r"\s+", " ", se).strip()
        if sa != se:
            return False
    return True


def apply_hunks_fuzzy(original_lines, hunks, target_label: str):
    result = list(original_lines)
    offset = 0
    all_ok = True

    for h_idx, (old_start, hunk_lines) in enumerate(hunks, start=1):
        before = [content for op, content in hunk_lines if op in (" ", "-")]
        after = [content for op, content in hunk_lines if op in (" ", "+")]

        if not before and after:
            result.extend(after)
            continue

        if before and not after and len(before) >= len(result):
            return [], True

        search_start = max(0, old_start - 1 + offset)
        found_idx = None

        candidates = [search_start] + [
            idx for d in range(1, 400) for idx in (search_start - d, search_start + d) if idx >= 0
        ]

        for loose_ws in (False, True):
            for idx in candidates:
                if idx + len(before) <= len(result):
                    if lines_match(result[idx : idx + len(before)], before, loose_ws=loose_ws):
                        found_idx = idx
                        break
            if found_idx is not None:
                break

        if found_idx is None:
            all_ok = False
            removed_preview = [strip_eol(c) for op, c in hunk_lines if op == "-"][:4]
            print(f"  [FAIL HUNK] {target_label} hunk #{h_idx} near line {old_start} | removed: {removed_preview}")
            continue

        result[found_idx : found_idx + len(before)] = after
        offset += len(after) - len(before)

    return result, all_ok


def fallback_apply(patch_path: Path, repo_root: Path):
    patch_text = patch_path.read_text(encoding="utf-8", errors="replace")
    parsed = parse_unified_diff(patch_text)
    failed = []

    for old_path, new_path, target, hunks in parsed:
        target_file = resolve_target_file(repo_root, target)
        if new_path == "/dev/null":
            if target_file.exists():
                target_file.unlink()
            continue

        if target_file.exists():
            raw = target_file.read_text(encoding="utf-8", errors="replace")
            newline = "\r\n" if "\r\n" in raw else "\n"
            orig_lines = raw.splitlines(keepends=True)
        else:
            newline = "\n"
            orig_lines = []

        updated, all_ok = apply_hunks_fuzzy(orig_lines, hunks, target)
        if not all_ok:
            failed.append(target)

        target_file.parent.mkdir(parents=True, exist_ok=True)
        normalized = [strip_eol(line) + newline for line in updated]
        target_file.write_text("".join(normalized), encoding="utf-8")

    return failed


def main():
    repo_root = Path.cwd()
    args = sys.argv[1:] or ["stage1-npc.patch", "stage2-cleaning.patch"]

    for arg in args:
        patch_path = (repo_root / arg).resolve()
        if not patch_path.exists():
            print(f"[SKIP] Patch not found: {patch_path}")
            continue

        if try_git_apply(patch_path, repo_root):
            print(f"[OK - git apply] {patch_path.name}")
        else:
            print(f"[INFO] git apply unavailable/failed for {patch_path.name}, trying fallback...")
            failed = fallback_apply(patch_path, repo_root)
            if not failed:
                print(f"[OK - fallback] {patch_path.name}")
            else:
                print(f"[PARTIAL/FAIL] {patch_path.name} -> failed files: {', '.join(failed)}")


if __name__ == "__main__":
    main()