#!/usr/bin/env python3
"""Run real offline test clients against existing disposable compatibility server directories.
Requires minecraft-protocol on NODE_PATH. Newer servers can use ViaVersion + ViaBackwards
when the client library has not implemented that server's wire protocol yet.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import shutil
import socket
import subprocess
import threading
import time
from compatibility import ROOT, OUTPUT, release_artifact


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("platform", choices=["paper", "purpur", "folia"])
    parser.add_argument("version")
    parser.add_argument("--client-version", default="1.21.1")
    parser.add_argument("--java", default="java")
    parser.add_argument("--extra-plugin", action="append", default=[])
    parser.add_argument("--integrations", action="store_true")
    args = parser.parse_args()
    directory = OUTPUT / f"{args.platform}-{args.version}"
    if not (directory / "server.jar").exists() or not (directory / "eula.txt").exists():
        parser.error("Run the startup harness for this target first.")
    # Give each run fresh test-player state (including hunger), while keeping the server worlds.
    for identity in ("c987b132-e191-3a54-8ed5-ded7454c98fb", "8071d9dd-e44f-33b0-bbfa-66b49e35dec8"):
        for saved in directory.rglob(identity + ".dat*"):
            saved.unlink()
    release = release_artifact()
    shutil.copy2(release, directory / "plugins" / release.name)
    for plugin in args.extra_plugin:
        shutil.copy2(plugin, directory / "plugins" / Path(plugin).name)
    with socket.socket() as reservation:
        reservation.bind(("127.0.0.1", 0))
        port = reservation.getsockname()[1]
    properties = directory / "server.properties"
    text = re.sub(r"(?m)^server-port=.*$", f"server-port={port}", properties.read_text())
    text = re.sub(r"(?m)^enforce-secure-profile=.*$", "enforce-secure-profile=false", text)
    text = re.sub(r"(?m)^white-list=.*$", "white-list=false", text)
    properties.write_text(text + "\nwhite-list=false\n")
    config = directory / "plugins/ZenTPA/config.yml"
    config.parent.mkdir(exist_ok=True)
    config.write_text("request-timeout: 5\ncooldown: 0\nwarmup-seconds: 2\nhunger-cost: 2\nrequire-costs: true\n")
    if args.integrations:
        with config.open("a") as config_file: config_file.write("currency-cost: 5\n")
    log = directory / "two-player-console.log"
    process = None
    try:
        with log.open("w") as output:
            process = subprocess.Popen([args.java, "-Xms256M", "-Xmx1G", "-XX:ActiveProcessorCount=4", "-jar", "server.jar", "--nogui"],
                                       cwd=directory, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            lines = queue.Queue()
            def read():
                for line in process.stdout:
                    output.write(line); output.flush(); lines.put(line)
            reader = threading.Thread(target=read, daemon=True)
            reader.start()
            ready = False
            deadline = time.monotonic() + 180
            while time.monotonic() < deadline:
                try:
                    if 'Done (' in lines.get(timeout=1): ready = True; break
                except queue.Empty:
                    if process.poll() is not None: break
            if not ready: raise RuntimeError("Server did not become ready")
            clients = subprocess.Popen(["node", str(ROOT / "scripts/two-player.cjs"), str(port), args.client_version] + (["integrations"] if args.integrations else []),
                                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            result = None
            client_log = directory / "two-player-clients.log"
            with client_log.open("w") as client_output:
                for line in clients.stdout:
                    client_output.write(line); client_output.flush()
                    if line.startswith("CONSOLE "):
                        process.stdin.write(line[len("CONSOLE "):]); process.stdin.flush()
                    elif line.startswith("RESULT "):
                        result = json.loads(line[len("RESULT "):])
                    else:
                        print(line.rstrip(), flush=True)
            clients.wait(timeout=10)
            process.stdin.write("stop\n"); process.stdin.flush(); process.wait(timeout=45)
            reader.join(timeout=5)
        if result is None: raise RuntimeError("Client test did not return results")
        result.update(platform=args.platform, minecraft=args.version, client_version=args.client_version,
                      translation=any("ViaVersion" in Path(plugin).name for plugin in args.extra_plugin),
                      integrations=args.integrations, plugin_sha256=hashlib.sha256((directory / "plugins" / release.name).read_bytes()).hexdigest(), server_log=str(log.relative_to(ROOT)))
        (directory / "two-player-results.json").write_text(json.dumps(result, indent=2) + "\n")
        print(json.dumps(result, indent=2))
        if result["status"] != "passed": raise SystemExit(1)
    finally:
        if process is not None and process.poll() is None:
            process.kill(); process.wait()


if __name__ == "__main__":
    main()
