# Mockups de Wellmart ROC

Cinco pantallas navegables en HTML, CSS y JavaScript, basadas en `branding/BRANDING.md` **versión 1.2**. Usan datos de demostración y el corpus real vigente de Wellmart. No hay backend, autenticación, persistencia ni consultas reales.

## Abrir los mockups

### Sin servidor, recomendado

1. Abre `index.html` con doble clic.
2. Desde el índice, abre cualquier pantalla o estado.
3. Para el recorrido completo, empieza en `login.html`.

Todo funciona con `file://` y conexión desactivada. Las fuentes, iconos, estilos, scripts y datos son locales. No se usa `localStorage`, `sessionStorage`, cookies ni `fetch`.

### Vista previa local opcional

Con Node.js y sin instalar dependencias:

```sh
npm run dev -- --host 127.0.0.1 --port 7100
```

Abre `http://127.0.0.1:7100/`. El servidor opcional reenvía los argumentos `--host` y `--port`. No hay paso de compilación.

## Recorrido de demostración

- **Usuario recomendado:** `maria.lopez`.
- **Contraseña:** cualquier valor no vacío, por ejemplo `demostracion`.
- El usuario `incorrecto` o la contraseña `incorrecta` muestra el error genérico de credenciales.
- Cualquier otro par de valores no vacíos permite entrar. El nombre visible del agente se deriva del usuario.

Para identificar clientes:

| Dato | Resultado |
|---|---|
| `ana.solis@correo.demo` o `1` | Ana Solís, número 1, con 128 conversaciones. |
| `Camila` | Dos coincidencias: Camila Restrepo y Camila Benítez. |
| `2` | Bruno Keller, sin conversaciones y sin pedidos. |
| `5500010001` | Ana Solís por teléfono, sin el código de país. |
| `WM-0010` | Ana Solís, por el folio del pedido. |
| `WM-0008` | Irene Campos, por el folio del pedido. |
| Un valor sin registro | Estado sin coincidencias, con el criterio visible. |

La consulta de ejemplo es `¿Me reembolsan el costo de envío original cuando devuelvo un pedido?`. Sus primeros resultados son `FAQ-DEVO-009` y `POL-DEVO-002, sección 5`.

## Pantallas y estados

Todos los estados se abren desde `index.html`. También pueden cargarse directamente.

### `login.html`

| Estado | URL |
|---|---|
| Normal | `login.html` |
| Campos vacíos | `login.html?estado=vacio` |
| Credenciales incorrectas | `login.html?estado=incorrecto` |
| Demasiados intentos | `login.html?estado=bloqueado` |
| Sesión cerrada | `login.html?estado=cerrada` |
| Cargando | `login.html?estado=cargando` |

### `inicio.html`

| Estado | URL |
|---|---|
| Consulta general, sin cliente | `inicio.html` |
| Una coincidencia | `inicio.html?estado=una` |
| Varias coincidencias | `inicio.html?estado=varias` |
| Sin coincidencias | `inicio.html?estado=sin-cliente` |
| Error al identificar | `inicio.html?estado=error-cliente` |
| Cliente e historial | `inicio.html?estado=identificado` |
| Cliente sin conversaciones | `inicio.html?estado=sin-conversaciones` |
| Historial cargando | `inicio.html?estado=historial-cargando` |
| Historial con error | `inicio.html?estado=historial-error` |
| Historial sin resultados | `inicio.html?estado=historial-sin-resultados` |
| Conversación activa | `inicio.html?estado=conversacion` |
| Error al enviar | `inicio.html?estado=error-envio` |
| Generando respuesta | `inicio.html?cliente=1&estado=generando&consulta=¿Me reembolsan el costo de envío original cuando devuelvo un pedido?` |
| Información insuficiente | `inicio.html?cliente=1&estado=insuficiente` |
| Caso que debe escalarse | `inicio.html?cliente=1&estado=escalamiento` |
| Error al generar | `inicio.html?cliente=1&estado=error-copiloto` |
| Pedido retrasado | `inicio.html?cliente=1&estado=retrasado` |
| Consulta general con folio | `inicio.html?estado=folio-general` |
| Folio de otro cliente | `inicio.html?cliente=1&estado=folio-ajeno&consulta=¿Dónde está el pedido WM-0008?` |
| Folio que no existe | `inicio.html?cliente=1&estado=folio-ajeno&consulta=¿Dónde está el pedido WM-0099?` |
| Propuesta para recordar | `inicio.html?cliente=1&estado=recordar` |
| Terminar y guardar resumen | `inicio.html?cliente=1&estado=terminar` |
| Terminar consulta general | `inicio.html?general=1&estado=terminar` |

El historial permite orden ascendente o descendente y tamaños de 50, 75 o 100. Las fechas se generan como instantes UTC y se muestran en `America/Mexico_City`, con `CST (UTC−06:00)`. La retención visible es de 30 días desde el último mensaje.

`inicio.html` es el espacio de trabajo después del acceso. La barra muestra el logotipo, «Sesión activa», ayuda, iniciales, nombre y usuario del operador, y cerrar sesión. El nombre no está escrito en el HTML: lo rellena el script desde `WM_EJEMPLO.operator` o desde `?agente=`. La navegación tiene cuatro secciones: Conversación, Pedidos, Fuentes e Historial. Pedidos exige un cliente identificado. Fuentes abre `resultados.html` con la consulta y el modo. Historial abre el panel contextual.

El panel izquierdo conserva la identificación (sin coincidencias, una, varias, error y carga breve) y la ficha con nombre, `N.º`, correo y teléfono. No muestra lealtad, antigüedad ni preferencias: no están en el modelo del cliente. Ver pedidos, consultar historial y quitar cliente siguen en la ficha.

El centro es la conversación. El operador escribe a la derecha, sobre verde primario 700, y ROC responde a la izquierda con las mismas reglas que en resultados: pedido retrasado, folio ajeno, consulta general con folio, fuentes y escalamiento. `Enter` envía y `Shift+Enter` inserta una línea. El campo vacío no se envía. Si la generación falla, la consulta permanece en el campo. `Buscar fuentes` sigue abriendo las dos listas. No hay selector de modelo, micrófono, archivos ni puntaje de confianza.

El panel derecho tiene dos pestañas: Historial y Memoria. El historial se busca por palabras del título. La memoria muestra el texto, quién lo aprobó y cuándo. Las memorias caducadas no aparecen. La respuesta del copiloto está solo en esta pantalla. Resultados muestra las dos listas y la cita.

Por debajo de 1280 px el historial es un cajón. Por debajo de 1024 px la navegación también. En 1280 px la página no se desplaza: navegan el cliente, el hilo y el historial.

### `resultados.html`

| Estado | URL |
|---|---|
| Sin consulta | `resultados.html` |
| Híbrida con resultados | `resultados.html?cliente=1&modo=hibrida&consulta=¿Me reembolsan el costo de envío original cuando devuelvo un pedido?` |
| Modo Texto | `resultados.html?cliente=1&modo=texto&consulta=¿Me reembolsan el costo de envío original cuando devuelvo un pedido?` |
| Modo Semántica | `resultados.html?cliente=1&modo=semantica&consulta=¿Me reembolsan el costo de envío original cuando devuelvo un pedido?` |
| Cargando la búsqueda | `resultados.html?cliente=1&estado=cargando&consulta=¿Me reembolsan el costo de envío original cuando devuelvo un pedido?` |
| Sin FAQs; sí políticas | `resultados.html?cliente=1&estado=sin-faqs&consulta=xyzzy qwerty` |
| Sin políticas; sí FAQs | `resultados.html?cliente=1&estado=sin-politicas&consulta=xyzzy qwerty` |
| Sin resultados en ninguna lista | `resultados.html?cliente=1&estado=sin-resultados&consulta=xyzzy qwerty` |
| Error de búsqueda | `resultados.html?cliente=1&estado=error&consulta=¿Me reembolsan el costo de envío original cuando devuelvo un pedido?` |

### `pedidos.html`

Se abre con `Ver pedidos` desde la ficha del cliente y desde la franja de resultados. Sin cliente, ese enlace no aparece.

| Estado | URL |
|---|---|
| Lista | `pedidos.html?cliente=1&origen=inicio` |
| Resumen | `pedidos.html?cliente=1&pedido=WM-0010&origen=inicio` |
| Cargando | `pedidos.html?cliente=1&estado=cargando` |
| Error | `pedidos.html?cliente=1&estado=error` |
| Cliente sin pedidos | `pedidos.html?cliente=2&origen=inicio` |
| Pedido con devolución | `pedidos.html?cliente=9&pedido=WM-0008&origen=inicio` |

`Volver` regresa a `origen` (`inicio`, `resultados` o `conversacion`) y conserva cliente, consulta y modo. El resumen es de solo lectura y la dirección va dentro de `Mostrar dirección de entrega`, cerrado.

### `conversacion.html`

Cada título del historial abre una conversación de solo lectura. No hay campo para escribir.

| Estado | URL |
|---|---|
| Normal | `conversacion.html?cliente=1&conversacion=1` |
| Cargando | `conversacion.html?cliente=1&conversacion=1&estado=cargando` |
| Error | `conversacion.html?cliente=1&conversacion=1&estado=error` |
| Caducada | `conversacion.html?cliente=1&conversacion=1&estado=caducada` |

`Volver al historial` abre `inicio.html` con el mismo cliente. A los 30 días del último mensaje la conversación se borra: el estado caducado solo dice «Esta conversación ya no está disponible.» y «Las conversaciones se borran 30 días después de su último mensaje.», con el botón de volver. El número de cliente se muestra como `N.º 1`.

Las listas de FAQs y políticas tienen orden, paginación y tamaño independientes: 10, 25 o 50. El corpus local contiene **85 FAQs activas y 215 secciones de políticas activas**, y los documentos no vigentes se excluyen. El resultado se corta según el modo: Texto solo incluye documentos con alguna palabra en común; Semántica devuelve los 50 más cercanos por lista; Híbrida incluye únicamente la unión de ambos conjuntos y nunca un puntaje combinado de cero.

## Decisiones de diseño

- **Un solo campo para identificar:** reduce el cambio de herramienta. Los cinco criterios —nombre, correo, número, teléfono y folio— están en la ayuda del campo. Acepta coincidencias parciales por nombre (`Ana`, `Camila`) y teléfonos con o sin código de país (`5500010001`). El número de cliente es el entero `1`, sin prefijo. La ficha identificada ofrece `Ver pedidos` y `Quitar cliente`.
- **Contexto por URL:** consulta, modo, agente y cliente viajan como parámetros. Nada se guarda en almacenamiento del navegador. Volver de resultados conserva el último modo buscado.
- **Flujo identificación → consulta:** el cliente queda a la izquierda, la conversación al centro y el historial a la derecha desde 1280 px. El tipo de búsqueda es un control compacto junto a Enviar consulta.
- **Historial:** pestaña propia, al lado de Memoria. Cada fila cabe en el panel: título, quién atendió y la fecha en renglones distintos. Solo la lista se desplaza en vertical.
- **Dos listas separadas:** a partir de 1280 px se muestran en dos columnas; antes se apilan sin mezclar resultados. Título y controles de cada colección comparten fila en pantallas amplias para mostrar el primer resultado completo a 1280 × 800.
- **Híbrida por omisión:** Texto usa una escala demostrativa de 0 a 10; Semántica usa similitud de 0 a 1; Híbrida combina posiciones con fusión recíproca de rango (`1 / (60 + posición)`). Una posición `0` significa ausencia y se explica con texto.
- **Corte de resultados:** Texto exige coincidencia real de palabras; Semántica limita a 50 por lista; Híbrida une los conjuntos. Los botones `Probar modo…` restablecen el estado y ejecutan la nueva búsqueda.
- **Puntajes demostrativos:** se calculan localmente con palabras, categoría y rasgos de los documentos. No representan MongoDB ni un modelo de embeddings real.
- **Clientes y pedidos de ejemplo:** el número es un entero. Ana Solís (1) tiene seis pedidos y 128 conversaciones; Irene Campos (9) tiene `WM-0008` con devolución; Bruno Keller (2) no tiene pedidos ni conversaciones; Elena Vargas (5) tiene una conversación. Los títulos del historial combinan un tema y, cuando aplica, un seguimiento numerado. Los agentes del historial, aparte de María López, son Teresa Aguilar, Raúl Ceballos e Inés Molinari.
- **Una acción primaria por contexto:** `Entrar`, `Buscar fuentes` y `Buscar de nuevo`. Identificar, reintentar y cambiar criterios usan acciones secundarias o terciarias.
- **Estados directos:** `?estado=cargando` mantiene la demostración de carga; las acciones reales muestran una espera breve antes de continuar.
- **Notas de demostración:** los textos sobre credenciales de prueba, ejemplos de identificación, índice y puntajes ficticios se concentran en este README o en `index.html`, no en las pantallas de producto.
- **Respuesta del copiloto:** vive en la conversación de `inicio.html`, no en los resultados. El orden es respuesta directa, detalles, condiciones, fuentes y acciones. `Guardar` no está en la respuesta: la guía lo nombra en 13.1 y la tarea lo dejó fuera.
- **Simulación de la respuesta:** la pregunta de ejemplo usa el texto de `FAQ-DEVO-009` y de `POL-DEVO-007`, sección 4. Cualquier otra consulta copia el fragmento de la primera FAQ de la lista y la cita. Si esa lista queda vacía, se muestra información insuficiente. Esto no se dice en la pantalla.
- **Escalamiento:** si todas las unidades llegaron dañadas y se pide también el envío inicial, el destino es Supervisión de Operaciones y Reembolsos, `supervision@wellmart.example`, con respuesta en 2 días hábiles. Sale de `POL-ATEN-002`, sección 3, y se cita junto con `FAQ-DEVO-009` y `POL-DEVO-007`, sección 4.
- **Rastro:** memoria y, si hubo fuentes, fuentes y vigencia. Si no se consultó ninguna, esas dos líneas no aparecen. Un folio conocido responde con su estado y, cuando existen, paquetería, guía y fechas, solo si hay un cliente identificado y el pedido es suyo. Si el folio es de otra persona, el texto es «No encontré ese pedido entre los del cliente identificado.» y el rastro dice `sin resultados`, sin decir de quién es. En una consulta general el copiloto no consulta pedidos: el aviso pide identificar al cliente y no hay línea «Herramienta usada» ni datos del pedido. `Ver pedido` solo aparece con cliente identificado.
- **Cita:** abre un diálogo con título, identificador, sección, fragmento, última verificación y vigencia. Desde la respuesta, el botón dice `Volver a la respuesta`. Desde el título de una tarjeta, dice `Volver a los resultados` y el foco vuelve a esa tarjeta. `Escape` cierra igual. `?cita=FAQ-DEVO-009` lo abre al cargar, solo para enlace directo.
- **Misma conversación:** las preguntas ya enviadas viajan en la URL al salir y se vuelven a mostrar al volver. Ordenar o paginar una lista de resultados no genera una respuesta.
- **Generación:** la respuesta aparece en la conversación después de `Consultando pedidos y fuentes…`. `inicio.html?estado=generando` deja ese estado fijo.
- **Panel de cita:** una FAQ muestra Respuesta y, si constan, Condiciones y Excepciones, con el idioma. No muestra versión, mercado ni sección. Una política muestra versión, mercado e idioma tomados del encabezado del archivo.
- **Historial, medida vigente:** a 1280 × 800 se ven al menos tres filas completas y el paginador. La fila es el enlace y mide al menos 44 px.

## Recursos incluidos

Se descargaron correctamente todos los recursos necesarios; no se usa ningún CDN en tiempo de ejecución.

### Tipografías

| Familia | Archivos incluidos | Origen oficial | Licencia |
|---|---|---|---|
| Source Sans 3 | Regular, Medium, Semibold y Bold WOFF2 | `adobe-fonts/source-sans`, carpeta `WOFF2/OTF` de la rama `release` | SIL OFL 1.1, en `assets/fonts/SourceSans3-OFL.md` |
| Fraunces | 72 pt SemiBold WOFF2 | `undercasetype/Fraunces`, carpeta `fonts/webfonts` | SIL OFL 1.1, en `assets/fonts/Fraunces-OFL.txt` |
| IBM Plex Mono | Regular y Medium Latin 1 WOFF2 | `IBM/plex`, `packages/plex-mono/fonts/split/woff2` | SIL OFL 1.1, en `assets/fonts/IBMPlexMono-OFL.txt` |

Los siete archivos WOFF2 se conservan sin modificar. No se añadieron pesos que no se usan.

### Iconos

Se incluyen 44 SVG de **Tabler Icons, variante outline**, desde `tabler/tabler-icons`, carpeta `icons/outline`, etiqueta `v3.35.0`: `alert-circle`, `alert-triangle`, `arrow-back-up`, `arrow-left`, `arrow-up-right`, `book-2`, `brain`, `building-store`, `calendar`, `cash`, `chevron-down`, `chevron-left`, `chevron-right`, `chevron-up`, `circle-check`, `circle-x`, `clock`, `copy`, `credit-card`, `discount`, `file-description`, `hash`, `home`, `inbox`, `info-circle`, `loader-2`, `login`, `logout`, `mail`, `message-circle`, `package`, `phone`, `refresh`, `rotate-2`, `search`, `shield-check`, `shopping-bag`, `sparkles`, `tool`, `truck-delivery`, `user`, `users`, `world` y `x`.

`building-store`, `cash`, `circle-x`, `credit-card`, `inbox`, `rotate-2` y `shield-check` se añadieron para los estados de pedido, pago, devolución, canal y entrega. Licencia MIT, igual que el resto.

Licencia MIT en `assets/icons/LICENSE`. Los trazos se incorporan localmente con `currentColor`; no se descargan iconos al abrir las páginas.

### Datos

`js/datos.js` se generó a partir de `knowledge-base/fuentes/faqs/` y `knowledge-base/fuentes/policies/`, sin alterar esas fuentes. Contiene identificadores, títulos, fragmentos, categorías y fechas de verificación reales.


## Capturas

La carpeta `capturas/` contiene el acceso, la pantalla principal, los resultados, los pedidos y la conversación. Las de la pantalla principal muestran la composición actual: cliente, conversación e historial.

## Medidas de esta corrección

Hechas en Chrome con Ana Solís y una pregunta ya enviada. El paginador queda a la vista en todas.

| Pantalla | Alto de la conversación | Ancho de la conversación | Filas completas del historial | scrollWidth − clientWidth del historial |
|---|---:|---:|---:|---:|
| 1280 × 800 | 335 px | 512 px | 3 | 0 |
| 1366 × 768 | 303 px | 598 px | 3 | 0 |
| 1440 × 900 | 435 px | 672 px | 4 | 0 |
| 1536 × 864 | 399 px | 600 px | 4 | 0 |
| 1920 × 1080 | 615 px | 984 px | 6 | 0 |
| 1024 × 768, cajón | — | — | 3 | 0 |

A 375 × 812 y 320 × 700 la página no se desplaza en horizontal, el cuadro para escribir no es fijo y no tapa la cabecera. Escape cierra el cajón del historial. En 375 px la barra superior queda en dos renglones.

También se comprobó: la ficha y la conversación de Ana siguen al buscar «Camila», un dato inexistente o «error»; cambian al elegir a otra persona; no cambian si la coincidencia es la misma; «Quitar cliente» las vacía; una respuesta que aún se está generando no aparece después de cambiar de cliente. Al ir a resultados y volver, la pregunta queda en la conversación. Resultados ya no muestra la respuesta del copiloto. No hubo ids repetidos ni un segundo `h1` en la pantalla principal. No se certificó el contraste con un lector de pantalla: los pares usados son los de la guía.

## Dependencias que no están en estos mockups

No hay controladores en el repositorio. La pantalla no llama a la red. Queda pendiente, del lado del servidor: la sesión autenticada, la búsqueda de clientes, la respuesta del copiloto, guardar una memoria solo cuando el operador pulsa Recordar, y conservar la conversación al volver sin pasarla por la URL. El historial de esta pantalla busca por palabras del título. No hay búsqueda semántica del historial.

