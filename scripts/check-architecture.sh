#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if command -v python3 >/dev/null; then py=(python3)
elif command -v uv >/dev/null; then py=(uv run --no-project python)
else echo "Python 3 required" >&2; exit 1; fi
"${py[@]}" - <<'PY'
from pathlib import Path
import re
import sys
import os
import subprocess
from collections import Counter
from xml.etree import ElementTree as xml

root = Path("native-app")
docs = Path("docs/architecture")
adr = docs / "ADR"
required = [Path("AGENTS.md"), docs/"HANDOFF_LOG.md", docs/"REFACTOR_ROADMAP.md",
            adr/"ADR-001-scroll-ownership.md", adr/"ADR-002-pagedstore-snapshot-contract.md",
            adr/"ADR-003-ink-cache-scope.md", root/"settings.gradle.kts", root/"app/build.gradle.kts",
            root/"app/src/main/AndroidManifest.xml"]
errors = []
def read(path):
    return path.read_text(encoding="utf-8-sig")
for path in required:
    if not path.is_file() or not read(path).strip():
        errors.append(f"Missing {path}")
    elif path.parent == adr and len(read(path).splitlines()) > 40:
        errors.append(f"ADR too long: {path}")
if errors:
    sys.exit("\n".join(errors))

plan = read(docs/"REFACTOR_ROADMAP.md")
cards = re.findall(r'^\| (P\d-\d\d) \| (TODO|DOING|DONE) \| (Pure Move|Refactor) \|', plan, re.M)
states = [state for _,state,_ in cards]
if not 20 <= len(cards) <= 24 or len(set(k for k,_,_ in cards)) != len(cards) or not re.fullmatch(r'(DONE)*(DOING)?(TODO)*',''.join(states)):
    errors.append("Invalid roadmap, duplicate ID or out-of-order card")

model = ":core:model"
core = {model, ":core:math", ":core:network", ":core:storage", ":core:ui-kit"}
ink = ":engine:ink"
features = {":feature:"+name for name in ("notebook","calculator","collab","ocr","ai","media-window")}
allowed = {model:set(), ":core:math":{model}, ":core:ui-kit":{model},
           ":core:network":{model,":core:math"}, ":core:storage":{model,":core:math"},
           ink:{model,":core:math",":core:ui-kit"}, ":app":core|features|{ink}}
allowed.update({f:core|{ink} for f in features})
settings = read(root/"settings.gradle.kts")
declared = {name for block in re.findall(r'\binclude\s*\((.*?)\)',settings,re.S)
            for name in re.findall(r'"(:[^"]+)"',block)}
for missing in sorted(set(allowed) - declared):
    errors.append(f"Required module removed: {missing}")
main_sources = [root.joinpath(*name.split(":")[1:], "src/main/java") for name in declared]
for module, files in {
    "core/storage": ("PagedStore", "WebDavBackupManager", "WebDavClient"),
    "core/network": ("OrcaLanRpcClient", "OrcaPairing", "OrcaTransport"),
    "engine/ink": ("MathBoardCanvasView", "InkMeshStore", "CanvasViewportController",
                   "CardInteractionController", "CanvasCapture", "CanvasInkPainter"),
    "feature/notebook": ("NotebookSheets",), "feature/calculator": ("CalculatorSheet",),
    "feature/collab": ("CollabHostService",), "feature/ocr": ("OfflineOcrRouter",),
    "feature/ai": ("GeminiAssistantSheet",),
    "feature/media-window": ("GeoGebraWindowHost", "VideoPlayerWindowHost"),
}.items():
    for stem in files:
        paths = [file for src in main_sources for file in src.rglob(f"{stem}.kt")]
        if len(paths) != 1 or not paths[0].is_relative_to(root/module):
            errors.append(f"Expected one {stem}.kt under {module}: {paths}")
        if stem == "MathBoardCanvasView" and len(paths) == 1 and len(read(paths[0]).splitlines()) > 1200:
            errors.append("MathBoardCanvasView exceeds 1200 lines; extract a focused controller")
for library, owner in (("libmathboard_vl.so", "feature/ocr"), ("libmathboard_core.so", "core/math")):
    relative = Path("src/main/jniLibs/arm64-v8a") / library
    copies = [src.parent.parent.parent / relative for src in main_sources]
    if [path for path in copies if path.is_file()] != [root / owner / relative]:
        errors.append(f"Expected exactly one {library} in {owner}")
for name in declared:
    module = root.joinpath(*name.split(":")[1:])
    build = module/"build.gradle.kts"
    if name not in allowed or not build.is_file():
        errors.append(f"Unknown or missing module {name}")
        continue
    source = re.sub(r'//[^\n]*|/\*.*?\*/','',read(build),flags=re.S)
    for call in re.finditer(r'\bproject\s*\(([^)]*)\)',source):
        dep = re.fullmatch(r'\s*(?:path\s*=\s*)?"(:[\w:-]+)"\s*',call[1])
        if not dep or dep[1] not in declared or dep[1] not in allowed[name]:
            errors.append(f"Forbidden dependency {name} -> {call[0]}")
    if re.search(r'\bprojects\.|\bproject\s*\.\s*project\s*\(|\bsourceSets\b.*\.\./',source,re.S):
        errors.append(f"Use explicit project paths and local sources in {name}")
    for manifest in (module/"src").rglob("AndroidManifest.xml"):
        if "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" in read(manifest):
            errors.append(f"Sensitive battery permission: {manifest}")
    for pattern in ("StaticPageCache.kt","PageRenderCache.kt"):
        for path in (module/"src").rglob(pattern):
            if re.search(r'\b(?:JetpackInkMeshCache|InkMeshStore)\s*\.\s*(?:clear|evictAll)\s*\(',read(path)):
                errors.append(f"Pane releases shared cache in {path}")
baseline = root / "detekt-baseline.xml"
if baseline.exists():
    def identifiers(blob):
        return Counter((section.tag, item.text) for section in xml.fromstring(blob)
                       for item in section.findall("ID"))
    base = os.getenv("ARCH_BASE") or "HEAD"
    if set(base) != {"0"}:
        files = subprocess.check_output(["git", "ls-tree", "--name-only", base, "--", str(baseline)])
        if files.strip():
            old = subprocess.check_output(["git", "show", base + ":" + baseline.as_posix()])
            added = identifiers(baseline.read_bytes()) - identifiers(old)
            if added:
                errors.append(f"New Detekt baseline exemptions: {list(added)[:5]}")
        elif subprocess.check_output(["git", "ls-tree", "--name-only", base, "--", "native-app/config/detekt/rules.yml"]).strip():
            errors.append("Detekt baseline missing from base revision")
if errors:
    sys.exit("\n".join(errors))
print(f"Architecture OK: {len(cards)} cards, {len(declared)} modules")
PY
if grep -Eq '^\| P0-03 \| (DOING|DONE)' docs/architecture/REFACTOR_ROADMAP.md || [ -f native-app/detekt-baseline.xml ] || grep -Eq '":(core|engine|feature):' native-app/settings.gradle.kts; then
    cd native-app
    test -s detekt-baseline.xml
    if [ "${OS:-}" = Windows_NT ]; then
        ./gradlew.bat --no-daemon detekt
    else
        ./gradlew --no-daemon detekt
    fi
fi
