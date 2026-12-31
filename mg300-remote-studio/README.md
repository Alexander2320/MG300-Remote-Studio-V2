# MG300 Remote Studio 0.2.0

Editor Android (no oficial) para la NUX MG-300 MKII por USB-C OTG.
**Estado: el núcleo está probado en PC; la app Android aún no se ha compilado ni probado en hardware.**

## Compilar el APK
**GitHub Actions (sin computadora):** sube esta carpeta a un repositorio (incluida `.github`), abre
*Actions → Compilar APK*, y descarga el artefacto `MG300-Remote-Studio-apk`.

**Android Studio:** abre la carpeta y ejecuta `./gradlew :core:test :app:assembleDebug`.
El APK queda en `app/build/outputs/apk/debug/`. Requiere JDK 17 y Android SDK 35.

En el Redmi: abre el APK y permite "instalar apps desconocidas".

`app/debug.keystore` es una clave de depuración para poder actualizar sin desinstalar; no la uses para publicar.

## Seguridad
- **La escritura de presets está desactivada** en esta versión.
- Arranca siempre en **Solo lectura**. En ese modo sí funcionan las escenas y la pestaña JAM (controles de directo).
- Antes de cada escritura respalda el destino; después relee y compara.
- Solo escribe presets de usuario, y solo con el firmware verificado.

Ver `docs/ANALISIS.md`, `docs/PROTOCOLO.md`, `docs/PRUEBAS.md` y `NOTICE.md`.
