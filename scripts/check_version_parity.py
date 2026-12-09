"""Drift guard for the per-version copies of the mob-AI bridge classes.

GoalBridge, NmsMobBrainContext and MagicEntitySpawner are duplicated into
every v* module and must stay identical apart from the version-specific
package/import lines (and the craftbukkit version segment, which 26.x drops).
This compares the stripped bodies across all modules and exits non-zero on
any drift, so a fix applied to one copy cannot silently miss the others.

    python scripts/check_version_parity.py
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
FILES = ["GoalBridge.java", "NmsMobBrainContext.java", "MagicEntitySpawner.java"]

VERSION_RE = re.compile(r"v\d+_\d+_R\d+")


def normalized_lines(path):
    lines = []
    for raw in path.read_text(encoding="utf-8", errors="replace").splitlines():
        line = raw.strip()
        if not line or line.startswith(("package ", "import ")):
            continue
        # 26.x writes org.bukkit.craftbukkit.entity.* where older versions
        # write org.bukkit.craftbukkit.v1_21_R7.entity.*; unify both.
        line = re.sub(r"craftbukkit(\.v\d+_\d+_R\d+)?\.", "craftbukkit.V.", line)
        line = VERSION_RE.sub("V", line)
        lines.append(line)
    return lines


def find(module_dir, name):
    hits = sorted(module_dir.rglob(name))
    return hits[0] if hits else None


def main():
    modules = sorted(
        p for p in ROOT.glob("v*")
        if p.is_dir() and (p / "src").is_dir()
    )
    if not modules:
        print("no version modules found under", ROOT)
        return 1

    drift = False
    for name in FILES:
        baseline_module = None
        baseline = None
        for module in modules:
            path = find(module, name)
            if path is None:
                print(f"DRIFT {name}: missing in {module.name}")
                drift = True
                continue
            lines = normalized_lines(path)
            if baseline is None:
                baseline_module, baseline = module.name, lines
                continue
            if lines != baseline:
                drift = True
                print(f"DRIFT {name}: {module.name} differs from {baseline_module}")
                for i, (a, b) in enumerate(zip(baseline, lines)):
                    if a != b:
                        print(f"  first diff at normalized line {i + 1}:")
                        print(f"    {baseline_module}: {a}")
                        print(f"    {module.name}: {b}")
                        break
                else:
                    print(f"  length differs: {baseline_module}={len(baseline)} lines, "
                          f"{module.name}={len(lines)} lines")

    if drift:
        print("\nVersion-copy drift detected (see above). Apply the change to all copies.")
        return 1
    print(f"OK: {len(FILES)} files identical across {len(modules)} version modules "
          f"({', '.join(m.name for m in modules)})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
