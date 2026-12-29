#!/usr/bin/env python3
"""Discover real platform releases and smoke-test the SAME release JAR on disposable servers.

Run after ./gradlew build. All downloads, worlds, logs and results live under build/compatibility.
--startup launches servers; without it this command only writes the availability matrix.
--accept-eula explicitly allows writing eula=true in the disposable test directories.
"""
import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shutil
import subprocess
import threading
import time
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "build/compatibility"
AGENT = "ZenTPA/1.1.0 (https://github.com/maybeizen/zentpa)"


def release_version():
    descriptor = (ROOT / "src/main/resources/paper-plugin.yml").read_text()
    return re.search(r"(?m)^version:\s*(.+)$", descriptor).group(1).strip().strip("\"'")


def release_artifact():
    return ROOT / "build/libs" / f"ZenTPA-{release_version()}.jar"


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": AGENT})
    with urllib.request.urlopen(request, timeout=90) as response:
        return response.read()


def data(url):
    return json.loads(fetch(url))


def supported(version):
    return bool(re.fullmatch(r"1\.21(?:\.\d+)?|26\.[123](?:\.\d+)?", version))


def discover():
    available = {}
    for platform in ("paper", "folia"):
        groups = data(f"https://fill.papermc.io/v3/projects/{platform}")["versions"]
        available[platform] = {v for versions in groups.values() for v in versions if supported(v)}
    available["purpur"] = {v for v in data("https://api.purpurmc.org/v2/purpur/")["versions"] if supported(v)}
    versions = sorted(set.union(*available.values()), key=lambda v: tuple(map(int, v.split("."))))
    return [{"platform": p, "minecraft": v, "status": "pending" if v in available[p] else "unavailable"}
            for p in available for v in versions]


def server_download(row):
    platform, version = row["platform"], row["minecraft"]
    if platform == "purpur":
        details = data(f"https://api.purpurmc.org/v2/purpur/{version}/latest")
        return (f"https://api.purpurmc.org/v2/purpur/{version}/{details['build']}/download", "md5", details["md5"], str(details["build"]))
    builds = data(f"https://fill.papermc.io/v3/projects/{platform}/versions/{version}/builds")
    build = max(builds, key=lambda b: b["id"])
    download = build["downloads"]["server:default"]
    return download["url"], "sha256", download["checksums"]["sha256"], str(build["id"])


def startup(row, plugin, java21, java25):
    row = dict(row)
    directory = OUTPUT / f"{row['platform']}-{row['minecraft']}"
    directory.mkdir(parents=True, exist_ok=True)
    log = directory / "console.log"
    process = None
    try:
        url, algorithm, checksum, build = server_download(row)
        row["build"] = build
        jar = directory / "server.jar"
        if not jar.exists() or hashlib.new(algorithm, jar.read_bytes()).hexdigest() != checksum:
            payload = fetch(url)
            if hashlib.new(algorithm, payload).hexdigest() != checksum:
                raise ValueError("Server download checksum mismatch")
            jar.write_bytes(payload)
        (directory / "plugins").mkdir(exist_ok=True)
        shutil.copy2(plugin, directory / "plugins" / plugin.name)
        row["plugin_sha256"] = hashlib.sha256(plugin.read_bytes()).hexdigest()
        (directory / "eula.txt").write_text("eula=true\n")
        (directory / "server.properties").write_text(
            "server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nwhite-list=false\nspawn-protection=0\n"
            "view-distance=2\nsimulation-distance=2\nspawn-animals=false\nspawn-monsters=false\n"
            "generate-structures=false\nlevel-type=minecraft:flat\nmax-tick-time=-1\n")
        java = java25 if row["minecraft"].startswith("26.") else java21
        lines = queue.Queue()
        with log.open("w") as output:
            process = subprocess.Popen([java, "-Xms256M", "-Xmx1G", "-XX:ActiveProcessorCount=4", "-jar", "server.jar", "--nogui"],
                                       cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            def read():
                for line in process.stdout:
                    output.write(line)
                    output.flush()
                    lines.put(line)
            reader = threading.Thread(target=read, daemon=True)
            reader.start()
            deadline = time.monotonic() + 240
            enabled = ready = reload_ok = False
            while time.monotonic() < deadline:
                try:
                    line = lines.get(timeout=1)
                except queue.Empty:
                    if process.poll() is not None:
                        break
                    continue
                enabled |= f"ZenTPA {release_version()} has been enabled!" in line
                if 'Done (' in line and not ready:
                    ready = True
                    process.stdin.write("zentpa reload\n")
                    process.stdin.flush()
                if "Configuration reloaded successfully!" in line:
                    reload_ok = True
                    break
            if process.poll() is None:
                process.stdin.write("stop\n")
                process.stdin.flush()
                process.wait(timeout=45)
            reader.join(timeout=5)
        text = log.read_text()
        failures = [s for s in ("Error occurred while enabling ZenTPA", "Could not load 'plugins", "NoSuchMethodError", "NoClassDefFoundError", "Thread failed main thread check", "Error occurred while disabling ZenTPA") if s in text]
        row["status"] = "passed" if enabled and ready and reload_ok and process.returncode == 0 and not failures else "failed"
        row.update(enabled=enabled, ready=ready, reload=reload_ok, exit_code=process.returncode, errors=failures, log=str(log.relative_to(ROOT)))
    except Exception as error:
        row.update(status="failed", error=str(error), log=str(log.relative_to(ROOT)))
    finally:
        if process is not None and process.poll() is None:
            process.kill()
            process.wait()
    print(f"{row['platform']} {row['minecraft']}: {row['status']}", flush=True)
    return row


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--startup", action="store_true")
    parser.add_argument("--accept-eula", action="store_true")
    parser.add_argument("--platform", choices=["paper", "folia", "purpur"])
    parser.add_argument("--version", action="append")
    parser.add_argument("--workers", type=int, default=2)
    parser.add_argument("--java21", default=os.environ.get("JAVA21", "java"))
    parser.add_argument("--java25", default=os.environ.get("JAVA25", "java"))
    args = parser.parse_args()
    if args.startup and not args.accept_eula:
        parser.error("Server startup requires --accept-eula for the disposable test servers.")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    matrix = discover()
    result = OUTPUT / "results.json"
    if result.exists():
        previous = {(row["platform"], row["minecraft"]): row for row in json.loads(result.read_text())}
        matrix = [previous.get((row["platform"], row["minecraft"]), row)
                  if row["status"] != "unavailable" else row for row in matrix]
    result.write_text(json.dumps(matrix, indent=2) + "\n")
    if args.startup:
        plugin = release_artifact()
        if not plugin.is_file():
            parser.error("Build the release JAR first.")
        targets = [r for r in matrix if r["status"] != "unavailable" and (not args.platform or r["platform"] == args.platform)
                   and (not args.version or r["minecraft"] in args.version)]
        with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as executor:
            futures = {executor.submit(startup, row, plugin, args.java21, args.java25): row for row in targets}
            for future in concurrent.futures.as_completed(futures):
                original = futures[future]
                matrix[matrix.index(original)] = future.result()
                result.write_text(json.dumps(matrix, indent=2) + "\n")
        if any(r["status"] == "failed" for r in matrix):
            raise SystemExit(1)
    print(f"Results: {result}")


if __name__ == "__main__":
    main()
