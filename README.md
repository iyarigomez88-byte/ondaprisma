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
- Karaoke mediante LRC/TXT importado y edición manual; generación **opt-in** de letras originales con tiempos aproximados mediante Firebase AI/Gemini.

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

- Las pistas y la captura vocal se procesan localmente.
- Solo cuando el usuario acepta generar una letra se envían título, artista y duración a Firebase AI/Gemini. El audio no se envía.
- Los textos generados son originales y sus tiempos son estimados; no constituyen transcripción ni alineación fonética de la canción.
- La app pausa la reproducción/síntesis y detiene el micrófono al abandonar el primer plano. No es todavía un reproductor de fondo basado en MediaSession.

## Doctor — diagnóstico del entorno

El preflight local comprueba Java, Gradle Wrapper, Android SDK, herramientas de compilación, firma y configuración Firebase sin imprimir credenciales ni instalar nada. En Windows usa PowerShell o CMD; en Termux/Linux, una terminal.

```bash
python scripts/doctor.py
python scripts/doctor.py --json
python scripts/doctor.py --strict
```

Las advertencias de Firebase/firma no son fallos del motor offline. `--strict` devuelve 1 si faltan requisitos básicos del build.

## Desarrollo y pruebas

Requisitos definidos por el proyecto existente: JDK 21, Android SDK 37 y Gradle Wrapper. La configuración Firebase y las claves de firma de release se gestionan por separado. No se publican credenciales.

```bash
# Generar llave de pruebas solo si no existe (no sustituye una llave de distribución).
keytool -genkeypair -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -dname "CN=Android Debug,O=Android,C=US" -keyalg RSA -keysize 2048 -validity 3650
bash gradlew :app:testDebugUnitTest :app:assembleDebug
```

El pipeline Android QA ejecuta también un job JVM independiente del SDK, con las mismas fuentes SignalDsp/WavEnvelope y sus 10 pruebas JUnit. En una máquina con Java y Maven: `python scripts/test-dsp.py`. El job Android conserva resultados y APK debug si su compilación termina correctamente. El primer build deberá confirmar SDK, dependencias, configuración y compatibilidad reales. Un APK debug usa firma de pruebas; no reemplaza directamente una instalación con otra firma.

## Roadmap de ingeniería

[Plan técnico por etapas y criterios de aceptación →](docs/ROADMAP.md)

- [x] FFT/Hann, YIN monofónico, snapshots de captura, RMS digital.
- [x] Envolvente completa WAV, bandas sin bins perdidos y procedencia explícita.
- [x] Consentimiento de IA, letras aproximadas identificadas y correcciones LRC.
- [x] Pruebas de regresión escritas y configuración de CI.
- [ ] Verificar compilación y ejecución en dispositivos físicos.
- [ ] Medición estéreo real mediante una ruta PCM multicanal (por ejemplo, Media3 AudioProcessor).
- [ ] Alineación de letras suministradas por el usuario con el audio real; conservar edición manual y medir error temporal.
- [ ] Espectrograma, estimación de BPM y benchmarks de latencia, consumo y FPS.
- [ ] Exportación audiovisual con material propio o autorizado.
- [ ] Seleccionar licencia de distribución con el autor.

**BlackMamba · OndaPrisma**
