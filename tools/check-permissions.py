"""Compare the permissions each packaged release APK requests with tools/permissions.txt.

A library update can add a permission without any change in this repository. If one is meant to be
added or removed, update the list in the same change.
"""
import os
import re
import subprocess
from pathlib import Path

expected = {line.strip() for line in Path("tools/permissions.txt").read_text(encoding="utf-8").splitlines() if line.strip()}
tools = [p for p in Path(os.environ["ANDROID_HOME"], "build-tools").glob("*/aapt2*") if p.stem == "aapt2"]
if not tools:
    raise SystemExit("No aapt2 under ANDROID_HOME/build-tools")
aapt2 = max(tools, key=lambda p: [int(n) if n.isdigit() else 0 for n in p.parent.name.replace("-", ".").split(".")])

for skin in ("material", "nothing"):
    apks = list(Path(f"app/build/outputs/apk/{skin}/release").glob("*.apk"))
    if len(apks) != 1:
        raise SystemExit(f"{skin}: expected one release APK, found {apks}")
    output = subprocess.run([str(aapt2), "dump", "permissions", str(apks[0])],
                            check=True, capture_output=True, text=True).stdout
    actual = set(re.findall(r"^uses-permission[^:]*: name='([^']+)'", output, re.MULTILINE))
    if actual != expected:
        raise SystemExit(f"{skin}: permissions added {sorted(actual - expected)}, removed {sorted(expected - actual)}")
    print(f"{skin}: {len(actual)} expected permissions")
