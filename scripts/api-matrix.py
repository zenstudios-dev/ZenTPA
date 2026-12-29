#!/usr/bin/env python3
"""Check the baseline release JAR's binary API references for every published Paper/Folia release."""
import argparse
import json
import os
from pathlib import Path
import subprocess
from compatibility import discover, ROOT, OUTPUT, release_artifact


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--platform", choices=["paper", "folia"])
    parser.add_argument("--version", action="append")
    args = parser.parse_args()
    OUTPUT.mkdir(parents=True, exist_ok=True)
    release = release_artifact()
    if not release.is_file():
        parser.error("Build the baseline release JAR first.")
    results = []
    for row in discover():
        platform, version = row["platform"], row["minecraft"]
        if platform == "purpur" or row["status"] == "unavailable":
            continue
        if args.platform and platform != args.platform or args.version and version not in args.version:
            continue
        api = version + (".build.+" if version.startswith("26.") else "-R0.1-SNAPSHOT")
        group = "dev.folia" if platform == "folia" else "io.papermc.paper"
        log = OUTPUT / f"api-{platform}-{version}.log"
        command = [str(ROOT / "gradlew"), "verifyApiLinkage", "--console=plain", f"-PpaperApiGroup={group}",
                   f"-PpaperApiVersion={api}", f"-PreleaseJar={release}"]
        with log.open("w") as output:
            completed = subprocess.run(command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT, timeout=240)
        result = dict(platform=platform, minecraft=version, api=api, status="passed" if completed.returncode == 0 else "failed",
                      log=str(log.relative_to(ROOT)))
        results.append(result)
        (OUTPUT / "api-results.json").write_text(json.dumps(results, indent=2) + "\n")
        print(f"API {platform} {version}: {result['status']}", flush=True)
    if any(row["status"] != "passed" for row in results):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
