#!/usr/bin/env python3
"""Fails when a Dockerfile or compose file uses an image without a digest (verification matrix 26d, governance §2).

A tag can be moved to other content after review; `name:tag@sha256:...` cannot. Images built from this repository
(agricontract/*) have no registry digest and are exempt, and so are the build contexts that a compose file names
under additional_contexts. To add or update an image, take the digest of the multi-arch
index, not of one platform:

    docker buildx imagetools inspect mysql:8.0 --format '{{.Manifest.Digest}}'

Run from anywhere: python3 scripts/check-image-digests.py
"""

import re
import subprocess
import sys
from pathlib import Path

LOCAL_PREFIX = "agricontract/"
PINNED = re.compile(r"^[^\s@$]+@sha256:[0-9a-f]{64}$")
FROM = re.compile(r"^\s*FROM\s+(?:--\S+\s+)*(\S+)(?:\s+AS\s+(\S+))?", re.IGNORECASE)
COPY_FROM = re.compile(r"^\s*(?:COPY|ADD|RUN)\s.*?(?:--from=|,from=)([^\s,]+)", re.IGNORECASE)
COMPOSE_IMAGE = re.compile(r"""^\s*(?:-\s+)?["']?image["']?\s*:\s*["']?([^\s"'#]+)""")


def named_contexts(text):
    """Names under additional_contexts of a compose file: `COPY --from=<name>` reads that directory, not an image."""
    names, indent = set(), None
    for line in text.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        depth = len(line) - len(line.lstrip())
        if line.strip() == "additional_contexts:":
            indent = depth
        elif indent is not None and depth > indent:
            names.add(re.split(r"[:=]", line.strip().removeprefix("- "))[0].strip("\"' ").lower())
        else:
            indent = None
    return names


def dockerfile_violations(text, contexts=frozenset()):
    """(line number, image) of every external image without a digest; earlier build stages are not images."""
    stages, found = set(contexts), []
    # A backslash continues the instruction; blank the join so that line numbers stay right.
    lines, start, joined = [], None, ""
    for number, line in enumerate(text.splitlines(), 1):
        if line.lstrip().startswith("#"):
            continue
        start = start or number
        joined += line.rstrip().removesuffix("\\") + " "
        if not line.rstrip().endswith("\\"):
            lines.append((start, joined))
            start, joined = None, ""
    if joined:
        lines.append((start, joined))
    for number, line in lines:
        match = FROM.match(line)
        if match:
            image, stage = match.groups()
            if image != "scratch" and image.lower() not in stages and not PINNED.match(image):
                found.append((number, image))
            if stage:
                stages.add(stage.lower())
            continue
        match = COPY_FROM.match(line)
        if match:
            source = match.group(1)
            if source.lower() not in stages and not source.isdigit() and not PINNED.match(source):
                found.append((number, source))
    return found


def compose_violations(text):
    found = []
    for number, line in enumerate(text.splitlines(), 1):
        match = COMPOSE_IMAGE.match(line)
        if match and not match.group(1).startswith(LOCAL_PREFIX) and not PINNED.match(match.group(1)):
            found.append((number, match.group(1)))
    return found


def violations(path, text, contexts=frozenset()):
    name = Path(path).name.lower()
    if "dockerfile" in name:
        return dockerfile_violations(text, contexts)
    if "compose" in name and name.endswith((".yml", ".yaml")):
        return compose_violations(text)
    return None


def main():
    root = Path(__file__).resolve().parent.parent
    tracked = subprocess.run(["git", "ls-files", "-z"], cwd=root, check=True, capture_output=True, text=True).stdout
    texts = {path: (root / path).read_text(encoding="utf-8") for path in tracked.split("\0")
             if re.search(r"dockerfile|compose[^/]*\.ya?ml$", Path(path).name.lower())}
    contexts = set().union(*(named_contexts(text) for path, text in texts.items()
                             if "dockerfile" not in Path(path).name.lower()))
    checked, failed = 0, 0
    for path, text in texts.items():
        found = violations(path, text, contexts)
        if found is None:
            continue
        checked += 1
        for number, image in found:
            failed += 1
            print(f"::error file={path},line={number}::{path}:{number}: {image} is not pinned by digest "
                  "(use name:tag@sha256:..., see scripts/check-image-digests.py)")
    if not checked:
        print("::error::no Dockerfile or compose file found")
        return 1
    print(f"checked {checked} Dockerfiles and compose files, {failed} images without a digest")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
