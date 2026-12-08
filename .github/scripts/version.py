"""Read the release version from Gradle and validate version tags."""
import os
from pathlib import Path
import re

root = Path(__file__).resolve().parents[2]
versions = [
    line.split("=", 1)[1].strip()
    for line in (root / "gradle.properties").read_text(encoding="utf-8").splitlines()
    if re.match(r"^\s*version\s*=", line)
]
if len(versions) != 1 or not re.fullmatch(
    r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-[0-9A-Za-z]+(?:[.-][0-9A-Za-z]+)*)?",
    versions[0],
):
    raise SystemExit("gradle.properties must define one version: X.Y.Z or X.Y.Z-suffix")

version = versions[0]
ref = os.environ.get("GITHUB_REF", "")
if ref.startswith("refs/tags/") and ref != f"refs/tags/{version}":
    raise SystemExit(f"Tag {ref.removeprefix('refs/tags/')} does not match Gradle version {version}")

metadata = f"version={version}\nprerelease={str('-' in version).lower()}\n"
print(metadata, end="")
if output := os.environ.get("GITHUB_OUTPUT"):
    with open(output, "a", encoding="utf-8") as stream:
        stream.write(metadata)
