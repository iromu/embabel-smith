#!/usr/bin/env python3
"""Comment hygiene gate.

Four decidable rules, no configuration:

  banner    a comment line that opens with a dash or `=` rule, with or without a label
  dangling  a comment line that holds nothing but a fragment -- "so", "the", "of" alone on a
            line, which only happens when prose was rewrapped without being read
  longrun   a comment block longer than MAX_COMMENT_RUN lines -- the design-essay shape, which
            belongs in docs/ with a one-line pointer left behind
  essay     a JSON "comment" field longer than MAX_COMMENT_CHARS -- the same design-essay
            shape, in the metadata files that have no comment syntax and carry prose in a key

banner, longrun and essay fail the build. dangling is advisory: a wrapped paragraph lands on a
short word legitimately now and then, so failing on it would train people to ignore the gate.

MAX_COMMENT_RUN and MAX_COMMENT_CHARS are the ratchets: lower them as existing essays are
condensed, never raise them.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

MAX_COMMENT_RUN = 10
MAX_COMMENT_CHARS = 1000

SOURCE = {".java", ".kt", ".ts", ".js", ".mjs", ".vue", ".sh", ".py",
          ".yml", ".yaml", ".css", ".xml", ".json"}
SLASH = {".java", ".kt", ".ts", ".js", ".mjs", ".vue"}
HASH = {".sh", ".py", ".yml", ".yaml"}

MARKER = re.compile(r"^[ \t]*(//+|/\*+|\*+/|\*+|#+|<!--|-->)[ \t]*")
SHORT_WORD = re.compile(r"^(?:so|the|a|an|and|or|but|nor|that|which|of|to|in|on|it|is|was|were|for|"
                        r"with|by|as|at|from|not|if|when|than|then|its|their|this|be|can|will|have|"
                        r"has|are|do|does|did|no|all|each|into|onto|over|under|same|other|only|also)$",
                       re.I)
LIST_OR_MARKUP = re.compile(r"^(?:[-*+]\s|\d+[.)]\s|<[a-zA-Z/!]|\{@|@)")

JSON_COMMENT = re.compile(r'^\s*"comment"\s*:\s*"((?:[^"\\]|\\.)*)"\s*,?\s*$')


def marker(ext: str) -> tuple[str, ...]:
    if ext in SLASH:
        return ("//", "/*", "*")
    if ext in HASH:
        return ("#",)
    if ext in (".css", ".xml"):
        return ("/*", "*", "<!--", "-->", "//")
    return ()


BANNER = re.compile(r"^\s*[-=~\u2500]{4,}\s*[A-Za-z0-9 ()/,.'\u2014#-]{0,60}"
                    r"\s*(?:[-=~\u2500]{2,})?\s*$")


def is_banner(line: str) -> bool:
    """A comment line that opens with a rule: dashes, then at most a couple of words.

    Underscores are not rule characters -- `OPENAI_CUSTOM_API_KEY` is an identifier, not a
    rule -- and the run must lead the line, so `pass -- --max-refine 0` stays put.
    """
    return bool(BANNER.match(MARKER.sub("", line)))


def check_json(path: str, lines: list[str]) -> list[str]:
    faults: list[str] = []
    for n, line in enumerate(lines):
        m = JSON_COMMENT.match(line)
        if m and len(m.group(1)) > MAX_COMMENT_CHARS:
            faults.append(f"{path}:{n + 1}: essay  JSON comment field over "
                          f"{MAX_COMMENT_CHARS} chars ({len(m.group(1))})")
    return faults


def check(path: str, lines: list[str]) -> list[str]:
    ext = Path(path).suffix.lower()
    if ext == ".json":
        return check_json(path, lines)
    marks = marker(ext)
    if not marks:
        return []
    faults: list[str] = []
    run = 0
    for n, line in enumerate(lines):
        stripped = line.strip()
        if not stripped or not stripped.startswith(marks):
            run = 0
            continue
        if n and not MARKER.match(line):
            continue
        if is_banner(line):
            faults.append(f"{path}:{n + 1}: banner  decorative rule line")
        run += 1
        if run > MAX_COMMENT_RUN:
            faults.append(f"{path}:{n + 1}: longrun  comment block over {MAX_COMMENT_RUN} lines")
            run = 0
        following = lines[n + 1].strip() if n + 1 < len(lines) else ""
        body = MARKER.sub("", line).strip()
        if body and not LIST_OR_MARKUP.match(body) and not is_banner(line):
            words = [w.strip(".,;:(){}[]\"'`") for w in body.split()]
            # Only a fragment line is decidable: an ordinary reflowed paragraph ends on a
            # stopword as often as not, and that is wrapping, not damage.
            alone = len(words) == 1 and SHORT_WORD.match(words[0])
            pair = (following.startswith(marks) and len(words) == 2
                    and all(len(w) <= 5 and w.islower() for w in words)
                    and not body.endswith("."))
            if alone or pair:
                faults.append(f"{path}:{n + 1}: dangling  "
                              f"{'stopword' if alone else 'fragment'} line \"{body}\"")
    return faults


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--quiet", action="store_true")
    ns = ap.parse_args()
    root = Path(subprocess.run(["git", "rev-parse", "--show-toplevel"],
                               capture_output=True, text=True).stdout.strip())
    tracked = subprocess.run(["git", "ls-files"], capture_output=True,
                             text=True, cwd=root).stdout.split("\n")
    faults: list[str] = []
    for f in tracked:
        if Path(f).suffix.lower() not in SOURCE:
            continue
        # Vendored code from upstream projects is excluded from comment hygiene rules
        if f.startswith("modules/experimental/"):
            continue
        try:
            faults += check(f, (root / f).read_text(encoding="utf-8",
                                                    errors="replace").split("\n"))
        except OSError:
            continue
    hard = [x for x in faults if ": banner " in x or ": longrun " in x
            or ": essay " in x]
    advisory = [x for x in faults if ": dangling " in x]
    if not hard:
        if not ns.quiet:
            print(f"comment hygiene: clean"
                  + (f" ({len(advisory)} wrapped-fragment notes)" if advisory else ""))
        return 0
    for line in hard[:40]:
        print(line)
    if len(hard) > 40:
        print(f"... and {len(hard) - 40} more")
    print(f"\ncomment hygiene: {len(hard)} violations "
          f"(banner={len([x for x in hard if ': banner ' in x])} "
          f"longrun={len([x for x in hard if ': longrun ' in x])} "
          f"essay={len([x for x in hard if ': essay ' in x])}; "
          f"{len(advisory)} wrapped-fragment notes)")
    print("Rule: a comment states what the code cannot. A decorative rule line is dropped; a design")
    print("essay goes in docs/ with a one-line pointer left here. Lower MAX_COMMENT_RUN and")
    print("MAX_COMMENT_CHARS as they go.")
    return 1


if __name__ == "__main__":
    sys.exit(main())
