#!/usr/bin/env python3
"""Check an OnlyTube release APK and produce its update feed entry."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("tag")
parser.add_argument("apk", type=Path)
parser.add_argument("--aapt2", default="aapt2")
parser.add_argument("--check-only", action="store_true")
args = parser.parse_args()

if not re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+", args.tag):
    parser.error("Use a stable release tag in the form v1.7.0.")

badging = subprocess.check_output(
    [args.aapt2, "dump", "badging", str(args.apk)], text=True
)
match = re.search(
    r"^package: name='app\.onlytube' versionCode='([0-9]+)' versionName='([^']+)'",
    badging,
    re.MULTILINE,
)
version = args.tag[1:]
if not match or match[2] != version or not 10 <= int(match[1]) <= 2147483647:
    parser.error("The APK must use app.onlytube, match the tag, and have a valid version code.")
if not args.check_only:
    if args.apk.name != f"OnlyTube-{version}.apk":
        parser.error("The signed APK filename must match its release version.")
    with args.apk.open("rb") as stream:
        sha256 = hashlib.file_digest(stream, "sha256").hexdigest()
    print(json.dumps({
        "packageName": "app.onlytube",
        "versionCode": int(match[1]),
        "versionName": version,
        "apkUrl": f"https://github.com/gatofile/OnlyTube/releases/download/{args.tag}/{args.apk.name}",
        "sha256": sha256,
    }, indent=2))
