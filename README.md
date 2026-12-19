# Control Samsung (infrarrojo)

Control remoto para TV Samsung usando el emisor infrarrojo del celular.
Botones: Encender, Source, Mute, Home (Smart Hub), Menú, Info, flechas + OK,
Volver, Salir, Guía, Volumen, Canales y números. Volumen, canales y flechas
se repiten si mantienes presionado.

## Receptor 5.1

Botón "🔊 Receptor 5.1": control del receptor genérico (misma placa que el
Pyle PT694BT), con los mismos botones del control físico, por infrarrojo NEC.
Como sus códigos no están publicados, trae un escáner: envía códigos uno a uno,
tocas "¡Reaccionó!" cuando la pantalla del receptor cambia, buscas el código
exacto con ◀ / ▶ y lo asignas a un botón. El modo edición permite escribir o
borrar códigos a mano, y "Copiar códigos" los exporta como texto.

## Compilar en GitHub

1. Crea un repositorio nuevo en GitHub y sube todo el contenido de esta carpeta
   (incluida la carpeta oculta `.github`).
2. Entra a la pestaña **Actions**: la compilación parte sola (unos 5 minutos).
3. Abre la ejecución terminada y descarga **ControlSamsung-apk** en "Artifacts".
4. Descomprime el zip y pasa `app-debug.apk` al celular.
5. Instálalo (Android pedirá permitir "instalar apps de origen desconocido").
