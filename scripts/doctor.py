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
    gradle = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
    match = re.search(r"compileSdk\s*\{\s*version\s*=\s*release\((\d+)\)", gradle)
    if not match:
        match = re.search(r"compileSdk\s*=\s*(\d+)", gradle)
    return int(match.group(1)) if match else None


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


def diagnose(root=ROOT):
    records = []

    def add(name, passed, message, required=False):
        records.append({"name": name, "status": "OK" if passed else ("FAIL" if required else "WARN"),
                        "message": message, "required": required})

    jdk = java_version()
    add("Java", jdk is not None and jdk >= 17, f"Java {jdk}; CI usa 21." if jdk else "Instala JDK 21.", True)
    add("Gradle Wrapper", all((root / p).is_file() for p in [
        "gradlew", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties"]),
        "Verifica que el checkout incluya gradlew, el JAR y las propiedades del wrapper.", True)
    sdk = sdk_location(root)
    add("Android SDK", sdk is not None, "Configura ANDROID_HOME o sdk.dir en local.properties si falta.", True)
    try:
        version = required_sdk(root)
    except OSError:
        version = None
    add("Plataforma Android", bool(sdk and version and (sdk / "platforms" / f"android-{version}" / "android.jar").is_file()),
        f"Se requiere platform android-{version}." if version else "No se detectó compileSdk.", True)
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
    args = parser.parse_args()
    records = diagnose()
    if args.json:
        print(json.dumps({"project": "OndaPrisma", "checks": records}, ensure_ascii=False, indent=2))
    else:
        print("OndaPrisma | Doctor")
        for record in records:
            print(f"[{record['status']}] {record['name']}: {record['message']}")
    return int(args.strict and any(record["status"] == "FAIL" for record in records))


if __name__ == "__main__":
    raise SystemExit(main())
