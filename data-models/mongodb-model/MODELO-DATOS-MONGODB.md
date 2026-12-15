# Modelo de datos de MongoDB — base de conocimiento de Wellmart ROC

Base `wellmart`. Dos colecciones: `faq` y `policy`. Cada documento lleva su texto, sus
metadatos y un vector calculado con `voyage-4-nano`. Sobre cada colección hay un índice vectorial
y un índice de texto, que sostienen los tres tipos de búsqueda de RF-23.

Este documento cubre solo la base de conocimiento. La memoria de corto y de largo plazo
(RF-03 y RF-04) está en [MODELO-MEMORIA-MONGODB.md](MODELO-MEMORIA-MONGODB.md) y los
operadores que inician sesión, en [MODELO-OPERADORES-MONGODB.md](MODELO-OPERADORES-MONGODB.md).

## Decisiones tomadas

| Tema | Decisión |
|---|---|
| Colecciones | `faq` y `policy`. Las fichas de producto no se cargan: las FAQs de producto ya contienen su información. |
| Un documento de `faq` | Una pregunta frecuente. Hoy son 87. |
| Un documento de `policy` | Una sección de una política. Hoy son 227, de 55 políticas. |
| Forma del documento | La del almacén de vectores de Spring AI: `content`, `metadata` y el vector. |
| Vector | `faq_embedding` y `policy_embedding`. `voyage-4-nano`, 1024 dimensiones, en local y en la demo. No usa llave de API. |
| Similitud | Coseno, sin cuantización. Son unos 300 documentos. |
| Filtros | Estado, categoría, producto, categoría de producto, canal y origen de la compra. Idioma y mercado no son filtros: tienen un solo valor (`es` y `global`). |
| Búsqueda | Texto, semántica e híbrida con rank fusion. Resultados en dos listas, una por colección. |
| Documentos no vigentes | Se cargan y el filtro de estado los excluye de toda búsqueda. |
| Tipos de dato | Fechas como texto `AAAA-MM-DD`. Los campos sí/no, como booleanos. |

## Forma del documento

Spring AI guarda cada documento en tres partes:

- **`content`**: el texto. De él se calcula el vector y es lo que recibe el modelo de lenguaje.
- **`metadata`**: todos los demás campos, anidados.
- **el vector**: en la raíz, en el campo que se configure. Se comprobó en el JAR de Spring AI
  2.1.0 que el almacén escribe el vector en esa ruta.

Por eso los campos se consultan con el prefijo `metadata.`, por ejemplo `metadata.status`.

Un campo opcional sin valor **no se escribe**. No se guarda vacío ni como `null`. Las
búsquedas lo aprovechan: "sin origen de compra" significa "vale para cualquier origen".
El validador lo exige: rechaza un texto opcional vacío y un arreglo opcional sin elementos.

Los documentos son **cerrados**: el validador rechaza cualquier campo que no esté en las
tablas de abajo, en la raíz y en `metadata`. Eso incluye el campo `_class` que `MongoTemplate`
agrega por omisión: quien escriba en estas colecciones desde Java debe hacerlo sin él.

## Cómo se calcula un vector

Los calcula `voyage-4-nano`, el modelo de pesos abiertos de Voyage AI, en el contenedor
`embeddings` (llama.cpp). Es el mismo en local y en la demo. MongoDB guarda los vectores
y los busca. Este es el contrato:

| Paso | Qué se hace |
|---|---|
| Texto | Normalizar a Unicode NFC |
| Prefijo de un documento | Anteponer `Represent the document for retrieval: ` |
| Prefijo de una pregunta | Anteponer `Represent the query for retrieving supporting documents: ` |
| Dimensiones | El servidor entrega 2048; se toman las primeras 1024 |
| Norma | Se vuelve a normalizar a 1 después de recortar |

Reglas que se derivan:

- El componente de embeddings de la aplicación vectoriza un documento o una pregunta, y es
  el único que antepone el prefijo (RF-34).
- Una base se carga y se consulta con el mismo modelo. La carga (`knowledge-base/carga/`) ya
  sigue este contrato.

### Evolución y regeneración de vectores

En esta versión existe un único modelo activo en toda la base (`MongoDB/voyage-4-nano-GGUF:Q8_0`
servido por `llama.cpp`, 1024 dimensiones y similitud coseno); no conviven vectores de distintos
modelos a la vez. Los validadores `$jsonSchema` de `faq`, `policy` y `customer_memory` son
cerrados (`additionalProperties: false`), por lo que la configuración del modelo se gobierna a
nivel de despliegue (`docker-compose.yml` y `application.yml`) y no como campo repetido en cada
documento.

Si en una versión futura cambia el modelo, la cuantización, el prefijo o la dimensión:

1. Actualizar el modelo del servicio `embeddings` (y, si cambia la dimensión, la constante de
   `01-colecciones-e-indices.js` y `04-memoria-colecciones-e-indices.js`).
2. Regenerar `faq` y `policy` ejecutando `python knowledge-base\carga\cargar_base_conocimiento.py`,
   que vuelve a vectorizar el corpus desde los PDF y reemplaza cada documento por `_id`.
3. Re-vectorizar `customer_memory` leyendo `content` de cada memoria vigente con el prefijo de
   documento (`Represent the document for retrieval: `) y actualizando `memory_embedding` antes
   de habilitar consultas con el modelo nuevo.

## Colección `faq`

Un documento por FAQ. El `_id` es el identificador de la FAQ, así que repetir la carga
reemplaza el documento y no lo duplica.

| Campo | Campo en el PDF | Tipo | Oblig. | Notas |
|---|---|---|:-:|---|
| `_id` | ID | texto | sí | `FAQ-DEVO-009` |
| `content` | — | texto | sí | Pregunta, preguntas alternativas y respuesta, una por línea |
| `faq_embedding` | — | arreglo de 1024 números | sí | Vector de `content` |
| `metadata.faq_id` | ID | texto | sí | Igual que `_id` |
| `metadata.category` | Categoría | texto | sí | `product`, `purchase`, `returns`, `discounts`, `loyalty` |
| `metadata.subcategory` | Subcategoría | texto | sí | |
| `metadata.intent` | Intención | texto | sí | Una por FAQ |
| `metadata.scope` | Ámbito | texto | sí | `general`, `categoría`, `producto` |
| `metadata.product_name` | Producto | texto | no | Solo si el ámbito es `producto` |
| `metadata.question` | Pregunta | texto | sí | |
| `metadata.alt_questions` | Preguntas alternativas | arreglo de texto | no | Separadas por ` \| ` en el PDF |
| `metadata.answer` | Respuesta | texto | sí | Incluye los campos propios de la categoría (Detalles, Pasos, Excepciones y demás), cada uno en su línea con su etiqueta |
| `metadata.conditions` | Condiciones | texto | no | No entra al vector; sí a la búsqueda de texto y al modelo |
| `metadata.keywords` | Palabras clave | arreglo de texto | sí | |
| `metadata.source` | Fuente | texto | sí | Tal como está en el PDF |
| `metadata.source_refs` | — | arreglo de texto | no | **Derivado.** Cada fuente como `_id` de `policy` (`POL-DEVO-002#5`) o como SKU de la ficha (`WM-CC-2401`) |
| `metadata.locale` | Idioma (del documento) | texto | sí | `es` |
| `metadata.is_time_sensitive` | Sensible al tiempo | booleano | sí | |
| `metadata.last_verified` | Última verificación | texto, fecha | sí | |
| `metadata.status` | Estado | texto | sí | `activo`, `revisión`, `obsoleto` |

Ejemplo, con contenido real del corpus. El vector se muestra abreviado:

```json
{
  "_id": "FAQ-DEVO-009",
  "content": "¿Me reembolsan el costo de envío original cuando devuelvo un pedido?\n¿Se devuelve lo que pagué de envío a domicilio al regresar mi compra?\n¿Qué pasa con el cargo de envío inicial en una devolución por cambio de opinión?\nNo, el costo de envío original pagado al comprar no se reembolsa en devoluciones por cambio de opinión ni en devoluciones parciales donde conservas otros artículos del pedido.\nExcepciones: Debido a que el flete inicial no se reintegra en esos casos, el pago original figura como parcialmente reembolsado incluso si devolviste todas las unidades por cambio de opinión. Si todas las unidades de un pedido con envío resultaron afectadas por defecto, producto equivocado o daño en tránsito y solicitas recuperar también el envío inicial, soporte escala el ajuste a Supervisión de Operaciones.",
  "metadata": {
    "faq_id": "FAQ-DEVO-009",
    "category": "returns",
    "subcategory": "reembolso",
    "intent": "return_original_shipping_cost",
    "scope": "general",
    "question": "¿Me reembolsan el costo de envío original cuando devuelvo un pedido?",
    "alt_questions": [
      "¿Se devuelve lo que pagué de envío a domicilio al regresar mi compra?",
      "¿Qué pasa con el cargo de envío inicial en una devolución por cambio de opinión?"
    ],
    "answer": "No, el costo de envío original pagado al comprar no se reembolsa en devoluciones por cambio de opinión ni en devoluciones parciales donde conservas otros artículos del pedido.\nExcepciones: Debido a que el flete inicial no se reintegra en esos casos, el pago original figura como parcialmente reembolsado incluso si devolviste todas las unidades por cambio de opinión. Si todas las unidades de un pedido con envío resultaron afectadas por defecto, producto equivocado o daño en tránsito y solicitas recuperar también el envío inicial, soporte escala el ajuste a Supervisión de Operaciones.",
    "conditions": "El pedido debe cumplir la revisión correspondiente al motivo de devolución dentro del plazo de 30 días naturales desde la entrega.",
    "keywords": [
      "costo de envío original",
      "flete inicial",
      "parcialmente reembolsado",
      "cambio de opinión"
    ],
    "source": "POL-DEVO-001, sección 2; POL-DEVO-001, sección 6; POL-DEVO-002, sección 5; POL-DEVO-007, sección 4",
    "source_refs": [
      "POL-DEVO-001#2",
      "POL-DEVO-001#6",
      "POL-DEVO-002#5",
      "POL-DEVO-007#4"
    ],
    "locale": "es",
    "is_time_sensitive": false,
    "last_verified": "2026-12-10",
    "status": "activo"
  },
  "faq_embedding": ["… 1024 números …"]
}
```

## Colección `policy`

Un documento por sección. Cada uno repite los metadatos del encabezado de su política y
agrega el número y el título de la sección. El `_id` une el identificador de la política y
el número de sección: `POL-DEVO-002#5`.

| Campo | Campo en el PDF | Tipo | Oblig. | Notas |
|---|---|---|:-:|---|
| `_id` | — | texto | sí | `policy_id`, `#` y número de sección |
| `content` | — | texto | sí | Nombre de la política, título de la sección y texto de la sección, uno por línea |
| `policy_embedding` | — | arreglo de 1024 números | sí | Vector de `content` |
| `metadata.policy_id` | ID de política | texto | sí | |
| `metadata.policy_name` | Nombre | texto | sí | |
| `metadata.policy_type` | Tipo | texto | sí | `policy`, `terms`, `promotion`, `operational` |
| `metadata.category` | Categoría | texto | sí | 15 valores, uno por prefijo del catálogo. El validador solo acepta esos 15 |
| `metadata.subcategory` | Subcategoría | texto | no | |
| `metadata.market` | Mercado | texto | sí | `global` |
| `metadata.locale` | Idioma | texto | sí | `es` |
| `metadata.channel` | Canal | texto | no | `online`, `store`, `all`. Si falta, vale lo mismo que `all` |
| `metadata.customer_type` | Tipo de cliente | texto | no | |
| `metadata.purchase_origin` | Origen de la compra | texto | no | `online`, `store`, `authorized_seller` |
| `metadata.product_category` | Categoría de producto | texto | no | |
| `metadata.effective_date` | Vigente desde | texto, fecha | no | |
| `metadata.expiration_date` | Vigente hasta | texto, fecha | no | |
| `metadata.last_verified` | Última verificación | texto, fecha | sí | |
| `metadata.version` | Versión | entero | sí | |
| `metadata.supersedes` | Sustituye a | texto | no | `policy_id` de la política sustituida |
| `metadata.source` | Fuente | texto | sí | Área que emite la política |
| `metadata.source_type` | Tipo de fuente | texto | sí | `official_policy` |
| `metadata.authority_level` | Nivel de autoridad | entero | sí | 1 a 4; menor número, mayor autoridad |
| `metadata.is_time_sensitive` | Sensible al tiempo | booleano | sí | |
| `metadata.requires_human_escalation` | Requiere escalamiento | booleano | sí | Vale para toda la política. Ver «Escalamiento» |
| `metadata.related_policy_ids` | Políticas relacionadas | arreglo de texto | no | |
| `metadata.related_faq_ids` | — | arreglo de texto | no | **Derivado.** FAQs que citan esta sección; la carga lo calcula con `source_refs` |
| `metadata.status` | Estado | texto | sí | `active`, `under_review`, `expired`, `superseded`, `archived` |
| `metadata.section_number` | línea `Sección N.` | entero | sí | |
| `metadata.section_title` | línea `Sección N.` | texto | sí | |

Ejemplo, con contenido real del corpus. El vector se muestra abreviado:

```json
{
  "_id": "POL-DEVO-002#5",
  "content": "Devolución de compras en línea\nDevoluciones parciales y cambio de estado del pedido\nEn un pedido en línea compuesto por varios artículos o por más de una unidad de la misma referencia puedes devolver únicamente las unidades que necesites sin obligación de regresar el resto de la compra. Mientras la devolución se encuentra solicitada o aprobada, el pedido conserva su estado de orden entregada, y únicamente cambia a orden parcialmente devuelta o a orden devuelta cuando la devolución queda reembolsada. Wellmart reembolsa exclusivamente el importe neto pagado por las unidades devueltas; el costo de envío original no se reembolsa en devoluciones parciales ni por cambio de opinión, dejando el pago como parcialmente reembolsado.",
  "metadata": {
    "policy_id": "POL-DEVO-002",
    "policy_name": "Devolución de compras en línea",
    "policy_type": "policy",
    "category": "returns",
    "subcategory": "compra en línea",
    "market": "global",
    "locale": "es",
    "channel": "online",
    "purchase_origin": "online",
    "effective_date": "2026-01-01",
    "last_verified": "2026-12-10",
    "version": 1,
    "source": "Dirección de Atención a Clientes de Wellmart",
    "source_type": "official_policy",
    "authority_level": 1,
    "is_time_sensitive": false,
    "requires_human_escalation": false,
    "related_policy_ids": [
      "POL-DEVO-001",
      "POL-DEVO-007",
      "POL-DEVO-008"
    ],
    "related_faq_ids": [
      "FAQ-DEVO-007",
      "FAQ-DEVO-009"
    ],
    "status": "active",
    "section_number": 5,
    "section_title": "Devoluciones parciales y cambio de estado del pedido"
  },
  "policy_embedding": ["… 1024 números …"]
}
```

## Relación entre las dos colecciones

No hay claves foráneas. La relación se guarda en los dos sentidos, como listas de
identificadores:

- De la FAQ a sus fuentes: `faq.metadata.source_refs` contiene valores de `policy._id`.
- De la sección a sus FAQs: `policy.metadata.related_faq_ids` contiene valores de `faq._id`.

Hoy 122 de las 227 secciones están citadas por alguna FAQ. Las 20 FAQs de producto citan
una ficha y su `source_refs` lleva el SKU, que no existe como documento en MongoDB.

## Vigencia

Cada corpus conserva su vocabulario de estado. Solo un valor de cada uno aparece en las
búsquedas:

| Colección | Valor vigente | Valores que no se buscan |
|---|---|---|
| `faq` | `activo` | `revisión`, `obsoleto` |
| `policy` | `active` | `under_review`, `expired`, `superseded`, `archived` |

Las tres búsquedas aplican ese filtro siempre, sin que el operador lo pida. El corpus trae
14 documentos no vigentes a propósito, para probarlo: 2 FAQs y las 12 secciones de 3
políticas (una sustituida, una en revisión y una vencida).

## Escalamiento

`requires_human_escalation` es un dato del encabezado de la política, así que vale para
todas sus secciones. Hoy lo tienen en «sí» 7 políticas: las que tratan por completo de
fraude, seguridad o salud. Otras políticas son mixtas: solo una de sus secciones ordena
escalar, por ejemplo un paquete perdido o una discrepancia de puntos. Esas quedan en «no».

Por eso el campo no basta para decidir la alerta «Este caso debe escalarse». La regla es
(RF-21):

1. Si alguna fuente citada tiene `requires_human_escalation` en «sí», el caso se escala.
2. Si no, lo decide el modelo con las reglas del agente: reconoce las situaciones de RF-21
   leyendo la sección recuperada y lo declara en su respuesta, con el canal.

El resultado se guarda en `metadata.escalation` del evento de la respuesta
([MODELO-MEMORIA-MONGODB.md](MODELO-MEMORIA-MONGODB.md)), y de ahí lo lee la pantalla.

## Índices

Los crea [01-colecciones-e-indices.js](01-colecciones-e-indices.js).

**Índices normales**

| Colección | Índice | Para qué |
|---|---|---|
| `policy` | `policy_seccion_unica`: `policy_id` + `section_number`, único | Impide dos documentos para la misma sección |
| `policy` | `policy_estado_categoria` | Listar políticas vigentes por categoría sin buscar |
| `faq` | `faq_estado_categoria` | Listar FAQs vigentes por categoría sin buscar |
| `faq` | `faq_fuentes`: `source_refs` | Encontrar las FAQs que citan una sección |

**Índices vectoriales** (`vectorSearch`)

| Índice | Vector | Campos de filtro |
|---|---|---|
| `faq_vector_index` | `faq_embedding`, 1024, coseno | `status`, `category`, `product_name` |
| `policy_vector_index` | `policy_embedding`, 1024, coseno | `status`, `category`, `product_category`, `channel`, `purchase_origin` |

**Índices de texto** (`search`), con el analizador `lucene.spanish`

| Índice | Campos de texto | Campos exactos |
|---|---|---|
| `faq_text_index` | `content`, `keywords`, `conditions` | `faq_id`, `status`, `category`, `product_name` |
| `policy_text_index` | `content` | `policy_id`, `section_number` (número), `status`, `category`, `product_category`, `channel`, `purchase_origin` |

El analizador en español hace que "devoluciones" encuentre "devolución". Los campos exactos
sirven para filtrar y para encontrar un documento por su identificador completo.

**Validadores.** Las dos colecciones tienen un validador `$jsonSchema` en modo estricto.
Rechaza un documento sin sus campos obligatorios, con un valor fuera de su lista, con un
campo que no esté en el modelo, con un opcional vacío, con una FAQ de ámbito `producto` sin
producto (o con producto sin serlo) o con un vector que no tenga 1024 dimensiones. Un vector de otro tamaño se guardaría sin error, pero
el índice vectorial lo ignoraría y el documento dejaría de aparecer.

## Los tres tipos de búsqueda

Las consultas están en [02-consultas-busqueda.js](02-consultas-busqueda.js). Cada búsqueda se
ejecuta por separado en `faq` y en `policy`, y el operador ve dos listas.

| Tipo | Etapa de MongoDB | Qué recibe | Calcula un vector |
|---|---|---|:-:|
| Texto | `$search` | Las palabras de la consulta | no |
| Semántica | `$vectorSearch` | El vector de la consulta | sí |
| Híbrida | `$rankFusion` sobre las dos anteriores | Palabras y vector | sí |

- **Texto.** Busca las palabras en `content` y, en `faq`, también en palabras clave y
  condiciones. Si la consulta es un identificador completo, ese documento sale primero:
  `FAQ-DEVO-001`, `POL-DEVO-002` (todas sus secciones) o `POL-DEVO-002#5` (esa sección).
- **Semántica.** Compara el vector de la consulta con los vectores de la colección. Examina
  200 candidatos y devuelve los más cercanos. La consulta se vectoriza como pregunta y los
  documentos, como documento (ver «Cómo se calcula un vector»).
- **Híbrida.** Ejecuta las dos y las fusiona por posición (reciprocal rank fusion), con el
  mismo peso. Cada resultado trae el campo `origen`, con su posición en cada búsqueda; `0`
  significa que esa búsqueda no lo devolvió. Es el tipo por omisión.

`$rankFusion` exige que todas sus búsquedas sean sobre la misma colección. Por eso no hay un
orden único entre FAQs y políticas.

Las tres búsquedas son agregaciones propias, no llamadas al almacén de vectores de Spring
AI. Se comprobó en el JAR de Spring AI 2.1.0 que su filtro (`Filter.Expression`) solo
admite `$eq`, `$ne`, `$gt`, `$gte`, `$lt`, `$lte`, `$in`, `$nin`, `$and` y `$or`: no puede
expresar «el campo no existe», que los filtros de `policy` necesitan.

**Filtros**

| Filtro | Colección | Regla |
|---|---|---|
| Estado | las dos | Siempre: solo el valor vigente |
| Categoría | las dos | Igualdad |
| Producto | `faq` | Igualdad con `product_name` |
| Categoría de producto | `policy` | El valor pedido, o políticas sin ese campo |
| Canal | `policy` | El valor pedido, o `all`, o políticas sin ese campo |
| Origen de la compra | `policy` | El valor pedido, o políticas sin ese campo |

Canal y origen no existen en las FAQs. En las políticas, 47 de 55 valen para todos los
canales y 48 no restringen el origen: un filtro por igualdad simple las dejaría fuera.

## Scripts

El script `03` elimina y recrea la base de prueba. Confirmar que `WELLMART_PRUEBA_DB`
designa una base desechable y exclusiva (por omisión `wellmart_prueba`) y usar `wellmart_pruebas`.
La carga canónica reemplaza documentos de `faq` y `policy` y elimina los identificadores
ajenos al corpus. Confirmar que se puede reemplazar el contenido del destino antes de cargar. Para verificar
sin una segunda carga, usar `verificar_mongodb.py --skip-repeat`. La prueba completa de
repetibilidad requiere una copia aislada.

| Archivo | Qué hace |
|---|---|
| [01-colecciones-e-indices.js](01-colecciones-e-indices.js) | Crea las colecciones con sus validadores, los cuatro índices normales y los cuatro de búsqueda. Se puede repetir: no borra documentos |
| [02-consultas-busqueda.js](02-consultas-busqueda.js) | Define las tres búsquedas como funciones. No ejecuta nada |
| [03-prueba-indices.js](03-prueba-indices.js) | Prueba validadores, índices, filtros y las tres búsquedas en la base desechable `wellmart_prueba`, y la borra |
| [07-usuarios-y-roles.js](07-usuarios-y-roles.js) | Crea el usuario de la aplicación (`wellmart_app`), el de las pruebas (`wellmart_pruebas`) y el del alta de operadores (`wellmart_alta`), con privilegios mínimos |
| [modelo-documental.html](modelo-documental.html) | Diagrama interactivo de las dos colecciones. [Fuente editable](../../docs/diagramas/modelo-documental.erd.json) |

```text
mongosh "<uri>" 01-colecciones-e-indices.js
mongosh "<uri>" 03-prueba-indices.js
```

`01` toma la base de la variable de entorno `WELLMART_DB`; por omisión es `wellmart`.

**Usuarios.** `01` y la carga crean colecciones, validadores e índices: los ejecuta un
administrador. `03` corre con `wellmart_pruebas`, que solo tiene permisos (`readWrite` y
`dbAdmin`) sobre la base desechable. La aplicación usa `wellmart_app`, que en estas dos
colecciones solo puede leer. `07` crea los usuarios; las contraseñas llegan por
variables de entorno:

```text
WELLMART_APP_PASSWORD=... WELLMART_PRUEBAS_PASSWORD=... WELLMART_ALTA_PASSWORD=... mongosh "<uri de administrador>" 07-usuarios-y-roles.js
```

## Qué está comprobado y qué no

Comprobado en MongoDB Community 9.0.8 con mongot 1.79.1:

- `01` se ejecuta dos veces sin error y deja los cuatro índices de búsqueda consultables.
- `03` pasa sus 36 comprobaciones: los validadores rechazan lo inválido, los tres tipos de
  búsqueda responden, los filtros incluyen y excluyen lo esperado y ningún documento no
  vigente aparece. Pasa igual con el usuario `wellmart_pruebas`.
- La carga (`knowledge-base/carga/cargar_base_conocimiento.py`) deja 87 FAQs y 227
  secciones con estos validadores, y su verificación pasa completa. Con `voyage-4-nano` y
  diez preguntas escritas con otras palabras, el documento esperado quedó entre los tres
  primeros en 10 de 10 con la búsqueda semántica y en 9 de 10 con la híbrida.
- El vector se guarda como arreglo de números de doble precisión, como exige el validador.

## Construido después

- La clase que conecta la aplicación con el servicio `embeddings` ya existe: `VoyageLocalEmbeddingsService` (RF-34, cerrado).
