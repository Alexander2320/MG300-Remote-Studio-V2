# MG300 Remote Studio: análisis técnico

## Lo esencial
Existe un editor de código abierto para la **MG-300 MKII** (OpenTone, Linux, licencia MIT) cuyo autor documentó
el protocolo probando en hardware con **firmware V3.0.0** (compilación `20260708110000`). Esta app se apoya en él.
**Nada se ha probado todavía en tu pedalera ni en tu teléfono.**

## 1. Qué podemos controlar
Con certeza en *tu* unidad: nada aún. Verificado por terceros en una MKII con fw V3.0.0:

- Identificar la pedalera y leer firmware.
- Leer los 72 presets (36 de usuario, 36 de fábrica) y sus 3 escenas.
- Cambiar de preset (Program Change) y de escena (CC80).
- Encender/apagar bloques, cambiar modelo y mover parámetros (CC 1–11 y 14–76).
- Recibir los cambios hechos en la pedalera.
- Leer y ajustar el tempo, reordenar la cadena.
- Guardar, renombrar y copiar presets (3 escrituras `0B` + confirmación `07`).

## 2. Qué falta por descubrir
| Función | Estado | Qué se sabe |
|---|---|---|
| Cargar IR propios (24 espacios, 512 muestras según OpenTone) | Pendiente | Probablemente comandos `09`/`10` con CRC; formato desconocido |
| Audio USB: Normal / Reamp / Dry Out / Loopback | Pendiente | `14` se puede leer (43 bytes); no se sabe escribir. Se cambia en la pedalera |
| Modelos NAM | Pendiente | Transferencia de archivos sin documentar |
| Ajustes globales, looper, batería, imagen de arranque | Pendiente | `18` y `19` responden a lectura |
| Wah (modelo) y asignación del pedal de expresión | Parcial | Nombres de wah supuestos; la app no los edita |
| Modelos intercambiables CMP↔EFX↔MOD | Parcial | La codificación (bit 0x20) es probable, no confirmada |
| Unidades reales (dB, Hz, ms) | Parcial | La app muestra el valor crudo |

## 3. Arquitectura
- **`core`** (Kotlin puro, probado en PC): `protocol`, `midi`, `effects`, `presets`, `repository`, `diagnostics`.
- **`app`** (Android): `midi` (Android MIDI API), `usb` (diagnóstico), `viewmodel`, `ui` (Compose, MVVM).

Se usa la **Android MIDI API** para comunicar y la USB Host API solo para enumerar: reclamar la interfaz USB
directamente quitaría el puerto al servicio MIDI del sistema.

Las escenas y el editor de efectos viven en `repository` y `effects`. **Room** todavía no se usa: los respaldos son
archivos JSON (compatibles con OpenTone) y el registro es un archivo de texto. Room tendrá sentido con la biblioteca (Fase 5).

## 4. Pantallas
- **Pedalera:** estado, solo lectura, preset, S1/S2/S3, guardar, sincronizar, cadena gráfica, editor con perillas, tempo.
- **Presets:** lista de 72, exportar, importar, respaldo completo, restaurar.
- **MIDI Lab:** tráfico, filtros, marcas, exportar y comparar capturas, comparar escenas byte a byte, envío filtrado.
- **Conexión:** diagnóstico USB/MIDI y registro de operaciones.

## 5. Dificultades con el Redmi Note 12
- **OTG de Xiaomi:** hay que activarlo y se apaga tras 10 minutos sin uso.
- **Cable:** debe transportar datos y dejar al teléfono como *host*. Si no aparece con C–C, prueba invertir extremos o un adaptador OTG.
- **Audio:** la pedalera también es interfaz de audio USB; Android puede enviar a ella el sonido del teléfono.
- **Alimentación:** usa la pedalera con su propio adaptador.
- **Puerto exclusivo:** otra app MIDI abierta puede impedir la conexión.
- **Ritmo:** se dejan 40 ms entre mensajes SysEx; a veces la pedalera ignora una escritura y se reintenta.

## 6. Cómo descubrir comandos
En Android la app **no puede espiar a QuickTone** (corre en PC). Hay dos vías:
1. **Desde el teléfono (MIDI Lab):** observar lo que la pedalera anuncia al tocarla y comparar la escena antes/después.
2. **Con una computadora prestada:** capturar QuickTone con Wireshark + USBPcap mientras se hace *una* acción
   (p. ej. cargar un IR). Es la vía realista para IR y audio USB.

Nunca se envían comandos de escritura adivinados.

## 7. Plan y pruebas
| Fase | Estado |
|---|---|
| 1 Arquitectura y app base | Código escrito; APK sin compilar |
| 2 USB/MIDI | Código escrito; sin probar en teléfono |
| 3 Protocolo | Base documentada; falta confirmar en tu unidad |
| 4–5 Presets, escenas, editor | Lógica probada con doble de pruebas; sin probar en hardware |
| 6 IR y avanzado | Pendiente de investigación |
| 7 Pruebas y compilación | Pendiente: GitHub Actions y `PRUEBAS.md` |
