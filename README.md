# Control Receptor (infrarrojo)

App aparte para el receptor 5.1 genérico (misma placa que el Pyle PT694BT).
Se instala al lado de Control Samsung sin reemplazarla (identificador
`cl.arqiweb.controlreceptor`). Solo usa el emisor infrarrojo: no pide internet.

- Los mismos botones del control físico, por infrarrojo NEC (38 kHz).
- Escáner: envía códigos uno a uno; tocas "¡Reaccionó!" cuando la pantalla del
  receptor cambia, buscas el código exacto con ◀ / ▶ y lo asignas a un botón.
- Modo edición para escribir o borrar códigos a mano, y "Copiar códigos" para
  exportarlos como texto.

Esta rama (`receptor-escaner`) compila su propio APK en Releases con el nombre
"Control Receptor". La rama `main` sigue siendo Control Samsung.
