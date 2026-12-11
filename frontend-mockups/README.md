# Mockups de Wellmart ROC

Tres pantallas navegables en HTML, CSS y JavaScript, basadas en `branding/BRANDING.md` **versión 1.2**. Usan datos de demostración y el corpus real vigente de Wellmart. No hay backend, autenticación, persistencia ni consultas reales.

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
| `ana.solis@correo.demo` | Una coincidencia: Ana Solís, `CLI-1001`, con 128 conversaciones. |
| `Ana Solís` | Dos coincidencias con datos distintos para elegir. |
| `CLI-1002` | Bruno Keller, sin conversaciones. |
| `+52 55 0000 1001` | Ana Solís por teléfono. |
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

El historial permite orden ascendente o descendente y tamaños de 50, 75 o 100. Las fechas se generan como instantes UTC y se muestran en `America/Mexico_City`, con `CST (UTC−06:00)`. La retención visible es de 30 días desde el último mensaje.

### `resultados.html`

| Estado | URL |
|---|---|
| Con respuesta, híbrida | `resultados.html` |
| Modo Texto | `resultados.html?modo=texto` |
| Modo Semántica | `resultados.html?modo=semantica` |
| Generando respuesta | `resultados.html?estado=generando` |
| Información insuficiente | `resultados.html?estado=insuficiente` |
| Caso que debe escalarse | `resultados.html?estado=escalamiento&consulta=Todas%20las%20unidades%20llegaron%20dañadas%20y%20el%20cliente%20pide%20también%20el%20reembolso%20del%20envío%20inicial.` |
| Error al generar | `resultados.html?estado=error-copiloto` |
| Cargando la búsqueda | `resultados.html?estado=cargando` |
| Sin FAQs; sí políticas | `resultados.html?estado=sin-faqs` |
| Sin políticas; sí FAQs | `resultados.html?estado=sin-politicas` |
| Sin resultados en ninguna lista | `resultados.html?estado=sin-resultados` |
| Error de búsqueda | `resultados.html?estado=error` |

Las listas de FAQs y políticas tienen orden, paginación y tamaño independientes: 10, 25 o 50. El corpus local contiene **85 FAQs activas y 215 secciones de políticas activas**, y los documentos no vigentes se excluyen. El resultado se corta según el modo: Texto solo incluye documentos con alguna palabra en común; Semántica devuelve los 50 más cercanos por lista; Híbrida incluye únicamente la unión de ambos conjuntos y nunca un puntaje combinado de cero.

## Decisiones de diseño

- **Un solo campo para identificar:** reduce el cambio de herramienta. Los cuatro criterios permanecen visibles como etiquetas con icono. Acepta coincidencias parciales por nombre (`Ana`, `Solís`) y teléfonos con o sin código de país, espacios o guiones (`5500001001`). La identificación seleccionada ocupa una sola ficha de una o dos líneas con acción `Quitar cliente`.
- **Contexto por URL:** consulta, modo, agente y cliente viajan como parámetros. Nada se guarda en almacenamiento del navegador. Volver de resultados conserva el último modo buscado.
- **Flujo identificación → consulta:** la identificación se compacta en una franja en la columna principal. La consulta queda debajo con los tres modos en una fila, mientras el historial ocupa la columna derecha desde la primera fila. Por debajo de 1024 px, todo pasa a una columna.
- **Historial con desplazamiento propio:** a partir de 1024 px, controles y paginación permanecen visibles y solo la lista se desplaza. Cada conversación ocupa dos líneas: título y metadatos de agente/fecha. El resumen de posición permanece en una sola línea.
- **Dos listas separadas:** a partir de 1280 px se muestran en dos columnas; antes se apilan sin mezclar resultados. Título y controles de cada colección comparten fila en pantallas amplias para mostrar el primer resultado completo a 1280 × 800.
- **Híbrida por omisión:** Texto usa una escala demostrativa de 0 a 10; Semántica usa similitud de 0 a 1; Híbrida combina posiciones con fusión recíproca de rango (`1 / (60 + posición)`). Una posición `0` significa ausencia y se explica con texto.
- **Corte de resultados:** Texto exige coincidencia real de palabras; Semántica limita a 50 por lista; Híbrida une los conjuntos. Los botones `Probar modo…` restablecen el estado y ejecutan la nueva búsqueda.
- **Puntajes demostrativos:** se calculan localmente con palabras, categoría y rasgos de los documentos. No representan MongoDB ni un modelo de embeddings real.
- **Cliente y conversaciones inventados:** el formato `CLI-1001` es una decisión del mockup, no un dato normativo. Los títulos de conversación combinan un tema y, cuando aplica, un seguimiento numerado.
- **Una acción primaria por contexto:** `Entrar`, `Buscar fuentes` y `Buscar de nuevo`. Identificar, reintentar y cambiar criterios usan acciones secundarias o terciarias.
- **Estados directos:** `?estado=cargando` mantiene la demostración de carga; las acciones reales muestran una espera breve antes de continuar.
- **Notas de demostración:** los textos sobre credenciales de prueba, ejemplos de identificación, índice y puntajes ficticios se concentran en este README o en `index.html`, no en las pantallas de producto.
- **Respuesta del copiloto:** va a todo el ancho, entre la franja de consulta y las dos listas. El orden visible es respuesta directa, detalles, condiciones, fuentes y `Copiar respuesta`. Los detalles largos empiezan plegados en `Ver más` para que, a 1280 × 800, se vean la franja y la respuesta directa con su primera cita. `Guardar` no está: la tarea lo dejó fuera de alcance, aunque la guía lo nombra en 13.1.
- **Simulación de la respuesta:** la pregunta de ejemplo usa el texto de `FAQ-DEVO-009` y de `POL-DEVO-007`, sección 4. Cualquier otra consulta copia el fragmento de la primera FAQ de la lista y la cita. Si esa lista queda vacía, se muestra información insuficiente. Esto no se dice en la pantalla.
- **Escalamiento:** si todas las unidades llegaron dañadas y se pide también el envío inicial, el destino es Supervisión de Operaciones y Reembolsos, `supervision@wellmart.example`, con respuesta en 2 días hábiles. Sale de `POL-ATEN-002`, sección 3, y se cita junto con `FAQ-DEVO-009` y `POL-DEVO-007`, sección 4.
- **Rastro:** memoria, fuentes y vigencia. La herramienta de pedido solo aparece si la consulta contiene un folio `WM-####`; el folio se ofusca y el resultado es `Sin resultados`, porque el mockup no consulta pedidos.
- **Cita:** abre un diálogo con título, identificador, sección, fragmento, última verificación y vigencia. `Volver a la respuesta` y `Escape` devuelven el foco a la cita. `?cita=FAQ-DEVO-009` lo abre al cargar, solo para enlace directo.
- **Misma conversación:** buscar de nuevo en esta página pliega la respuesta anterior bajo `Preguntas anteriores de esta conversación`. Ordenar o paginar una lista no vuelve a generar la respuesta.
- **Generación:** al llegar desde el inicio, y al buscar de nuevo, las listas se muestran primero y la respuesta aparece después. Mientras tanto se lee `Consultando pedidos y fuentes…` en una región `aria-live="polite"`. `?estado=generando` deja ese estado fijo.
- **Panel de cita:** una FAQ muestra Respuesta y, si constan, Condiciones y Excepciones, con el idioma. No muestra versión, mercado ni sección. Una política muestra versión, mercado e idioma tomados del encabezado del archivo.
- **Historial:** desde 1024 px la línea de agente y fecha se parte y se lee completa, con segundos. El panel cabe en el alto visible y muestra al menos tres conversaciones; Anterior, páginas y Siguiente quedan en un solo renglón. Las tarjetas de las dos listas empiezan a la misma altura aunque un título ocupe dos renglones.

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

Se incluyen 37 SVG de **Tabler Icons, variante outline**, desde `tabler/tabler-icons`, carpeta `icons/outline`, etiqueta `v3.35.0`: `alert-circle`, `alert-triangle`, `arrow-back-up`, `arrow-left`, `arrow-up-right`, `book-2`, `brain`, `calendar`, `chevron-down`, `chevron-left`, `chevron-right`, `chevron-up`, `circle-check`, `clock`, `copy`, `discount`, `file-description`, `hash`, `home`, `info-circle`, `loader-2`, `login`, `logout`, `mail`, `message-circle`, `package`, `phone`, `refresh`, `search`, `shopping-bag`, `sparkles`, `tool`, `truck-delivery`, `user`, `users`, `world` y `x`.

`arrow-up-right`, `copy` y `tool` se añadieron en esta entrega. Licencia MIT, igual que el resto.

Licencia MIT en `assets/icons/LICENSE`. Los trazos se incorporan localmente con `currentColor`; no se descargan iconos al abrir las páginas.

### Datos

`js/datos.js` se generó a partir de `knowledge-base/fuentes/faqs/` y `knowledge-base/fuentes/policies/`, sin alterar esas fuentes. Contiene identificadores, títulos, fragmentos, categorías y fechas de verificación reales.

## Comprobaciones de la entrega anterior

Estas cifras son de la entrega previa. Las medidas actuales están en «Comprobación de esta entrega».

| Comprobación | Resultado |
|---|---|
| **a) Consola** | **Pasa.** Los cuatro HTML y los 21 accesos de pantalla/estado no registraron errores de JavaScript ni de consola. Tampoco se observaron recursos 404. |
| **b) Sin internet** | **Pasa.** Chrome con `offline=true` abrió `index.html`, `login.html`, `inicio.html` y `resultados.html` por `file://`. No se detectó ninguna URL externa. CSS sin `@import` ni `url()` remotos. |
| **c) Colores fuera de `wellmart.css`** | **Pasa.** No hay HEX, `rgb()`, `hsl()` ni `transparent` en `mockups.css`. Los demás componentes usan variables de la guía. |
| **d) Variables idénticas** | **Pasa.** Comparación literal del bloque `:root` con la sección 17: **175 variables**, sin diferencias. `mockups.css` utiliza 110, todas definidas. |
| **e) Recorrido completo** | **Pasa.** Acceso, identificación, selección, historial, orden, tamaños, consulta, tres modos, resultados, orden y paginación independientes, regreso con contexto y cierre de sesión. |
| **f) Estados desde el índice** | **Actualizado.** El índice ahora también abre generar, información insuficiente, escalamiento y error al generar. |
| **g) Teclado y foco** | **Pasa.** En Chrome se completó el recorrido acceso → identificación → consulta → resultados solo con eventos de teclado. Los barridos terminaron con **0 fallos** en las tres pantallas. Al ordenar o cambiar el tamaño, el foco permanece en el control; al paginar, se desplaza al título enfocable de la lista y reinicia su desplazamiento. Ninguna acción deja el foco en `BODY`. |
| **h) Contraste** | **Pasa.** Se auditaron las combinaciones efectivas de texto y fondo en el DOM y se limitaron a las combinaciones de la sección 16. El logotipo completo usa superficie blanca; estados, modos y vigencias usan sus pares normativos. |
| **i) Responsive** | **Pasa.** **12 comprobaciones**: acceso, inicio y resultados en 1280, 1024, 768 y 375 px, sin desplazamiento horizontal ni errores de consola. |
| **j) Primer pantallazo a 1280 × 800** | **Sustituido.** La medida vigente está en la comprobación de esta entrega: identificación en 466, botón en 685, consulta en 795 y paginador del historial en 731. |
| **k) Foco tras cada control de lista** | **Pasa.** `history-sort` y `history-size` conservan foco; la página 2 enfoca `history-title`. `faqs-order` y `faqs-size` conservan foco; la página 2 enfoca `faqs-title`. `policies-order` y `policies-size` conservan foco; la página 2 enfoca `policies-title`. Los tres títulos muestran el doble anillo. |
| **l) Consulta sin sentido en cada modo** | **Pasa.** `xyzzy qwerty` devuelve dos estados vacíos en Texto. Semántica muestra **50 resultados por lista**. Híbrida muestra **50 por lista**, todos con puntaje combinado mayor que cero, origen semántico coherente y cero contradicciones. `Probar modo…` y los tres estados forzados de vacío recuperan resultados. |

También se comprobó `prefers-reduced-motion`: elimina animaciones, transiciones y desplazamiento suave. La revisión usó Chrome y HTML semántico; no constituye certificación con lectores de pantalla.

## Capturas

La carpeta `capturas/` contiene diez PNG:

- `login-normal.png`
- `login-incorrecto.png`
- `login-normal-375.png`
- `inicio-identificado.png`
- `inicio-varias.png`
- `inicio-identificado-375.png`
- `resultados-hibrida.png`
- `resultados-error.png`
- `resultados-hibrida-375.png`
- `resultados-cita.png`

## Puntos fuera del alcance

No se diseñó el resumen de pedido ni la acción `Guardar`. El resumen sigue fuera de estas tres pantallas. `Guardar` sí está en la guía (13.1) y la tarea pidió omitirlo.

## Contradicciones con la guía

- La sección 13.1 dice que `Copiar respuesta` y `Guardar` están siempre visibles. La tarea manda omitir `Guardar`. Se siguió la tarea y quedó registrado aquí.
- La sección 14 pide hora con segundos. El historial los omitía; ahora los incluye y la línea se parte para que quepan.
- La herramienta de pedido no puede devolver un pedido real. El rastro dice `Sin resultados` y ofusca el folio.

## Comprobación de esta entrega

Hecha en Chrome, con el servidor local solo para medir. Al empezar, a) a h) pasaban. Los tres defectos de layout también estaban: a 1024 y 1280 la lista del historial medía 135 px de alto, se veían 2 conversaciones completas, `Siguiente` quedaba 48 px más abajo y había desplazamiento horizontal.

| Comprobación | Resultado |
|---|---|
| 3.1 Historial a 1024, 1280 y 1440 | **Pasa.** La hora completa, con segundos, cabe. Desplazamiento horizontal de página y de la lista: 0. |
| 3.2 Tres conversaciones y paginador | **Pasa.** A 1280 × 800 se ven 3 conversaciones completas. Anterior, páginas y Siguiente comparten un renglón, en 731 px, dentro de los 800. |
| 3.3 Listas alineadas | **Pasa.** A 1280 px las dos primeras tarjetas empiezan en 974 px, aunque el título de FAQs mida 68 px y el de políticas 34 px. |
| a) Landing 1280 × 800 | **Pasa.** Con cliente: identificación termina en 466, el botón de búsqueda en 685 y la consulta en 795. El historial empieza en 200. |
| b) Historial con scroll propio | **Pasa.** Orden y paginador siguen visibles. Tamaños 50, 75 y 100 sin cambio de comportamiento. |
| c) Nombre parcial y teléfono | **Pasa.** `Ana` muestra `CLI-1001` y `CLI-1048`. `5500001001` muestra a Ana Solís. |
| d) `xyzzy qwerty` | **Pasa.** Texto deja las dos listas vacías. Híbrida muestra 50 por lista, sin puntaje 0 ni la contradicción de origen semántico. |
| e) `Probar modo…` | **Pasa.** Desde el vacío de Texto, Híbrida recupera resultados y redacta la respuesta con la primera FAQ. |
| f) Foco de lista | **Pasa.** La página 2 enfoca `faqs-title`. Cambiar el orden deja el foco en `faqs-order`. La cita de la respuesta no cambia. |
| g) Sin notas de demostración | **Pasa.** No hay textos de prueba en las pantallas. |
| h) Listas independientes | **Pasa.** Paginar FAQs no mueve la primera política. |
| Estados del copiloto | **Pasa.** Generando, respuesta, información insuficiente, escalamiento y error al generar se abren desde `index.html`. En generar y en error las listas siguen visibles. |
| Cita | **Pasa.** Al abrirla el foco queda en el título. `Escape` cierra y devuelve el foco a `FAQ-DEVO-009`. El panel muestra fragmento, `10 dic 2026` y vigencia. |
| Contraste y 44 px | **Pasa.** No hay colores nuevos fuera de `wellmart.css`. A 1280 y 375 los controles visibles miden al menos 44 × 44 px. |
| Anchos | **Pasa.** 1280, 1024, 768, 375 y 320 sin desplazamiento horizontal de la página. |
| Consola y red | **Pasa.** Sin errores de script en los estados recorridos y sin peticiones fuera de `127.0.0.1` durante la prueba. El doble clic sigue siendo `file://` y no pide red. |

No se usó lector de pantalla. La revisión de teclado cubrió cita, Escape, paginación y orden.

## Correcciones posteriores

### Canal, citas, metadatos, redacción, generación y acceso

Comprobado en Chrome sobre `http://127.0.0.1:7100/`.

| Punto | Resultado |
|---|---|
| Canal de escalamiento | **Pasa.** Destino y resumen: Supervisión de Operaciones y Reembolsos, `supervision@wellmart.example`, 2 días hábiles. Cita `POL-ATEN-002`, sección 3. |
| Citas de FAQ-DEVO-009 | **Pasa.** El panel muestra Respuesta, Condiciones y Excepciones con el texto de `faq-devoluciones.txt`. |
| Metadatos | **Pasa.** `POL-DEVO-007`: versión 1, mercado global, idioma es. La FAQ muestra idioma `es` y no muestra versión, mercado ni sección. |
| Redacción de la respuesta | **Pasa.** Los detalles explican el pago parcialmente reembolsado y el escalamiento si todas las unidades resultaron afectadas. Ya no copian la sección de reposición del producto. |
| Generando | **Pasa.** Al abrir resultados las listas ya muestran 59 y 160 mientras se lee «Consultando pedidos y fuentes…». La respuesta llega después. `aria-live="polite"` está en la región. Llegar desde el inicio usa ese mismo recorrido. |
| Acceso | **Pasa.** Título «Credenciales incorrectas.» y texto «Revisa tu usuario y tu contraseña e inténtalo de nuevo.». Cerrar sesión muestra «Cerraste sesión.». |
| Capturas | **Pasa.** Se eliminó el duplicado `resultados-respuesta.png`. `resultados-hibrida.png` muestra la respuesta y las dos listas. |

### Campos vacíos y panel fijo

| Punto | Resultado |
|---|---|
| 87 FAQs contra `knowledge-base/fuentes/faqs/` | **Pasa.** 87 en la fuente y 87 en `js/fuentes-meta.js`, sin faltantes ni sobrantes. Respuesta, Condiciones y Excepciones coinciden en las 87. |
| 14 FAQs de producto sin Condiciones | **Pasa.** `FAQ-PROD-001`, `002`, `003`, `006`, `007`, `008`, `011`, `012`, `013`, `014`, `016`, `017`, `018` y `019` tienen Condiciones vacío. Ninguna arrastra «Palabras clave». El panel no pinta un apartado vacío. |
| Panel a 1280 × 800 | **Pasa.** Título en 32–100, cerrar en 32–76 y «Volver a la respuesta» en 724–768. Al desplazar el cuerpo 400 px no se mueven. El cuerpo sí se desplaza (48 px de recorrido). |
| Panel a 768 × 800 | **Pasa.** Título 32–100, cerrar 32–76, volver 724–768. Siguen fijos. Recorrido del cuerpo: 48 px. |
| Panel a 375 × 700 | **Pasa.** Título 32–168, cerrar 32–76, volver 624–668. Siguen fijos. Recorrido del cuerpo: 432 px. |
| Panel a 320 × 700 | **Pasa.** Título 32–236, cerrar 32–76, volver 624–668. Siguen fijos. Recorrido del cuerpo: 644 px. Sin desplazamiento horizontal. |
