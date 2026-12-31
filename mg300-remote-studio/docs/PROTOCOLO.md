# Protocolo MG-300 MKII

"Verificada" = probada por el autor de OpenTone en una MKII fw V3.0.0. **Ninguna confirmada aún en tu pedalera.**

USB `1fc9:8260`, MIDI de clase. SysEx: `F0 43 58 70 <cmd> <op> … F7` (op 00 leer, 01 escribir, 02 respuesta, 03 ack).

| Función | Mensaje | Estado |
|---|---|---|
| Identidad | `F0 43 58 00 F7` | Verificada |
| Preset actual | `15 00` | Verificada |
| Cambiar preset | `C0 n` | Verificada |
| Cambiar escena | `B0 50 s` (CC80) | Verificada |
| Leer escena en edición | `0C 00 p s` → 126 bytes | Verificada |
| Leer escena guardada | `0B 00 p s` | Verificada |
| Guardar | `0B 01 p s …` ×3, `07 01 p p …` | Verificada |
| Tempo | `03 00` / `03 01 hi lo x …` | Verificada |
| Orden de bloques | `0D 00` / `0D 01 …` | Verificada |
| Parámetros | CC 1–11, 14–77 | Verificada (mapa); nombres y rangos de algunos modelos: parcial |
| Aviso de modificado / TAP | `7E 02 14` / `7E 02 03` | Verificada |
| Archivo `.mg300MK2patch` | cabecera `11 00 00 00` + 3×126 bytes | Parcial |
| Batería: encender, ritmo, volumen | CC 81, 82, 83 | Parcial: tabla de QuickTone, sin probar en hardware |
| Looper: volumen / estado | CC 84 / CC 85 | Parcial: valores de CC85 desconocidos (la app los aprende) |
| Audio USB | `14 00` (solo lectura) | Parcial |
| IR, NAM, ajustes globales, looper, batería | — | Pendiente |
| Comandos `13`, `17`, `62` | responden "no soportado" | No compatible |

Codificación 8→7 bits: cada 2 bytes viajan como 3 (`Codec` en `core`).
