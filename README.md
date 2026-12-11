<p align="center">
  <img src="docs/img/banner.svg" alt="Wellmart ROC — Retail Operations Copilot" width="100%">
</p>

<p align="center">
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-863E26?logo=openjdk&logoColor=white">
  <img alt="Spring Boot 4.2.0" src="https://img.shields.io/badge/Spring_Boot-4.2.0-4B7D5C?logo=springboot&logoColor=white">
  <img alt="Spring AI 2.1.0" src="https://img.shields.io/badge/Spring_AI-2.1.0-697E4E?logo=spring&logoColor=white">
  <img alt="MongoDB 9.0.8" src="https://img.shields.io/badge/MongoDB-9.0.8-39654A?logo=mongodb&logoColor=white">
  <img alt="MongoDB Search 1.79.1" src="https://img.shields.io/badge/MongoDB_Search-1.79.1-2D523D?logo=mongodb&logoColor=white">
  <img alt="PostgreSQL 18.7" src="https://img.shields.io/badge/PostgreSQL-18.7-294F72?logo=postgresql&logoColor=white">
  <img alt="Docker Compose" src="https://img.shields.io/badge/Docker-Compose-5B7FA4?logo=docker&logoColor=white">
  <img alt="Claude Opus 5.5" src="https://img.shields.io/badge/LLM-Claude_Opus_5.5-A74E2D">
  <img alt="Voyage AI" src="https://img.shields.io/badge/Embeddings-Voyage_AI-6B3322">
</p>

# 🌿 Wellmart ROC

**Wellmart ROC** (*Retail Operations Copilot*) es un copiloto de IA para los operadores de
atención a clientes de Wellmart. Responde preguntas en lenguaje natural con dos fuentes: las
**políticas y preguntas frecuentes** de la empresa, recuperadas por significado en MongoDB, y
los **pedidos** del cliente, consultados en PostgreSQL. Recuerda la conversación en curso y
lo que un operador aprobó guardar de cada cliente. Cada respuesta cita la fuente de la que
sale.

> [!NOTE]
> El proyecto está en construcción. Hoy tiene listos el entorno local, los requerimientos, los
> modelos de datos de PostgreSQL y de MongoDB, los datos de pedidos, el corpus de documentos y
> la guía de marca. La aplicación es todavía un esqueleto. El detalle está en
> [Estado del proyecto](#-estado-del-proyecto).

## 📑 Contenido

1. [Arquitectura](#️-arquitectura)
2. [Stack tecnológico](#-stack-tecnológico)
3. [Estructura del repositorio](#️-estructura-del-repositorio)
4. [Puesta en marcha](#-puesta-en-marcha)
5. [Servicios y conexiones](#-servicios-y-conexiones)
6. [Datos de pedidos en PostgreSQL](#-datos-de-pedidos-en-postgresql)
7. [Modelo de datos en MongoDB](#-modelo-de-datos-en-mongodb)
8. [Corpus de políticas y FAQs](#-corpus-de-políticas-y-faqs)
9. [Imagen de marca](#-imagen-de-marca)
10. [Aplicación wellmart-rag](#-aplicación-wellmart-rag)
11. [Probar MongoDB Search](#-probar-mongodb-search)
12. [Estado del proyecto](#-estado-del-proyecto)
13. [Notas y limitaciones](#️-notas-y-limitaciones)

## 🏗️ Arquitectura

<p align="center">
  <img src="docs/img/arquitectura.png" alt="Diagrama de arquitectura de Wellmart ROC" width="100%">
</p>

Así viaja una consulta:

1. 🧑‍💼 El **operador** identifica al cliente y escribe su pregunta en la pantalla de chat.
2. 💬 El **backend** recupera la conversación en curso y las memorias aprobadas de ese cliente.
3. 🧠 Convierte la pregunta en un vector con **Voyage AI**.
4. 🔎 **MongoDB Search** devuelve los fragmentos de políticas y FAQs más relevantes, con el
   tipo de búsqueda que eligió el operador: texto, semántica o híbrida.
5. 🛒 Si la pregunta trata de un pedido, el modelo pide sus datos y el backend los lee de
   **PostgreSQL** con un rol de solo lectura.
6. ✍️ **Claude** redacta la respuesta con ese contexto.
7. 📎 El operador recibe la respuesta con sus **fuentes citadas**.

El modelo nunca habla directo con las bases de datos: todo pasa por el backend. La versión
interactiva del diagrama está en
[docs/wellmart-roc-architecture.html](docs/wellmart-roc-architecture.html).

## 🧰 Stack tecnológico

| | Componente | Versión | Para qué se usa |
|:-:|---|---|---|
| ☕ | Java | 25 | Lenguaje de la aplicación |
| 🍃 | Spring Boot | 4.2.0 | Backend web, con Tomcat 11.0.27 embebido |
| 🤖 | Spring AI | 2.1.0 | Orquestación del agente, herramientas y memoria |
| 🖼️ | Thymeleaf | 3.1.7 | Pantallas del operador |
| 📦 | Apache Maven | 3.10.3 | Compilación, fijado con Maven Wrapper |
| 🥬 | MongoDB Community Server | 9.0.8 | Documentos, vectores y memoria (desarrollo) |
| 🔎 | MongoDB Search (mongot) | 1.79.1 | `$search` y `$vectorSearch` |
| ☁️ | MongoDB Atlas | M10 | Destino de la demo |
| 🐘 | PostgreSQL | 18.7 | Pedidos de tienda y de e-commerce |
| ✨ | Claude Opus 5.5 | `claude-opus-5-5` | Modelo de lenguaje |
| 🧭 | Voyage AI | familia `voyage-4` | Embeddings: `voyage-4-large` por API en la demo y `voyage-4-nano` en local |
| 🦙 | llama.cpp | `server-b13151` | Sirve `voyage-4-nano` en local, sin llave de API |
| 🐳 | Docker Compose | — | Entorno local |

## 🗂️ Estructura del repositorio

```text
.
├── 🐳 docker-compose.yml      MongoDB, mongot, Compass Web, PostgreSQL y embeddings
├── 🔑 .env.example            plantilla de variables; cópiala a .env
├── 📦 pom.xml · mvnw          proyecto Maven con wrapper
├── ⚙️ config/                 mongod.conf y mongot.conf
├── 📜 scripts/                mongod-init.js: replica set y usuarios
├── 📘 docs/                   requerimientos, reglas y arquitectura
├── 🗄️ data-models/            modelos de datos de PostgreSQL y de MongoDB
├── 📚 knowledge-base/         hechos, textos fuente y generador del corpus
├── 🎨 branding/               guía de imagen corporativa
├── ☕ src/                    aplicación wellmart-rag
└── 💾 mongo-data/ · mongot-data/ · postgres-data/ · embeddings-data/   datos locales (no se versionan)
```

| Carpeta | Contenido principal |
|---|---|
| 📘 [`docs/`](docs/) | [Documento base](docs/wellmart-mongodb-rag-v1.docx) con los requerimientos RF-01 a RF-27, [reglas de las FAQs](docs/reglas-faqs.md), [reglas de las políticas](docs/reglas-politicas.md) y el diagrama de arquitectura |
| 🐘 [`data-models/postgresql-model/`](data-models/postgresql-model/) | Esquema `retail`, datos sintéticos, rol de solo lectura, consultas del copiloto y verificación; todo explicado en [MODELO-DATOS-POSTGRESQL.md](data-models/postgresql-model/MODELO-DATOS-POSTGRESQL.md) |
| 🥬 [`data-models/mongodb-model/`](data-models/mongodb-model/) | Colecciones, validadores, índices, consultas y pruebas de la [base de conocimiento](data-models/mongodb-model/MODELO-DATOS-MONGODB.md) y de la [memoria](data-models/mongodb-model/MODELO-MEMORIA-MONGODB.md) |
| 📚 [`knowledge-base/`](knowledge-base/) | [Hoja de hechos](knowledge-base/hechos-wellmart.md), fichas de producto, textos fuente y los scripts que generan y verifican los PDF |
| 🎨 [`branding/`](branding/) | [BRANDING.md](branding/BRANDING.md): colores, tipografía, componentes y variables CSS |
| ☕ [`src/main/resources/`](src/main/resources/) | `application.yml`, 55 PDF en `policies/` y 5 PDF en `faqs/` |
| ☕ [`src/main/java/`](src/main/java/cloud/bigfito/rag/) | Paquete `cloud.bigfito.rag`, organizado por capas: `config`, `controller`, `service`, `repository` y `model` |

## 🚀 Puesta en marcha

Necesitas Docker Desktop y Java 25. Maven no hace falta: lo descarga el wrapper.

1. **Crea tu archivo de variables** y cambia las contraseñas:

   ```powershell
   Copy-Item .env.example .env
   ```

2. **Levanta los servicios:**

   ```powershell
   docker compose up -d --wait
   ```

3. **Carga los pedidos** en PostgreSQL con los pasos de
   [Datos de pedidos](#-datos-de-pedidos-en-postgresql).

4. **Compila y prueba la aplicación:**

   ```powershell
   .\mvnw.cmd verify
   ```

5. **Arráncala** en http://127.0.0.1:8081:

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

> [!TIP]
> El primer arranque tarda cerca de minuto y medio, porque los datos viven en carpetas de
> Windows y no en volúmenes de Docker.

El primer arranque inicia el replica set `rs0` y crea el usuario root y `mongotUser` (rol
`searchCoordinator`). Si defines `MONGO_ADMIN_USERNAME` y `MONGO_ADMIN_PASSWORD`, también
crea ese administrador con `root` y `searchCoordinator`. Solo lo crea si no existe: cambiar
su contraseña en `.env` no la actualiza en la base. Lo hace el healthcheck de `mongod` con
[scripts/mongod-init.js](scripts/mongod-init.js) y se puede repetir sin efectos.

## 🔌 Servicios y conexiones

| | Servicio | Imagen | Acceso desde el host |
|:-:|---|---|---|
| 🥬 | `mongod` | `mongodb/mongodb-community-server:9.0.8-ubi9` | `127.0.0.1:27017` |
| 🔎 | `mongot` | `mongodb/mongodb-community-search:1.79.1` | métricas en `127.0.0.1:9946` |
| 🧭 | `compass` | `haohanyang/compass-web:0.5.2` (no oficial) | http://127.0.0.1:8080 |
| 🐘 | `postgres` | `postgres:18.7` | `127.0.0.1:5432` |
| 🧮 | `embeddings` | `ghcr.io/ggml-org/llama.cpp:server-b13151` | http://127.0.0.1:8082 |
| 🔐 | `mongo-secrets` | igual que `mongod`; se ejecuta una vez | — |

**MongoDB**, con mongosh o desde una aplicación en Windows:

```text
mongodb://admin:<contraseña>@127.0.0.1:27017/?authSource=admin&directConnection=true
```

Usa `directConnection=true`: el miembro del replica set se anuncia como `mongod:27017`, un
nombre que solo existe dentro de la red de Docker.

**PostgreSQL:**

```text
postgresql://wellmart:<contraseña>@127.0.0.1:5432/wellmart
```

La base, el usuario y la contraseña salen de `POSTGRES_DB`, `POSTGRES_USER` y
`POSTGRES_PASSWORD` en `.env`. Solo se usan la primera vez que arranca con la carpeta
`postgres-data` vacía: cambiarlos después no modifica la base existente.

### 🧮 Embeddings en local

El servicio `embeddings` calcula los vectores en tu equipo con **`voyage-4-nano`**, el modelo
de pesos abiertos de Voyage AI (licencia Apache 2.0). No necesita llave de API.

1. Levanta el servicio. La primera vez descarga el modelo, de 374 MB, a `./embeddings-data`:

   ```powershell
   docker compose up -d --wait embeddings
   ```

2. Pide un vector:

   ```powershell
   curl.exe -s http://127.0.0.1:8082/v1/embeddings -H "Content-Type: application/json" -d '{\"input\": [\"Represent the query for retrieving supporting documents: plazo de devolucion\"]}'
   ```

Tres cosas que la aplicación debe hacer al usarlo:

1. ✂️ **Recortar a 1024.** El servidor entrega 2048 dimensiones. Se toman las primeras 1024 y
   se vuelve a normalizar el vector, como indica la ficha del modelo.
2. 🏷️ **Agregar el prefijo.** Una pregunta empieza con
   `Represent the query for retrieving supporting documents: ` y un documento, con
   `Represent the document for retrieval: `.
3. 🔤 **Normalizar el texto a Unicode NFC** antes de enviarlo.

Los vectores de la serie 4 de Voyage comparten el mismo espacio, así que se puede desarrollar
con `voyage-4-nano` y usar `voyage-4-large` por API en la demo sin cambiar los índices.

> [!NOTE]
> En una prueba con las 85 FAQs y las 215 secciones vigentes, y diez preguntas escritas con
> otras palabras que las del corpus, el documento esperado quedó primero en 9 y entre los
> tres primeros en las 10. En CPU tardó unos 200 ms por documento y 40 ms por pregunta.

## 🛒 Datos de pedidos en PostgreSQL

<p align="center">
  <img src="docs/img/modelo-postgresql.png" alt="Diagrama del modelo relacional de pedidos" width="85%">
</p>

El esquema `retail` tiene 11 tablas: países, tiendas, catálogo, precios por país, clientes,
direcciones, pedidos, líneas, pagos y devoluciones. Los datos son sintéticos:

- 🎯 **35 pedidos curados** (`WM-0001` a `WM-0035`), que son los casos de demostración.
- 📈 **Un volumen determinista** hasta llegar a 200 clientes y 1,000 pedidos en 7 países.
- 🔒 **Un rol de solo lectura**, `wellmart_copilot`, que solo puede leer vistas.

Para cargarlos, con los valores de `.env.example`:

1. Copia los scripts al contenedor:

   ```powershell
   docker compose cp data-models/postgresql-model postgres:/tmp/modelo
   ```

2. Crea el esquema:

   ```powershell
   docker compose exec postgres psql -U wellmart -d wellmart -f /tmp/modelo/01-esquema.sql
   ```

3. Carga los catálogos y los pedidos curados:

   ```powershell
   docker compose exec postgres psql -U wellmart -d wellmart -f /tmp/modelo/02-datos-sinteticos.sql
   ```

4. Genera el volumen:

   ```powershell
   docker compose exec postgres psql -U wellmart -d wellmart -f /tmp/modelo/02b-datos-volumen.sql
   ```

5. Crea el rol de solo lectura, con una contraseña tuya:

   ```powershell
   docker compose exec postgres psql -U wellmart -d wellmart -v copilot_password="<contraseña>" -f /tmp/modelo/03-rol-solo-lectura.sql
   ```

6. Verifica los datos. Las 36 reglas deben dar `0`:

   ```powershell
   docker compose exec postgres psql -U wellmart -d wellmart -f /tmp/modelo/05-verificar-datos.sql
   ```

> [!CAUTION]
> `01-esquema.sql` borra el esquema `retail` y lo vuelve a crear. Después de ejecutarlo hay
> que repetir los pasos 3 a 5.

> [!IMPORTANT]
> Las fechas de los pedidos son relativas al día de carga: un pedido "enviado hace 2 días"
> envejece con el calendario. Repite los pasos 3 y 4 el día de la demo.

## 🥬 Modelo de datos en MongoDB

La base `wellmart` tiene cinco colecciones. Dos guardan la **base de conocimiento** y tres, la
**memoria** del copiloto.

| | Colección | Un documento es | Para qué |
|:-:|---|---|---|
| ❓ | `faq` | Una pregunta frecuente | Responder dudas habituales |
| 📜 | `policy` | Una sección de una política | Respaldar cada respuesta con su regla |
| 💬 | `session` | Una conversación | Recordar la conversación en curso |
| 🧾 | `session_event` | Un mensaje, respuesta o resultado de herramienta | La bitácora de la conversación |
| 🧠 | `customer_memory` | Algo que se recuerda de un cliente | Conservar datos útiles entre conversaciones |

### 📚 Base de conocimiento

<p align="center">
  <img src="docs/img/modelo-mongodb.png" alt="Diagrama de las colecciones faq y policy" width="75%">
</p>

Cada documento guarda su texto en `content`, sus metadatos en `metadata` y un vector de 1024
dimensiones calculado con `voyage-4-large`. El operador elige entre tres tipos de búsqueda:

1. 🔤 **Texto**, con `$search` y un analizador en español: encuentra palabras y códigos exactos.
2. 🧭 **Semántica**, con `$vectorSearch`: encuentra por significado, aunque cambien las palabras.
3. 🔀 **Híbrida**, con `$rankFusion`: combina las dos. Es la opción por omisión.

Las tres dejan fuera los documentos no vigentes. El detalle está en
[MODELO-DATOS-MONGODB.md](data-models/mongodb-model/MODELO-DATOS-MONGODB.md).

### 🧠 Memoria

<p align="center">
  <img src="docs/img/modelo-memoria.png" alt="Diagrama de las colecciones de memoria" width="75%">
</p>

1. 💬 **Conversación en curso.** `session_event` es una bitácora a la que solo se agregan
   eventos. Caduca sola 30 días después del último mensaje.
2. 🧠 **Memoria del cliente.** El copiloto propone qué recordar y **el operador lo aprueba**.
   Se recupera por significado, filtrando siempre por el cliente, y caduca a los 12 meses sin
   uso.
3. 🔒 **Privacidad.** No se guardan datos de salud, de pago ni de contacto, y todo lo de un
   cliente se puede borrar cuando lo pida.

El detalle está en
[MODELO-MEMORIA-MONGODB.md](data-models/mongodb-model/MODELO-MEMORIA-MONGODB.md).

### ▶️ Crear las colecciones y probarlas

Con `mongod` y `mongot` levantados:

1. Copia los scripts al contenedor:

   ```powershell
   docker compose cp data-models/mongodb-model mongod:/tmp/modelo-mongo
   ```

2. Crea las colecciones y los índices de la base de conocimiento:

   ```powershell
   docker compose exec mongod sh -c 'cd /tmp/modelo-mongo && mongosh --quiet -u $MONGO_ROOT_USERNAME -p $MONGO_ROOT_PASSWORD --authenticationDatabase admin 01-colecciones-e-indices.js'
   ```

3. Crea las de la memoria:

   ```powershell
   docker compose exec mongod sh -c 'cd /tmp/modelo-mongo && mongosh --quiet -u $MONGO_ROOT_USERNAME -p $MONGO_ROOT_PASSWORD --authenticationDatabase admin 04-memoria-colecciones-e-indices.js'
   ```

4. Prueba la base de conocimiento. Deben pasar las 25 comprobaciones:

   ```powershell
   docker compose exec mongod sh -c 'cd /tmp/modelo-mongo && mongosh --quiet -u $MONGO_ROOT_USERNAME -p $MONGO_ROOT_PASSWORD --authenticationDatabase admin 03-prueba-indices.js'
   ```

5. Prueba la memoria. Deben pasar las 28 comprobaciones; tarda cerca de un minuto:

   ```powershell
   docker compose exec mongod sh -c 'cd /tmp/modelo-mongo && mongosh --quiet -u $MONGO_ROOT_USERNAME -p $MONGO_ROOT_PASSWORD --authenticationDatabase admin 06-prueba-memoria.js'
   ```

> [!TIP]
> Las dos pruebas trabajan en una base desechable, `wellmart_prueba`, y la borran al terminar.
> No tocan la base `wellmart`.

Las colecciones quedan creadas y vacías: la carga de los PDF todavía no existe.

## 📚 Corpus de políticas y FAQs

Todo el contenido es sintético y propio de Wellmart. Sale de una sola
[hoja de hechos](knowledge-base/hechos-wellmart.md), que también respetan los datos de
PostgreSQL: tarifas de envío, umbrales, plazos y promociones coinciden en los dos lados.

| | Documentos | Cantidad | Ubicación |
|:-:|---|---|---|
| 📜 | Políticas | 55 PDF: 52 vigentes y 3 de prueba (sustituida, en revisión y vencida) | [`src/main/resources/policies/`](src/main/resources/policies/) |
| ❓ | Preguntas frecuentes | 5 PDF con 87 preguntas | [`src/main/resources/faqs/`](src/main/resources/faqs/) |
| 🧾 | Textos fuente | 60 archivos de texto editables | [`knowledge-base/fuentes/`](knowledge-base/fuentes/) |

Cada política lleva un encabezado con 23 metadatos y secciones numeradas; cada FAQ es un
bloque con una sola intención y la política que la respalda. La aplicación cargará cada
sección y cada FAQ como un fragmento independiente.

Para cambiar el corpus se edita el texto fuente, nunca el PDF. Con Java 25 y Python 3.13:

1. Edita el archivo en `knowledge-base/fuentes/`.
2. Regenera los PDF:

   ```powershell
   python knowledge-base\generar_pdfs.py
   ```

3. Verifica el corpus completo:

   ```powershell
   python knowledge-base\verificar_corpus.py
   ```

La primera ejecución descarga Apache PDFBox 3.0.4 de Maven Central a
`knowledge-base/.tools/`, que no se versiona.

## 🎨 Imagen de marca

<p align="center">
  <img src="docs/img/paleta.svg" alt="Paleta de Wellmart ROC: verde hoja, salvia, terracota y neutros cálidos" width="100%">
</p>

La interfaz sigue [BRANDING.md](branding/BRANDING.md): una identidad cálida y botánica, solo
en modo claro, con CSS propio y 175 variables listas para usar.

1. 🟢 **Verde hoja** para la identidad y la acción principal de cada pantalla.
2. 🫒 **Salvia** para organizar la información y las fuentes citadas.
3. 🟤 **Terracota** como acento, en dosis pequeñas.
4. 🏷️ Cada estado de pedido, pago o devolución se muestra con **color, icono y texto**.
5. ♿ Todas las combinaciones de color cumplen **WCAG 2.2 AA**.

## ☕ Aplicación wellmart-rag

Proyecto Maven en la raíz: `cloud.bigfito:wellmart-rag`, paquete base `cloud.bigfito.rag`.
Por ahora es solo el esqueleto.

```powershell
.\mvnw.cmd verify            # compila y ejecuta las pruebas
.\mvnw.cmd spring-boot:run   # arranca en http://127.0.0.1:8081
```

- 🔢 Usa el puerto **8081** porque Compass Web ocupa el 8080.
- 🔑 Lee las variables del `.env` de esta carpeta: `MONGODB_URI`, `POSTGRES_*`,
  `ANTHROPIC_API_KEY` y `VOYAGE_API_KEY`.
- 🧭 El vector store de MongoDB está desactivado (`spring.ai.vectorstore.type: none` en
  `application.yml`) hasta que exista el modelo de embeddings de Voyage AI.
- 📝 Escribe el log en consola y en `target/logs/wellmart-rag.log`, con rotación a los 10 MB
  y 7 archivos de historial. `mvnw clean` borra ese archivo.
- 🔬 El paquete `cloud.bigfito.rag` está en DEBUG. También registra el SQL que va a
  PostgreSQL y las consultas de MongoTemplate; esos niveles son para desarrollo, porque
  incluyen el contenido de las consultas.

## 🔎 Probar MongoDB Search

Desde mongosh o desde el shell de Compass Web:

```js
use demo
db.movies.insertOne({ title: "Finding Nemo", plot: "A clownfish searches the ocean" })
db.movies.createSearchIndex("default", { mappings: { dynamic: true } })
// espera a que getSearchIndexes() marque queryable: true
db.movies.aggregate([{ $search: { text: { query: "ocean", path: "plot" } } }])
```

## 📋 Estado del proyecto

$\color{#4B7D5C}{\textsf{Listo}}$ ·
$\color{#C26337}{\textsf{En curso}}$ ·
$\color{#7B6F60}{\textsf{Pendiente}}$

| | Entregable | Estado |
|:-:|---|---|
| 🟢 | Entorno local con Docker Compose | $\color{#4B7D5C}{\textsf{Listo}}$ |
| 🟢 | Requerimientos funcionales RF-01 a RF-27 | $\color{#4B7D5C}{\textsf{Listo}}$ |
| 🟢 | Diagrama de arquitectura | $\color{#4B7D5C}{\textsf{Listo}}$ |
| 🟢 | Modelo relacional y datos de PostgreSQL | $\color{#4B7D5C}{\textsf{Listo}}$ |
| 🟢 | Modelo de datos de MongoDB: base de conocimiento y memoria | $\color{#4B7D5C}{\textsf{Listo}}$ |
| 🟢 | Corpus de políticas y FAQs | $\color{#4B7D5C}{\textsf{Listo}}$ |
| 🟢 | Guía de imagen corporativa | $\color{#4B7D5C}{\textsf{Listo}}$ |
| 🟠 | Aplicación wellmart-rag: solo el esqueleto | $\color{#C26337}{\textsf{En curso}}$ |
| ⚪ | Carga del corpus y los tres tipos de búsqueda | $\color{#7B6F60}{\textsf{Pendiente}}$ |
| ⚪ | Reglas del agente y memoria de la conversación | $\color{#7B6F60}{\textsf{Pendiente}}$ |
| ⚪ | Interfaz del operador | $\color{#7B6F60}{\textsf{Pendiente}}$ |
| ⚪ | Despliegue de la demo en MongoDB Atlas | $\color{#7B6F60}{\textsf{Pendiente}}$ |

## ⚠️ Notas y limitaciones

> [!WARNING]
> Este entorno es solo para desarrollo local. No hay TLS entre `mongod` y `mongot`, y los
> puertos se publican solo en `127.0.0.1`. El gRPC de mongot (27028) no se publica.

1. **MongoDB Search requiere el servidor 8.3 o posterior.** La tabla oficial de
   compatibilidad solo certifica 8.3 de forma explícita. Esta combinación (9.0.8 con mongot
   1.79.1) se probó en local con `$search` y `$vectorSearch`.
2. **Compass Web no es oficial.** Es un port comunitario de Compass que funciona en el
   navegador. Permite explorar datos, hacer agregaciones y usar el shell. La sección "Search
   and Vector Search" de la pestaña Indexes no funciona, porque está pensada para Atlas:
   gestiona los índices de búsqueda desde el shell (botón *Open MongoDB shell*). Compass
   Desktop oficial se conecta con la cadena de arriba y sí incluye esa interfaz.
3. **Contraseñas en la URI.** Las contraseñas se insertan tal cual en la URI de Compass Web.
   Evita los caracteres `@ : / ? # %`.
4. **Datos de MongoDB en carpetas del proyecto.** `./mongo-data` guarda la base y
   `./mongot-data`, los índices de Search. Para borrar los datos, detén los servicios y
   vacía las dos carpetas. Si vacías solo `mongo-data`, los índices de `mongot-data`
   apuntarían a colecciones que ya no existen.
5. **Datos de PostgreSQL en `./postgres-data`.** Desde la versión 18 la imagen usa
   `/var/lib/postgresql/<versión>/docker`, así que el compose monta `/var/lib/postgresql` y
   no `/var/lib/postgresql/data`.
6. **Secretos de MongoDB en un volumen.** El keyfile y la contraseña de mongot viven en el
   volumen `mongo-secrets`, porque necesitan permisos 400 que una carpeta de Windows no
   conserva. `docker compose down -v` lo borra, y el siguiente `up` genera un keyfile nuevo
   sin afectar los datos.
