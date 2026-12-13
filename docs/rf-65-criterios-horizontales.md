# RF-65 · Alinear en horizontal los criterios de búsqueda del cliente

**Aprobado el 13 de diciembre de 2026 · Ola 6 · Prioridad por definir**

[Documento base, sección 7](wellmart-mongodb-rag-v1.docx) · [Matriz de trazabilidad](matriz-trazabilidad.md)

## Observación de la prueba manual

En la versión de la ola 5 (`b285dc6`), el panel «Identifica al cliente» presenta los cinco
criterios en columna aunque hay espacio suficiente para una fila. Esto aleja el campo de
entrada del primer criterio y aumenta la altura del panel.

![Situación observada antes del cambio. Los cinco criterios de «Buscar por» aparecen en columna.](img/rf-65-antes.png)

## Comportamiento esperado

Bajo «Buscar por», mostrar en una sola fila, de izquierda a derecha, **Nombre**, **Correo**,
**Número de cliente**, **Teléfono** y **Folio de pedido**. Mantener el campo de entrada
debajo de las opciones. El cambio afecta solo a la disposición visual del grupo de RF-57.

## Criterios de aceptación

1. Con el ancho de la captura, los cinco botones de opción quedan a la misma altura,
   cada uno junto a su etiqueta. El grupo ocupa una sola fila siempre que quepa.
2. Si falta espacio, las opciones completas pasan a la línea siguiente en el mismo orden,
   sin recortes, solapamientos ni desplazamiento horizontal.
3. Se conserva la selección única de RF-57. Al abrir el panel queda seleccionado Nombre.
   El operador puede elegir cada criterio con el ratón o el teclado. El foco permanece visible.
4. Se conservan el dato escrito, las etiquetas, las ayudas, las validaciones y la búsqueda
   exclusiva por el campo elegido. La distribución horizontal funciona también sin JavaScript.

## Verificación prevista

Revisar el panel en el navegador a 1440, 1280, 1024, 768, 375 y 320 px, con y sin JavaScript.
A 1440 px comprobar que los cinco botones comparten fila. En los demás anchos comprobar
el ajuste según el espacio del panel. Recorrer las opciones y repetir las pruebas de RF-57.
