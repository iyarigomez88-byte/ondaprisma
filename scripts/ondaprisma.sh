#!/usr/bin/env bash
# OndaPrisma launcher: no venv, no global upgrades, no implicit deletion.
set -euo pipefail
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"
cd -- "$ROOT"
fail() { printf 'OndaPrisma: %s\n' "$*" >&2; exit 2; }
need() { command -v "$1" >/dev/null 2>&1 || fail "Falta $1. En Termux ejecuta: bash scripts/ondaprisma.sh setup"; }
choose_python() { PYTHON="$(command -v python3 || command -v python)" || fail "Falta Python. En Termux ejecuta setup."; }
is_termux() { [[ -n "${TERMUX_VERSION:-}" || "${PREFIX:-}" == */com.termux/files/usr ]]; }
[[ -f app/build.gradle.kts && -f scripts/doctor.py ]] || fail "Raíz de OndaPrisma inválida."
cmd="${1:-help}"
if [[ $# -gt 0 ]]; then shift; fi
case "$cmd" in
  help|-h|--help)
    cat <<'HELP'
OndaPrisma | Lanzador
  setup        Instala Git, Python, JDK y Maven en Termux (acción explícita).
  doctor       Diagnóstico de JVM y Android; no instala nada.
  doctor jvm|android [--strict|--json]  Diagnóstico específico.
  test         Ejecuta las pruebas Kotlin/JVM reales sin Android SDK.
  build        Compila y prueba el APK debug en un host Android SDK compatible.
  update       Actualiza develop/prisma-dsp solo si el checkout está limpio.
  open-apk RUTA  Abre un APK local en el instalador de Android (Termux).
HELP
    ;;
  setup)
    [[ $# == 0 ]] || fail "setup no recibe argumentos."
    is_termux || fail "setup solo está destinado a Termux."
    need pkg
    pkg install -y git python openjdk-21 maven
    ;;
  doctor)
    choose_python
    if [[ $# == 0 ]]; then
      "$PYTHON" scripts/doctor.py --scope jvm
      "$PYTHON" scripts/doctor.py --scope android
    else
      scope="$1"; shift
      [[ "$scope" == jvm || "$scope" == android ]] || fail "Utiliza doctor jvm o doctor android."
      exec "$PYTHON" scripts/doctor.py --scope "$scope" "$@"
    fi
    ;;
  test)
    [[ $# == 0 ]] || fail "test no recibe argumentos."
    choose_python
    "$PYTHON" scripts/doctor.py --scope jvm --strict
    exec "$PYTHON" scripts/test-dsp.py
    ;;
  build)
    [[ $# == 0 ]] || fail "build no recibe argumentos."
    if is_termux; then
      fail "La compilación Android nativa no está validada en Termux. Usa Android Studio/JDK 21 en un host compatible o el APK del job Android QA en GitHub."
    fi
    choose_python
    "$PYTHON" scripts/doctor.py --scope android --strict
    # Never replace a signing key. Generate only when necessary.
    if [[ ! -e debug.keystore && ! -L debug.keystore ]]; then
      need keytool
      tmp="$(mktemp -d "$ROOT/.debug-key.XXXXXXXX")"
      trap 'rm -f -- "$tmp/debug.keystore"; rmdir -- "$tmp"' EXIT
      keytool -genkeypair -keystore "$tmp/debug.keystore" -storepass android -alias androiddebugkey -keypass android -dname "CN=Android Debug,O=Android,C=US" -keyalg RSA -keysize 2048 -validity 3650
      ln -- "$tmp/debug.keystore" "$ROOT/debug.keystore" || fail "No se pudo crear la llave sin sobrescribir."
    fi
    [[ -f debug.keystore && ! -L debug.keystore ]] || fail "debug.keystore no es un archivo regular."
    bash gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
    printf 'APK: %s/app/build/outputs/apk/debug/\n' "$ROOT"
    ;;
  update)
    [[ $# == 0 ]] || fail "update no recibe argumentos."
    need git
    [[ "$(git rev-parse --show-toplevel 2>/dev/null)" == "$ROOT" ]] || fail "No es la raíz de un checkout Git."
    origin="$(git remote get-url origin 2>/dev/null)" || fail "No hay origin."
    case "$origin" in
      https://github.com/iyarigomez88-byte/ondaprisma|https://github.com/iyarigomez88-byte/ondaprisma.git|git@github.com:iyarigomez88-byte/ondaprisma.git) ;;
      *) fail "origin no es el repositorio oficial de OndaPrisma." ;;
    esac
    [[ "$(git branch --show-current)" == develop/prisma-dsp ]] || fail "Rama distinta de develop/prisma-dsp; no se cambia automáticamente."
    [[ -z "$(git status --porcelain --untracked-files=normal)" ]] || fail "Hay cambios locales. Guárdalos antes de actualizar; no se ha borrado nada."
    git pull --ff-only origin develop/prisma-dsp
    ;;
  open-apk)
    [[ $# == 1 ]] || fail "Indica la ruta absoluta de un APK local."
    is_termux || fail "open-apk solo está destinado a Termux."
    need termux-open
    # Require an absolute path to avoid ambiguity after cd.
    apk="$1"
    [[ "$apk" == /* && "$apk" == *.apk && -f "$apk" ]] || fail "No se encontró un archivo APK en la ruta absoluta indicada."
    exec termux-open "$apk"
    ;;
  *) fail "Comando desconocido: $cmd. Consulta help." ;;
esac
