#!/usr/bin/env python3
"""Keep the notes of every version in the app, so that What's new survives deleted releases.

Run it before each release: update-history.py 1.2.3b
It adds release-notes/1.2.3b.txt, and any published release that is not saved yet.
Saved versions are never removed.
"""

import argparse
import datetime
import json
from pathlib import Path
import urllib.request

ROOT = Path(__file__).resolve().parent.parent
HISTORY = ROOT / "app/src/main/assets/whats-new.json"
RELEASES = "https://api.github.com/repos/gatofile/OnlyTube/releases?per_page=100"

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("version")
parser.add_argument("--stable", action="store_true", help="this version is not a beta")
args = parser.parse_args()

saved = json.loads(HISTORY.read_text(encoding="utf-8")) if HISTORY.exists() else []
tag = "v" + args.version
known = {release["tag_name"] for release in saved} | {tag}
with urllib.request.urlopen(RELEASES, timeout=30) as response:
    published = json.load(response)
# Same fields as GitHub's list, newest first: the app reads both the same way.
missing = [
    {
        "tag_name": release["tag_name"],
        "draft": False,
        "prerelease": release["prerelease"],
        "published_at": release["published_at"],
        "body": (release["body"] or "").replace("\r\n", "\n").strip(),
    }
    for release in published
    if not release["draft"] and release["tag_name"].startswith("v") and release["tag_name"] not in known
]
notes = (ROOT / f"release-notes/{args.version}.txt").read_text(encoding="utf-8").strip()
if not notes:
    parser.error("The release notes are empty.")
current = {
    "tag_name": tag,
    "draft": False,
    "prerelease": not args.stable,
    "published_at": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "body": notes,
}
history = [current] + missing + [release for release in saved if release["tag_name"] != tag]
HISTORY.write_bytes((json.dumps(history, indent=1, ensure_ascii=False) + "\n").encode("utf-8"))
print(f"{len(history)} versions saved, {len(missing)} of them new from GitHub.")
