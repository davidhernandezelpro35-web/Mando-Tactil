# Mando Táctil

App Android (Java, sin dependencias externas) que convierte el teléfono en un mando de juego Bluetooth. Se anuncia como un **gamepad HID**, así que PC, TV, consolas compatibles u otros móviles lo ven como un mando común.

- Controles en pantalla con multitáctil: 2 sticks, cruceta de 4 direcciones (una a la vez), botones A/B/X/Y, LB/RB/LT/RT, SELECT/START/HOME y L3/R3 opcionales.
- Editor integrado: mover, cambiar tamaño, reasignar botón, añadir, borrar, opacidad y restaurar. Se guarda solo.
- Requiere **Android 9 (API 28) o superior** y un teléfono cuyo fabricante no haya desactivado el perfil *HID Device* de Bluetooth.

## Usar el mando

1. Abre la app y pulsa **Activar mando** (acepta los permisos de Bluetooth).
2. Pulsa **Hacerlo visible** y, desde el otro dispositivo, busca Bluetooth y empareja «Mando Tactil».
3. Si no conecta solo, usa **Conectar a un dispositivo emparejado**.
4. Pulsa **Abrir mando táctil**. El estado de la conexión aparece arriba.

Solo una app a la vez puede registrarse como dispositivo HID; si falla, cierra otras apps de mando o teclado Bluetooth.

## Personalizar los controles

En el mando, toca **☰ → Editar controles**:

| Acción | Cómo |
|---|---|
| Mover | Arrastra el control |
| Tamaño | Selecciónalo y usa **Tamaño − / ＋** |
| Reasignar | Selecciónalo y pulsa **Asignar** (botón o stick izquierdo/derecho) |
| Añadir | **＋ Añadir** (botón, cruceta o stick). Un botón nuevo se crea paso a paso: qué botón es → forma (círculo o rectángulo redondeado) → su nombre, un texto propio o una imagen PNG. Si cancelas en cualquier paso, no se crea nada |
| Forma, texto o imagen | Selecciona un botón y pulsa **Aspecto** |
| Borrar | Selecciónalo y pulsa **Borrar** |
| Transparencia | **Opacidad** cambia entre 30, 50, 70 y 90 % |
| Volver al diseño original | **Restaurar** |

Pulsa **✔ Listo** (o Atrás) para salir del editor.

## Mapeo HID

Los botones siguen la numeración de un mando Xbox por Bluetooth: A=1, B=2, X=4, Y=5, LB=7, RB=8, SELECT=11, START=12, HOME=13, L3=14, R3=15. Sticks en X/Y (izquierdo) y Z/Rz (derecho); gatillos LT/RT como ejes Brake/Accelerator; cruceta como hat (solo N, E, S u O: nunca dos direcciones a la vez). Si algún juego los asigna distinto, se corrige en `GamepadState.java` y en el descriptor de `HidGamepad.java`.

## Estructura

```
app/src/main/java/com/mandotactil/gamepad/
  MainActivity.java     pantalla principal: pasos para activar, emparejar y jugar
  Ui.java               paleta, botones y formas compartidas por las dos pantallas
  GamepadActivity.java  mando a pantalla completa y barra de edición
  ControlsView.java     dibujo, multitáctil y edición de los controles
  ControlElement.java   un control (tipo, posición, tamaño, asignación, forma, texto, imagen)
  LayoutStore.java      diseño por defecto, guardado en JSON e imágenes de los botones
  GamepadState.java     estado del mando -> informe HID de 9 bytes
  HidGamepad.java       perfil Bluetooth HID Device y envío de informes
```
