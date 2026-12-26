# OndaPrisma · Prisma Roadmap

**Autor: Iyari Cancino Gómez (Iyari Gómez)**

Una arquitectura evolutiva: medir → validar → crear → compartir. Las etapas dependen de criterios de aceptación, no de fechas ficticias.

| Etapa | Entregable | Criterio de salida |
|---|---|---|
| 3.x — DSP Foundation | FFT Hann, YIN, RMS, identificación de señales, envolventes y privacidad | Pruebas unitarias y build debug exitosos; prueba de inicio/reproducción/micrófono en dispositivo. |
| 3.x — Hardening | Permisos, ciclo de vida, archivos inválidos, cancelación, almacenamiento, errores | Sin crash ni micrófono/tareas de captura persistentes tras salir; informe de memoria/CPU. |
| 3.x — Karaoke Core | Biblioteca sin demo, transporte compartido, LRC asociado y Auto-sync opt-in | Inicio sin demo, pausa durante preparación, letras siguiendo reloj real; prueba física del Auto-sync con audio autorizado. |
| 4.0 — Prisma DSP Lab | AudioProcessor PCM multicanal, frecuencia/bandas físicas, analizador espectral, BPM | Canales L/R aislados verificados; tolerancias documentadas con señales de referencia; medición de latencia. |
| 4.1 — Prisma Vocal Lab | Afinador, confianza de pitch, alineación de letras suministradas, editor temporal | Error de afinación y alineación medido contra muestras autorizadas; modo sin conexión cuando sea viable. |
| 4.2 — Prisma Visual Engine | Escenas GPU, geometría 3D, presets y render adaptativo | Benchmarks en teléfono real; controles de carga, caída de FPS y batería. |
| 4.3 — Prisma Creator | Exportar 9:16, 1:1 y 16:9 con audio propio/autorizado | Render con duración/sincronización verificadas, validación de salida y manejo de cancelación. |
| 5.0 — Producto | MediaSession, accesibilidad, firma y distribución | QA de dispositivos, privacidad, licencias y versión firmada por el autor. |

## Doctor y QA

```bash
python scripts/doctor.py
python scripts/doctor.py --json
python scripts/doctor.py --strict
python scripts/test-dsp.py # requiere Maven y Java, no Android SDK
bash gradlew :app:testDebugUnitTest :app:assembleDebug
```

Doctor no instala paquetes, modifica cuentas, utiliza claves ni realiza solicitudes de red. Informa de requisitos y recomendaciones; no certifica la compilación ni la conectividad de Firebase.

### Pruebas de dispositivo pendientes
- Importar WAV mayor de 4 MB, MP3 y un archivo inválido; comparar inicio, mitad y final.
- Cambiar canción de forma rápida, hacer seek, pausa y retomar; probar modo sin permiso de micrófono.
- Comparar un tono de referencia y silencio con el monitor vocal; no afirmar precisión hasta medirla.
- Salir de la app y confirmar que se detienen captura y síntesis.
- Iniciar sin canciones y quitar la última; verificar que no se reproduce ni reaparece demo.
- En karaoke, pulsar pausa antes de que termine la preparación, reanudar, saltar a una línea y cambiar velocidad.
- Importar juntos audio y LRC del mismo nombre; verificar asociación y pausa del resaltado.
- Cancelar Gemini; comprobar que no hay llamada automática. Probar un fallo de red y conservar la letra previa. Comparar tiempo de inicio de cada línea con anotaciones humanas sobre audio autorizado; registrar error mediano en ms.
- Medir CPU, RAM, batería, FPS y estabilidad en el dispositivo objetivo.

## Decisiones abiertas
- SDK y compatibilidad con dispositivos de destino.
- Método de alineación fonética local o en nube con consentimiento.
- Licencia del código y de los recursos; no se declara una licencia sin la decisión del autor.
