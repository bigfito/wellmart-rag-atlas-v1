# Modelo de datos de MongoDB — memoria de Wellmart ROC

Base `wellmart`. Tres colecciones: `session` y `session_event` para la conversación actual,
y `customer_memory` para lo que se recuerda de un cliente entre conversaciones.

La base de conocimiento (`faq` y `policy`) está en
[MODELO-DATOS-MONGODB.md](MODELO-DATOS-MONGODB.md).

## El requerimiento y dónde se cumple

> El asistente debería recordar la conversación actual, conservar información útil sobre el
> cliente entre distintas sesiones y recuperar conocimientos relevantes sobre políticas o
> productos por su significado, en lugar de depender de palabras clave exactas.

| Parte del requerimiento | Dónde se cumple | Requerimiento |
|---|---|---|
| Recordar la conversación actual | `session` y `session_event` | RF-03 |
| Conservar información útil del cliente entre sesiones | `customer_memory` | RF-04 |
| Recuperar conocimiento por su significado | `faq` y `policy`, con `$vectorSearch` | RF-05 y RF-23 |

Del conocimiento de productos hoy existen 20 FAQs sobre 4 de los 15 productos del catálogo.
El catálogo completo vive en PostgreSQL, sin vectores.

## Decisiones tomadas

| Tema | Decisión |
|---|---|
| Conversación actual | Session Memory de Spring AI, con un almacén propio sobre MongoDB. Spring AI 2.1.0 solo trae almacén para bases SQL. |
| Cliente de la conversación | El operador lo identifica al inicio. Una consulta general no lleva cliente y no usa memoria de largo plazo. |
| Qué se recuerda del cliente | Datos y preferencias sueltos, y un resumen por conversación terminada. |
| Quién decide guardar | El copiloto propone y el operador aprueba. Nada se guarda sin aprobación. |
| Cómo se recupera | Por significado, con vector, filtrando siempre por el cliente. |
| Caducidad de la conversación | 30 días después del último mensaje. |
| Caducidad de la memoria del cliente | 12 meses después de su último uso, o antes si el cliente pide eliminarla. |
| Datos que no se guardan | Datos de salud y datos de pago. |

En los ejemplos, las fechas se muestran como texto para leerlas mejor. En MongoDB son
valores de tipo fecha, que es lo que necesitan los índices de caducidad.

## Colección `session`

Un documento por conversación. Guarda quién la atiende, de qué cliente es y el estado de su
bitácora.

| Campo | Tipo | Oblig. | Notas |
|---|---|:-:|---|
| `_id` | texto | sí | Identificador de la sesión |
| `created_at` | fecha y hora | sí | |
| `expires_at` | fecha y hora | sí | 30 días después del último mensaje; se mueve en cada turno |
| `event_version` | entero largo | sí | Sube en cada escritura a la bitácora |
| `last_seq` | entero largo | sí | Último número de orden entregado a un evento |
| `metadata.principal_name` | texto | sí | Operador dueño de la conversación |
| `metadata.customer_id` | entero largo | no | `cliente_id` de PostgreSQL. Se omite en una consulta general |
| `metadata.title` | texto | no | |

```json
{
  "_id": "9f2c6a1e-5b7d-4c13-8a40-2e6f0d3b7c11",
  "created_at": "2026-12-10T23:41:07Z",
  "expires_at": "2027-01-09T23:44:52Z",
  "event_version": 2,
  "last_seq": 4,
  "metadata": { "principal_name": "ana.operadora", "customer_id": 7 }
}
```

## Colección `session_event`

La bitácora de la conversación. Un documento por evento: un mensaje del operador, una
respuesta del copiloto, el resultado de una herramienta o una compactación. **Solo se
agregan eventos**: un evento no se modifica ni se borra mientras su conversación exista.

| Campo | Tipo | Oblig. | Notas |
|---|---|:-:|---|
| `_id` | texto | sí | Identificador del evento, único entre todas las conversaciones |
| `session_id` | texto | sí | `_id` de su conversación |
| `seq` | entero largo | sí | Orden dentro de la conversación: 1, 2, 3… |
| `timestamp` | fecha y hora | sí | |
| `event_type` | texto | sí | `MESSAGE`, `COMPACTION` u otro tipo de Spring AI |
| `message_type` | texto | no | `USER`, `ASSISTANT`, `SYSTEM` o `TOOL`; solo si el evento lleva un mensaje |
| `message_content` | texto | no | Texto del mensaje, en su propio campo para poder buscarlo |
| `payload` | objeto | sí | Las partes del mensaje: texto, llamadas a herramientas y sus resultados |
| `metadata.search_type` | texto | no | `text`, `semantic` o `hybrid`: el tipo de búsqueda del turno (RF-23) |
| `metadata.sources` | arreglo de texto | no | Fuentes citadas en la respuesta, como `_id` de `faq` o `policy` |
| `metadata.memory_ids` | arreglo de texto | no | Memorias del cliente que se usaron en la respuesta |
| `expires_at` | fecha y hora | sí | El mismo que el de su conversación |

```json
{
  "_id": "e2",
  "session_id": "9f2c6a1e-5b7d-4c13-8a40-2e6f0d3b7c11",
  "seq": 2,
  "timestamp": "2026-12-10T23:41:15Z",
  "event_type": "MESSAGE",
  "message_type": "ASSISTANT",
  "message_content": "Va retrasado; la entrega estimada ya venció.",
  "payload": { "parts": [{ "type": "text", "text": "Va retrasado; la entrega estimada ya venció." }] },
  "metadata": { "search_type": "hybrid", "sources": ["POL-ENVI-004#1"] },
  "expires_at": "2027-01-09T23:44:52Z"
}
```

Los cuatro campos `event_type`, `message_type`, `message_content` y `payload` son la forma en
que Spring AI guarda un evento en su almacén SQL. Este modelo la conserva. El contenido
exacto de `payload` lo define Spring AI.

**El rastro de RF-10 sale de aquí.** Las herramientas usadas están en `payload`, y el tipo de
búsqueda, las fuentes y las memorias usadas, en `metadata`. No hace falta otra colección.

### Dos escrituras a la vez

Si dos peticiones escriben en la misma conversación, la segunda no debe pisar a la primera.
Quien escribe indica la versión que leyó:

1. Actualiza `session` solo si `event_version` sigue siendo la que leyó. En esa misma
   operación sube la versión, reserva los números de orden y mueve la caducidad.
2. Si nadie más escribió, inserta los eventos con los números reservados.
3. Si la versión ya cambió, no escribe nada y devuelve "falso".

Un índice único sobre `session_id` y `seq` impide dos eventos con el mismo orden. La
aplicación hace los pasos 1 y 2 dentro de una transacción.

## Colección `customer_memory`

Un documento por memoria aprobada. Tiene la misma forma que `faq` y `policy`: `content`,
`metadata` y el vector.

| Campo | Tipo | Oblig. | Notas |
|---|---|:-:|---|
| `_id` | texto | sí | |
| `content` | texto | sí | Lo que se recuerda, en una frase. De él se calcula el vector |
| `memory_embedding` | arreglo de 1024 números | sí | `voyage-4-large`, igual que la base de conocimiento |
| `metadata.customer_id` | entero largo | sí | `cliente_id` de PostgreSQL |
| `metadata.kind` | texto | sí | `fact`: dato o preferencia. `summary`: resumen de una conversación |
| `metadata.key` | texto | solo en `fact` | Qué dato es, por ejemplo `refund_preference`. Uno por cliente |
| `metadata.session_id` | texto | sí | Conversación en la que se propuso |
| `metadata.approved_by` | texto | sí | Operador que aprobó guardarla |
| `metadata.approved_at` | fecha y hora | sí | |
| `metadata.last_used_at` | fecha y hora | sí | Se renueva cuando la memoria se usa en una respuesta |
| `metadata.expires_at` | fecha y hora | sí | 12 meses después de `last_used_at` |

```json
{
  "_id": "m1",
  "content": "Prefiere el reembolso en tarjeta de regalo.",
  "metadata": {
    "customer_id": 7,
    "kind": "fact",
    "key": "refund_preference",
    "session_id": "9f2c6a1e-5b7d-4c13-8a40-2e6f0d3b7c11",
    "approved_by": "ana.operadora",
    "approved_at": "2026-12-10T23:44:52Z",
    "last_used_at": "2026-12-10T23:44:52Z",
    "expires_at": "2027-12-10T23:44:52Z"
  },
  "memory_embedding": ["… 1024 números …"]
}
```

- **Datos (`fact`).** Cada uno tiene una clave y un cliente solo puede tener un dato por
  clave. Guardar otro con la misma clave reemplaza al anterior. Así se cumple el criterio de
  RF-04: cada memoria tiene alcance (el cliente), clave y fecha.
- **Resúmenes (`summary`).** No llevan clave y un cliente puede tener muchos.
- **Solo lo aprobado.** La propuesta del copiloto vive en la conversación. La memoria se
  crea cuando el operador la aprueba, y guarda quién la aprobó.
- **Sin datos de contacto.** El cliente se identifica solo por `customer_id`. Nombre, correo
  y teléfono siguen en PostgreSQL.

## Cómo se usa en un turno

1. El operador abre una conversación e identifica al cliente. Se crea el documento de
   `session`.
2. El operador escribe la pregunta.
3. La aplicación lee de `session_event` la vista activa de la conversación.
4. Si hay cliente, busca en `customer_memory` las memorias más cercanas a la pregunta.
5. Busca en `faq` y `policy` con el tipo de búsqueda elegido.
6. El modelo responde con todo ese contexto.
7. La aplicación agrega a la bitácora la pregunta, las llamadas a herramientas y la
   respuesta, y renueva la caducidad de las memorias usadas.
8. Si el copiloto propone recordar algo y el operador lo aprueba, se guarda en
   `customer_memory`.

## Búsqueda de memorias

`$vectorSearch` sobre `memory_embedding`, con filtro por `customer_id`. Es una búsqueda
exacta (`exact: true`), no aproximada: un cliente tiene pocas memorias y el filtro deja muy
pocos candidatos, así que comparar contra todos es rápido y no deja ninguno fuera.

El filtro por cliente va dentro de la búsqueda. Una memoria de otro cliente nunca llega a
compararse.

## Caducidad y eliminación

| Qué | Cuándo se borra | Cómo |
|---|---|---|
| Conversación y sus eventos | 30 días después del último mensaje | Índice TTL sobre `expires_at` en las dos colecciones |
| Memoria del cliente | 12 meses después de su último uso | Índice TTL sobre `metadata.expires_at` |
| Todo lo de un cliente | Cuando el cliente lo pide (POL-PRIV-003) | `eliminarDatosDeCliente`: borra sus memorias, sus conversaciones y los eventos de estas |

En cada turno, la caducidad de la conversación y la de todos sus eventos se mueven a la
misma fecha. Por eso se borran juntos y no quedan eventos huérfanos.

**Datos sensibles.** La memoria no guarda datos de salud ni de pago. La base de datos no
puede reconocer el significado de un texto: esta regla la aplican las reglas del agente
(RF-20), que no propone esos datos, y el operador, que no los aprueba.

## Índices

Los crea [04-memoria-colecciones-e-indices.js](04-memoria-colecciones-e-indices.js).

| Colección | Índice | Para qué |
|---|---|---|
| `session` | `session_caducidad`, TTL sobre `expires_at` | Borrar la conversación caducada |
| `session` | `session_cliente`: `customer_id` + `created_at` | Conversaciones de un cliente; solo indexa las que tienen cliente |
| `session` | `session_operador`: `principal_name` + `created_at` | Conversaciones de un operador |
| `session_event` | `evento_orden`: `session_id` + `seq`, único | Leer la bitácora en orden e impedir dos eventos con el mismo orden |
| `session_event` | `evento_caducidad`, TTL sobre `expires_at` | Borrar los eventos junto con su conversación |
| `customer_memory` | `memoria_caducidad`, TTL sobre `metadata.expires_at` | Borrar la memoria sin uso |
| `customer_memory` | `memoria_dato_unico`: `customer_id` + `key`, único, solo en `fact` | Un dato por cliente y clave |
| `customer_memory` | `memoria_cliente`: `customer_id` + `kind` + `approved_at` | Listar y borrar las memorias de un cliente |
| `customer_memory` | `memory_vector_index`: vectorial, 1024, coseno, filtros `customer_id` y `kind` | Recuperar memorias por significado |

Las tres colecciones tienen un validador `$jsonSchema` en modo estricto. Entre otras cosas,
rechaza una conversación sin operador, una memoria sin operador que la apruebe, un dato sin
clave y un vector que no tenga 1024 dimensiones.

## Scripts

| Archivo | Qué hace |
|---|---|
| [04-memoria-colecciones-e-indices.js](04-memoria-colecciones-e-indices.js) | Crea las tres colecciones con sus validadores y sus índices. Se puede repetir: no borra documentos |
| [05-consultas-memoria.js](05-consultas-memoria.js) | Define las operaciones de memoria como funciones. No ejecuta nada |
| [06-prueba-memoria.js](06-prueba-memoria.js) | Prueba todo en la base desechable `wellmart_prueba` y la borra. Tarda cerca de un minuto |
| [modelo-memoria.html](modelo-memoria.html) | Diagrama interactivo de las tres colecciones. Su fuente es `.archify/erd-memoria-wellmart-20261210-190509/candidate.json` |

```text
mongosh "<uri>" 04-memoria-colecciones-e-indices.js
mongosh "<uri>" 06-prueba-memoria.js
```

## Qué está comprobado y qué no

Comprobado en MongoDB Community 9.0.8 con mongot 1.79.1:

- `04` se ejecuta dos veces sin error, junto con `01`, y deja el índice vectorial consultable.
- `06` pasa sus 28 comprobaciones. Entre ellas: una escritura con versión vieja no escribe
  nada; la búsqueda nunca devuelve memorias de otro cliente; un dato con la misma clave
  reemplaza al anterior; y MongoDB borra por sí solo una conversación caducada con sus
  eventos.

No comprobado todavía:

- **El almacén de Spring AI.** Falta escribir la clase que conecta Session Memory con estas
  colecciones. El contenido exacto de `payload` se confirma con ella.
- **Vectores reales.** La prueba usa vectores sintéticos.
- **La regla de datos sensibles.** Depende de las reglas del agente, que aún no existen.

## Pendiente

- Definir cómo se identifica el operador (`principal_name`). La aplicación todavía no tiene
  inicio de sesión.
- La pantalla donde el operador aprueba o descarta una memoria propuesta.
- Decidir cuándo se da por terminada una conversación para proponer su resumen.
