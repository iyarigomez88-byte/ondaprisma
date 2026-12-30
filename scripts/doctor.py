#!/usr/bin/env python3
"""OndaPrisma preflight: read-only, local, no network or credentials in output."""
import argparse
import json
import os
import re
import shutil
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def required_sdk(root):
    """Return the SDK package suffix (37.0, 36.1, or legacy 36)."""
    gradle = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
    match = re.search(r"compileSdk\s*\{\s*version\s*=\s*release\((\d+)\)(?:\s*\{([^}]*)\})?", gradle)
    if match:
        major = int(match.group(1))
        minor_match = re.search(r"minorApiLevel\s*=\s*(\d+)", match.group(2) or "")
        minor = int(minor_match.group(1)) if minor_match else 0
    else:
        match = re.search(r"compileSdk\s*=\s*(\d+)\b", gradle)
        if not match:
            return None
        major, minor = int(match.group(1)), 0
    # SDK Manager uses the dotted major.minor identifier for API 37+.
    return f"{major}.{minor}" if major >= 37 or minor else str(major)


def platform_installed(sdk, version):
    return bool(sdk and version and (sdk / "platforms" / f"android-{version}" / "android.jar").is_file())


def sdk_location(root):
    candidates = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT")]
    properties = root / "local.properties"
    if properties.is_file():
        for line in properties.read_text(encoding="utf-8", errors="replace").splitlines():
            if line.startswith("sdk.dir="):
                location = line.split("=", 1)[1].replace(r"\:", ":").replace(r"\\", "\\")
                candidates.insert(0, location)
                break
    candidates.extend([str(Path.home() / "Android/Sdk"), str(Path.home() / "Library/Android/sdk")])
    localappdata = os.environ.get("LOCALAPPDATA")
    if localappdata:
        candidates.append(str(Path(localappdata) / "Android/Sdk"))
    return next((Path(p).expanduser() for p in candidates if p and Path(p).expanduser().is_dir()), None)


def java_version():
    executable = shutil.which("java")
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / ("java.exe" if os.name == "nt" else "java")
        if candidate.is_file():
            executable = str(candidate)
    if not executable:
        return None
    try:
        result = subprocess.run([executable, "-version"], capture_output=True, text=True, timeout=10, check=False)
    except (OSError, subprocess.SubprocessError):
        return None
    match = re.search(r'version\s+"(\d+)', result.stderr + result.stdout)
    return int(match.group(1)) if result.returncode == 0 and match else None


def diagnose(root=ROOT, scope="android"):
    records = []

    def add(name, passed, message, required=False):
        records.append({"name": name, "status": "OK" if passed else ("FAIL" if required else "WARN"),
                        "message": message, "required": required})

    jdk = java_version()
    minimum = 17 if scope == "jvm" else 21
    add("Java", jdk is not None and jdk >= minimum,
        f"Java {jdk}; mínimo {minimum}." if jdk else f"Instala JDK {minimum} o superior.", True)
    if scope == "jvm":
        add("Maven", bool(shutil.which("mvn") or shutil.which("mvn.cmd")),
            "Necesario para ejecutar las pruebas Kotlin/JVM.", True)
        required = ["qa/dsp-jvm/pom.xml", "scripts/test-dsp.py"]
        for flavor, names in [
            ("main", ["SignalDsp.kt", "WavEnvelope.kt", "LrcParser.kt", "PlaybackIntent.kt"]),
            ("test", ["SignalDspTest.kt", "WavEnvelopeTest.kt", "LrcParserTest.kt", "PlaybackIntentTest.kt"]),
        ]:
            required.extend(f"app/src/{flavor}/java/com/example/audio/{name}" for name in names)
        required.append("app/src/main/java/com/example/model/AudioTrackModels.kt")
        missing = [name for name in required if not (root / name).is_file()]
        add("Fuentes JVM", not missing, "Faltan: " + ", ".join(missing) if missing else "Fuentes y pruebas presentes.", True)
        return records
    add("Gradle Wrapper", all((root / p).is_file() for p in [
        "gradlew", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties"]),
        "Verifica que el checkout incluya gradlew, el JAR y las propiedades del wrapper.", True)
    sdk = sdk_location(root)
    add("Android SDK", sdk is not None, "Configura ANDROID_HOME o sdk.dir en local.properties si falta.", True)
    try:
        version = required_sdk(root)
    except OSError:
        version = None
    add("Plataforma Android", platform_installed(sdk, version),
        f"Se requiere SDK Manager: platforms;android-{version}." if version else "No se detectó compileSdk.", True)
    add("Build tools", bool(sdk and (sdk / "build-tools").is_dir() and any((sdk / "build-tools").iterdir())),
        "Instala Android SDK Build-Tools si faltan; Gradle puede requerir una versión concreta.", True)
    add("Firma debug", (root / "debug.keystore").is_file(),
        "Genera una llave debug con el comando del README; nunca la publiques.")
    add("Firebase", (root / "app/google-services.json").is_file(),
        "Sin configuración local, la IA puede no funcionar. No se inspeccionan credenciales.")
    add("Firma release", bool(os.environ.get("KEYSTORE_PATH") and os.environ.get("STORE_PASSWORD") and os.environ.get("KEY_PASSWORD")),
        "Comprueba la configuración de firma por separado. No se imprimen variables ni valores.")
    add("Pruebas", (root / "app/src/test/java/com/example/audio/SignalDspTest.kt").is_file(),
        "Pruebas DSP presentes; todavía deben ejecutarse.")
    return records


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--json", action="store_true", help="Salida estructurada.")
    parser.add_argument("--strict", action="store_true", help="Código 1 si falla un requisito de build.")
    parser.add_argument("--scope", choices=["android", "jvm"], default="android",
                        help="Diagnóstico del APK o de pruebas JVM sin Android SDK.")
    args = parser.parse_args()
    records = diagnose(scope=args.scope)
    if args.json:
        print(json.dumps({"project": "OndaPrisma", "scope": args.scope, "checks": records}, ensure_ascii=False, indent=2))
    else:
        print(f"OndaPrisma | Doctor · {args.scope}")
        for record in records:
            print(f"[{record['status']}] {record['name']}: {record['message']}")
    return int(args.strict and any(record["status"] == "FAIL" for record in records))


if __name__ == "__main__":
    raise SystemExit(main())
