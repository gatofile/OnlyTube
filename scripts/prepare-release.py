#!/usr/bin/env python3
"""Package a signed release APK and matching update.json for GitHub Releases."""
import hashlib, json, re, shutil
from pathlib import Path
root=Path(__file__).resolve().parents[1]
config=(root/"app/build.gradle").read_text()
name="OnlyTube"
version=re.search(r"versionName '([^']+)'",config).group(1)
code=int(re.search(r"versionCode ([0-9]+)",config).group(1))
package=re.search(r"applicationId '([^']+)'",config).group(1)
apk=root/"app/build/outputs/apk/release/app-release.apk"
if not apk.is_file(): raise SystemExit("Build the signed release APK first")
out=root/"release";out.mkdir(exist_ok=True)
asset=out/(name+"-"+version+".apk");shutil.copy2(apk,asset)
manifest={"packageName":package,"versionCode":code,"versionName":version,
 "apkUrl":f"https://github.com/gatofile/{name}/releases/download/v{version}/{asset.name}",
 "sha256":hashlib.sha256(asset.read_bytes()).hexdigest()}
(out/"update.json").write_text(json.dumps(manifest,indent=2)+"\n")
print("Upload",asset.name,"and update.json to",name,"release v"+version)
