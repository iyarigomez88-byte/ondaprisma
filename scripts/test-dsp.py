#!/usr/bin/env python3
"""Run the production DSP, WAV, LRC and transport Kotlin tests on the JVM, without Android SDK."""
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    maven = shutil.which("mvn") or shutil.which("mvn.cmd")
    if not maven:
        print("Maven no está instalado. Usa Java 17+ y Maven, o el job DSP JVM de GitHub Actions.", file=sys.stderr)
        return 2
    with tempfile.TemporaryDirectory(prefix="ondaprisma-dsp-") as tmp:
        workspace = Path(tmp)
        shutil.copy2(ROOT / "qa/dsp-jvm/pom.xml", workspace / "pom.xml")
        # Copy the actual production files, not parallel/reimplemented test versions.
        for flavor, names in [
            ("main", ["SignalDsp.kt", "WavEnvelope.kt", "LrcParser.kt", "PlaybackIntent.kt"]),
            ("test", ["SignalDspTest.kt", "WavEnvelopeTest.kt", "LrcParserTest.kt", "PlaybackIntentTest.kt"]),
        ]:
            source = ROOT / f"app/src/{flavor}/java/com/example/audio"
            destination = workspace / f"src/{flavor}/kotlin"
            destination.mkdir(parents=True)
            for name in names:
                shutil.copy2(source / name, destination / name)
        shutil.copy2(ROOT / "app/src/main/java/com/example/model/AudioTrackModels.kt", workspace / "src/main/kotlin")
        result = subprocess.run([maven, "-B", "-f", str(workspace / "pom.xml"), "test"], check=False)
        reports = workspace / "target/surefire-reports"
        if reports.exists():
            shutil.copytree(reports, ROOT / "build/qa/dsp-jvm", dirs_exist_ok=True)
        return result.returncode


if __name__ == "__main__":
    raise SystemExit(main())
