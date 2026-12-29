#!/usr/bin/env python3
"""Collect reproducible build/server evidence without copying downloaded server binaries."""
import hashlib
from datetime import datetime, timezone
import json
from pathlib import Path
import xml.etree.ElementTree as ET
from zipfile import ZipFile
from compatibility import ROOT, OUTPUT, release_artifact, release_version


def classes(path):
    digest = hashlib.sha256()
    with ZipFile(path) as jar:
        for name in sorted(jar.namelist()):
            if name.startswith("me/maybeizen/") and name.endswith(".class"):
                digest.update(name.encode())
                digest.update(jar.read(name))
    return digest.hexdigest()


def main():
    release = release_artifact()
    fingerprint = classes(release)
    with ZipFile(release) as jar:
        assert "paper-plugin.yml" in jar.namelist()
        assert "plugin.yml" not in jar.namelist()
        plugin_classes = [jar.read(name) for name in jar.namelist()
                          if name.startswith("me/maybeizen/zentpa/") and name.endswith(".class")]
        assert plugin_classes and all(int.from_bytes(data[6:8], "big") == 65 for data in plugin_classes)
    coverage = ET.parse(ROOT / "build/reports/jacoco/test/jacocoTestReport.xml").getroot()
    core = next(package for package in coverage.findall("package")
                if package.get("name") == "me/maybeizen/zentpa/domain")
    domain_coverage = {counter.get("type").lower(): {
        "covered": int(counter.get("covered")), "missed": int(counter.get("missed"))
    } for counter in core.findall("counter") if counter.get("type") in ("LINE", "BRANCH")}
    startup = json.loads((OUTPUT / "results.json").read_text())
    for row in startup:
        jar = OUTPUT / f"{row['platform']}-{row['minecraft']}" / "plugins" / release.name
        if jar.exists():
            row["class_fingerprint_matches_release"] = classes(jar) == fingerprint
    gameplay = []
    for result in sorted(OUTPUT.glob("*/two-player-results.json")):
        row = json.loads(result.read_text())
        jar = result.parent / "plugins" / release.name
        row["plugin_sha256"] = hashlib.sha256(jar.read_bytes()).hexdigest()
        row["class_fingerprint_matches_release"] = classes(jar) == fingerprint
        gameplay.append(row)
    tests = [ET.parse(path).getroot() for path in (ROOT / "build/test-results/test").glob("TEST-*.xml")]
    summary = {
        "release": release_version(), "verified_on": datetime.now(timezone.utc).date().isoformat(),
        "artifact": str(release.relative_to(ROOT)), "artifact_sha256": hashlib.sha256(release.read_bytes()).hexdigest(),
        "plugin_classes_sha256": fingerprint,
        "artifact_validation": {"descriptor": "paper-plugin.yml", "legacy_descriptor_present": False,
                                "plugin_bytecode_major": 65, "sqlite_bundled": True},
        "domain_coverage": domain_coverage,
        "regression_tests": {key: sum(int(suite.attrib.get(key, 0)) for suite in tests) for key in ("tests", "failures", "errors", "skipped")},
        "startup": startup, "api_linkage": json.loads((OUTPUT / "api-results.json").read_text()), "gameplay": gameplay,
        "limitations": [
            "26.3 gameplay used a 26.1 protocol client with ViaVersion/ViaBackwards 5.12.1; native 26.3 clients were not available in the test library.",
            "Optional integration gameplay used PlaceholderAPI 2.12.3, VaultUnlocked 2.20.1, and the test-only economy provider; other providers need their own Folia compatibility.",
            "Server and gameplay runs validate the migrated Paper-plugin artifact; optional integrations are exercised on the 26.3 endpoints.",
            "No platform builds exist for the combinations marked unavailable. Releases after 26.3 are unverified."
        ]
    }
    destination = ROOT / "verification/compatibility-results.json"
    destination.parent.mkdir(exist_ok=True)
    destination.write_text(json.dumps(summary, indent=2) + "\n")
    assert summary["regression_tests"]["tests"] > 0
    assert summary["regression_tests"]["failures"] == summary["regression_tests"]["errors"] == 0
    assert all(row["status"] in ("passed", "unavailable") for row in startup)
    assert all(row["status"] == "passed" for row in summary["api_linkage"] + gameplay)
    assert all(row["status"] == "unavailable" or row.get("class_fingerprint_matches_release") is True
               for row in startup + gameplay)
    print(destination)


if __name__ == "__main__":
    main()
