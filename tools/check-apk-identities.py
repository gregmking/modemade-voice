"""Check the application IDs, version and licenses in the four built APKs."""
import json
from pathlib import Path
from zipfile import ZipFile

base = "com.gregmking.modemade.voice"
notices = {
    "material": ("GoogleSansFlex-OFL.txt", "Apache-2.0.txt", "MaterialKolor-MIT.txt"),
    "nothing": ("Geist-OFL.txt", "Geist-Legacy-OFL.txt", "Lucide-ISC-MIT.txt"),
}
versions = set()
for skin, licenses in notices.items():
    for build_type in ("debug", "release"):
        folder = Path("app/build/outputs/apk") / skin / build_type
        metadata = json.loads((folder / "output-metadata.json").read_text(encoding="utf-8"))
        expected = f"{base}.{skin}.debug" if build_type == "debug" else base
        if metadata["applicationId"] != expected:
            raise SystemExit(f"{folder}: expected {expected}, got {metadata['applicationId']}")
        (element,) = metadata["elements"]
        with ZipFile(folder / element["outputFile"]) as apk:
            contents = [apk.read(entry) for entry in apk.infolist() if entry.file_size < 100_000]
        for name in licenses:
            if (Path("modemade-ui/licenses") / name).read_bytes() not in contents:
                raise SystemExit(f"{folder}: missing exact notice {name}")
        if build_type == "release":
            versions.add((element["versionCode"], element["versionName"]))
        print(f"{skin} {build_type}: {expected}, {element['outputFile']}")
if len(versions) != 1:
    raise SystemExit(f"Release versions differ: {versions}")
