#!/usr/bin/env python3
# Report public top-level product types that no other source file names and that
# no framework reaches. Complements `make dead`, which sees only private unused
# code. Excludes what the container or JVM instantiates without a name reference:
# Spring stereotypes, main() entry points, and META-INF/spring registrations.
# Report-only — reflective or otherwise invisible use is not covered, so a hit
# is a candidate to inspect, not proof of deadness.

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PRODUCT_ROOTS = ("modules", "embabel-smith-common")
DECL = re.compile(
    r"^public\s+(?:(?:final|abstract|sealed|non-sealed|static)\s+)*"
    r"(class|interface|enum|record)\s+(\w+)",
    re.MULTILINE,
)
WORD = re.compile(r"\w+")
STEREOTYPE = re.compile(
    r"@(?:Configuration|SpringBootApplication|AutoConfiguration|"
    r"EnableAutoConfiguration|RestController|Controller|Service|Component|"
    r"Repository|ControllerAdvice|RestControllerAdvice)\b"
)


def is_source(path: Path) -> bool:
    posix = path.as_posix()
    return not ("/target/" in posix or "/.git/" in posix
                or "/node_modules/" in posix)


def read(path: Path) -> str:
    try:
        return path.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return ""


def product_main_files():
    for root in PRODUCT_ROOTS:
        base = ROOT / root
        if not base.is_dir():
            continue
        for path in sorted(base.rglob("*.java")):
            if is_source(path) and "src/main/java" in path.as_posix():
                yield path


def build_token_index() -> dict:
    token_files = {}
    for path in ROOT.rglob("*.java"):
        if not is_source(path):
            continue
        for token in set(WORD.findall(read(path))):
            token_files.setdefault(token, set()).add(path)
    return token_files


def registered_simple_names() -> set:
    names = set()
    candidates = list(ROOT.rglob("*.imports")) + list(ROOT.rglob("spring.factories"))
    for path in candidates:
        if not is_source(path) or "/META-INF/" not in path.as_posix():
            continue
        text = read(path).replace("\\\n", "")
        for line in text.splitlines():
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            if path.name == "spring.factories":
                entries = line.partition("=")[2].split(",")
            else:
                entries = [line]
            for entry in entries:
                entry = entry.strip()
                if entry:
                    names.add(entry.rsplit(".", 1)[-1])
    return names


def main() -> int:
    registered = registered_simple_names()
    token_files = build_token_index()
    unused = []
    for path in product_main_files():
        text = read(path)
        if STEREOTYPE.search(text) or "static void main(" in text:
            continue
        for match in DECL.finditer(text):
            name = match.group(2)
            if name in registered:
                continue
            if not (token_files.get(name, set()) - {path}):
                unused.append((name, path.relative_to(ROOT)))
    for name, path in sorted(unused):
        print(f"{path}: {name}")
    print(f"\nunused-export candidates: {len(unused)} "
          "(types no other source file names and no framework reaches; "
          "inspect before acting)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
