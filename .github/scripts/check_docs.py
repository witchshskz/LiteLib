"""Check local links, public API entries and compiled Java examples."""
from pathlib import Path
import re
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[2]
PAGES = [ROOT / "README.md", *sorted((ROOT / "docs").rglob("*.md"))]
errors = []


def headings(text):
    return {
        re.sub(r"\s+", "-", re.sub(r"[^\w\s-]", "", title).strip().lower())
        for title in re.findall(r"^#{1,6}\s+(.+?)\s*#*\s*$", text, re.MULTILINE)
    }


for page in PAGES:
    text = page.read_text(encoding="utf-8")
    for block in re.finditer(r"```java\n(.*?)\n```", text, re.DOTALL):
        marker = re.search(r"<!-- example: (.+?) -->\s*$", text[:block.start()])
        if not marker:
            errors.append(f"{page.name}: Java example needs a source marker")
            continue
        source = (ROOT / marker[1]).resolve()
        if not source.is_relative_to(ROOT / "src" / "docs" / "java") or not source.is_file():
            errors.append(f"{page.name}: example is not a compiled documentation source: {source}")
        elif block[1].strip() != source.read_text(encoding="utf-8").strip():
            errors.append(f"{page.name}: example differs from {source.relative_to(ROOT)}")

    prose = re.sub(r"```.*?```", "", text, flags=re.DOTALL)
    for target in re.findall(r"\[[^\]]+\]\(([^)]+)\)", prose):
        url = urlsplit(target)
        if url.scheme or url.netloc:
            continue
        destination = (page.parent / unquote(url.path)).resolve() if url.path else page
        if not destination.exists():
            errors.append(f"{page.name}: missing link: {target}")
        elif url.fragment and destination.suffix == ".md":
            if unquote(url.fragment) not in headings(destination.read_text(encoding="utf-8")):
                errors.append(f"{page.name}: missing anchor: {target}")

type_pattern = r"\bpublic\s+(?:(?:abstract|final|static|sealed)\s+)*(?:class|interface|record|@interface)\s+(\w+)"
exports = {
    name
    for source in (ROOT / "src" / "main" / "java").rglob("*.java")
    for name in re.findall(type_pattern, source.read_text(encoding="utf-8"))
}
reference = (ROOT / "docs" / "reference.md").read_text(encoding="utf-8")
entries = re.findall(r"^## ([A-Za-z]\w*)$", reference, re.MULTILINE)
for name in sorted(exports - set(entries)):
    errors.append(f"Missing API entry: {name}")
for name in sorted(set(entries) - exports):
    errors.append(f"Stale API entry: {name}")
if len(entries) != len(set(entries)):
    errors.append("Duplicate API entries")

if errors:
    raise SystemExit("\n".join(errors))
print(f"Checked {len(PAGES)} pages, {len(exports)} public types and Java example sources.")
