# 🌈 OndaPrisma

**DEL SONIDO A LA GEOMETRÍA · BLACKMAMBA ENGINEERING** Un laboratorio audiovisual Android nativo diseñado por **Iyari Cancino Gómez — Iyari Gómez**.

OndaPrisma integra reproducción local, procesamiento digital de señales (DSP), escenarios visuales, monitor vocal y edición de letras karaoke. La rama de desarrollo conserva la identidad y las funciones de la versión 3.0 mientras mejora la fidelidad de las mediciones.

> Un prisma descompone la luz; OndaPrisma transforma audio en experiencia visual.

## Funciones
- Reproductor local mediante Storage Access Framework; MP3, WAV y otros formatos que soporte el decodificador Android.
- Captura mono de reproducción con Android Visualizer, o de voz mediante AudioRecord.
- FFT radix-2 con ventana Hann, RMS relativo a escala digital y estimación monofónica de tono basada en YIN.
- Geometrías, paletas, vúmetros, síntesis de tonos y escenas guardadas.
- Envolvente temporal WAV/PCM por bloques y decodificación progresiva de formatos comprimidos.
- Biblioteca sin pista demo, transporte compartido entre reproductor y karaoke, asociación automática de LRC/TXT del mismo nombre, y Auto-sync opcional con el audio local mediante Firebase AI/Gemini.

## Arquitectura

```mermaid
flowchart TD
    File[Audio local] --> Player[MediaPlayerController]
    File --> Envelope[WaveformExtractor / WavEnvelope]
    Mic[Micrófono] --> Engine[AudioAnalyzerEngine]
    Player --> Engine
    Engine --> DSP[SignalDsp: FFT, RMS, YIN]
    DSP --> State[AudioFrame / StateFlow]
    Envelope --> State
    State --> UI[Jetpack Compose]
    User[Consentimiento explícito] --> AI[LyricsAiRepository]
    AI --> LRC[LrcParser]
    LRC --> UI
```

## Qué significa la señal del escenario

| Etiqueta | Interpretación |
|---|---|
| PCM real • mono | Forma de onda capturada por Android; las dos barras reproducen el mismo nivel mono. |
| Micrófono • mono | Señal del micrófono con estimación monofónica de tono, no reconocimiento de acordes. |
| Sintetizador | Señal generada internamente; puede existir representación geométrica calculada. |
| Animación estimada | Recurso visual decorativo cuando la captura no está disponible. No es una medición de audio. |
| Sin señal | Captura inactiva o todavía no disponible. |

RMS dBFS es relativo a la señal digital capturada por Android (no dB SPL ni medición acústica calibrada). El Visualizer de Android entrega una representación mono de baja resolución: **no** permite deducir canales L/R independientes. La detección de pulsos sigue siendo heurística; no es un detector de BPM validado. No se estima una nota única en una mezcla polifónica.

Los archivos importados en versiones anteriores carecen de procedencia de envolvente verificable; reimpórtalos para recalcularla. Los WAV PCM de 8/16/24/32 bits y float IEEE de 32 bits estándar se analizan de principio a fin con memoria acotada. Formatos extensibles, RF64 y otros codecs dependen de la compatibilidad Android.

## Privacidad y karaoke

- La reproducción, visualización, captura vocal y LRC funcionan localmente. La biblioteca empieza vacía; las canciones locales previamente guardadas se restauran sin reproducción automática.
- Selecciona juntos `Cancion.mp3` y `Cancion.lrc` (o TXT) para vincularlos por nombre. LRC usa el reloj real de MediaPlayer, incluyendo pausas, velocidad y saltos; TXT sin tiempos conserva una distribución aproximada.
- Auto-sync requiere autorización por pista: envía el archivo local completo (máximo 12 MiB) y la letra existente, si hay, a Firebase AI/Gemini. El modelo intenta alinear el texto aportado o transcribir exclusivamente lo audible; sin fuentes externas. No se envía audio sin aceptación. Puede consumir datos y cuota.
- Se descartan respuestas con marcas inválidas, desordenadas o fuera del audio, o con texto distinto al suministrado. El resultado se guarda y se marca como estimado: aún falta medir precisión con canciones autorizadas. La edición manual sigue disponible; si falla, se conserva el texto previo.
- La app pausa la reproducción/síntesis y detiene el micrófono al abandonar el primer plano. No es todavía un reproductor de fondo basado en MediaSession.

## Lanzador seguro para Termux

OndaPrisma es una app Android nativa, no un proyecto Python. No requiere `.venv` para ejecutar las pruebas Kotlin ni FFmpeg para activar el entorno. El lanzador no usa root, no solicita acceso al almacenamiento, no modifica el perfil de la shell, no actualiza el sistema ni elimina datos del usuario.

Instala Git y clona en una ruta absoluta fija (se usa `OndaPrisma-src` para no tocar directorios anteriores). Si la ruta ya existe, verifica el checkout antes de ejecutar nada:

```bash
pkg install -y git python
dest="$HOME/OndaPrisma-src"
(
  set -e
  if [ ! -e "$dest" ] && [ ! -L "$dest" ]; then
    git clone --branch develop/prisma-dsp https://github.com/iyarigomez88-byte/ondaprisma.git "$dest"
  fi
  [ ! -L "$dest" ] && [ -d "$dest/.git" ] || { echo "Ruta ocupada; no se modifica nada."; exit 1; }
  [ "$(git -C "$dest" remote get-url origin)" = "https://github.com/iyarigomez88-byte/ondaprisma.git" ] || exit 1
  [ "$(git -C "$dest" branch --show-current)" = "develop/prisma-dsp" ] || exit 1
  bash "$dest/scripts/ondaprisma.sh" doctor
)
```

Después, desde cualquier directorio:

```bash
# Instala las herramientas de JVM (solo la primera vez).
bash "$HOME/OndaPrisma-src/scripts/ondaprisma.sh" setup
# Ejecuta las pruebas Kotlin/JVM reales, sin Android SDK.
bash "$HOME/OndaPrisma-src/scripts/ondaprisma.sh" test
# Actualiza solo si la rama está limpia y se puede avanzar sin reescritura.
bash "$HOME/OndaPrisma-src/scripts/ondaprisma.sh" update
```

El comando `doctor jvm --strict` comprueba los requisitos de pruebas; `doctor android --strict` comprueba los del APK. Para construir el APK usa `bash scripts/ondaprisma.sh build` en un host compatible con Android SDK. **No se considera validada la compilación Android nativa dentro de Termux.** Alternativamente, descarga el artefacto `ondaprisma-debug` del job Android QA de GitHub Actions si la compilación fue exitosa; extrae el ZIP y abre el APK local con `bash scripts/ondaprisma.sh open-apk /ruta/absoluta/app-debug.apk`. Android decide los permisos de instalación y la compatibilidad de la firma. No desinstales una versión anterior para resolver una firma incompatible sin respaldar tus datos.

Si habías creado un entorno Python por error, no lo necesitas para este flujo. Mantén tu directorio anterior intacto; no hay que borrarlo ni recrearlo.

## Doctor — diagnóstico del entorno

El preflight local comprueba Java, Gradle Wrapper, Android SDK, herramientas de compilación, firma y configuración Firebase sin imprimir credenciales ni instalar nada. En Windows usa PowerShell o CMD; en Termux/Linux, una terminal.

```bash
python scripts/doctor.py
python scripts/doctor.py --json
python scripts/doctor.py --strict
python scripts/doctor.py --scope jvm --strict
```

Las advertencias de Firebase/firma no son fallos del motor offline. `--strict` devuelve 1 si faltan requisitos básicos del build.

## Desarrollo y pruebas

Requisitos definidos por el proyecto existente: JDK 21, Android SDK 37.0 (`sdkmanager "platforms;android-37.0" "build-tools;36.0.0"`) y Gradle Wrapper. La configuración Firebase y las claves de firma de release se gestionan por separado. No se publican credenciales.

```bash
# Generar llave de pruebas solo si no existe (no sustituye una llave de distribución).
keytool -genkeypair -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -dname "CN=Android Debug,O=Android,C=US" -keyalg RSA -keysize 2048 -validity 3650
bash gradlew :app:testDebugUnitTest :app:assembleDebug
```

El pipeline Android QA ejecuta también un job JVM independiente del SDK, con las mismas fuentes SignalDsp/WavEnvelope/LrcParser/PlaybackIntent y sus pruebas JUnit. En una máquina con Java y Maven: `bash scripts/ondaprisma.sh test`. También ejecuta pruebas de seguridad del lanzador antes de las pruebas Kotlin. El job Android conserva resultados y APK debug si su compilación termina correctamente. El primer build deberá confirmar SDK, dependencias, configuración y compatibilidad reales. Un APK debug usa firma de pruebas; no reemplaza directamente una instalación con otra firma.

## Roadmap de ingeniería

[Plan técnico por etapas y criterios de aceptación →](docs/ROADMAP.md)

- [x] FFT/Hann, YIN monofónico, snapshots de captura, RMS digital.
- [x] Envolvente completa WAV, bandas sin bins perdidos y procedencia explícita.
- [x] Consentimiento de IA, letras aproximadas identificadas y correcciones LRC.
- [x] Pruebas de regresión escritas y configuración de CI.
- [ ] Verificar compilación y ejecución en dispositivos físicos.
- [ ] Medición estéreo real mediante una ruta PCM multicanal (por ejemplo, Media3 AudioProcessor).
- [x] Auto-sync asistido por audio con consentimiento, validación LRC, caché local y transporte karaoke compartido.
- [ ] Validar precisión temporal del Auto-sync con audio autorizado; investigar alineación fonética offline.
- [ ] Espectrograma, estimación de BPM y benchmarks de latencia, consumo y FPS.
- [ ] Exportación audiovisual con material propio o autorizado.
- [ ] Seleccionar licencia de distribución con el autor.

**BlackMamba · OndaPrisma**
