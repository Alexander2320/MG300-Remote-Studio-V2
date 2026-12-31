# Instalar en el Redmi Note 12 y primera conexión

**Nada de esto está probado todavía en hardware.**

## Descargar el APK
1. En el navegador del teléfono entra a tu repositorio e inicia sesión en GitHub.
2. **Actions → Compilar APK →** la ejecución más reciente con marca verde.
3. En **Artifacts**, descarga `MG300-Remote-Studio-apk` (es un ZIP).
4. En la app Archivos, descomprímelo: dentro está `app-debug.apk`.

## Instalar
1. Toca `app-debug.apk`.
2. Si Xiaomi lo pide, permite **instalar apps desconocidas** para Archivos y repite.
3. Si aparece el análisis de seguridad, revisa el aviso y continúa la instalación.

## Conectar en solo lectura
1. Cierra QuickTone en cualquier otro equipo y desconecta la pedalera de la computadora.
2. Pedalera encendida con su adaptador; volumen del amplificador o audífonos bajo.
3. Teléfono: **Ajustes → Ajustes adicionales → OTG** (se apaga tras 10 minutos sin uso).
4. Conecta un cable USB-C de datos entre ambos. Si no aparece, invierte los extremos o usa un adaptador OTG.
5. Abre la app. **Deja activado Solo lectura.**
6. Pestaña **Conexión**: anota ID USB (esperado `1fc9:8260`), modelo (`MG300V2`) y firmware.
7. Pestaña **Pedalera**: compara número y nombre del preset con la pantalla de la pedalera.
8. Pestaña **MIDI Lab**: gira una perilla en la pedalera; deben aparecer mensajes entrantes (←).
   Los salientes (→) deben ser solo "leer" e "identidad".
9. **Presets → Respaldar los 72 presets → Exportar** y guarda el archivo fuera del teléfono.
10. Exporta la captura de MIDI Lab y envíamela junto con el firmware.

En solo lectura funcionan las escenas y JAM; los presets se cambian desde la pedalera.

## Probar JAM
1. **Batería:** pulsa Iniciar y Parar. Prueba ritmo y volumen.
2. **Looper:** toca "Grabar ?" y luego pulsa grabar en el pedal. Repite con cada acción.
3. Si algún botón se queda esperando, el pedal no envía ese código: usa **Probar** (empieza en 0) y **Asignar**.
4. Envíame la captura de MIDI Lab: con ella confirmamos los códigos.
