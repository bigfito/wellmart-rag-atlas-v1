# MongoDB Community 9.0 + MongoDB Search + Compass Web + PostgreSQL 18

| Servicio | Imagen | Acceso desde el host |
|---|---|---|
| `mongod` | `mongodb/mongodb-community-server:9.0.8-ubi9` | `127.0.0.1:27017` |
| `mongot` (Search) | `mongodb/mongodb-community-search:1.79.1` | métricas en `127.0.0.1:9946` |
| `compass` | `haohanyang/compass-web:0.5.2` (no oficial) | http://127.0.0.1:8080 |
| `postgres` | `postgres:18.7` | `127.0.0.1:5432` |
| `mongo-secrets` | igual que `mongod` (se ejecuta una vez) | — |

## Arranque

```powershell
Copy-Item .env.example .env   # luego cambia las passwords en .env
docker compose up -d --wait
```

El primer arranque inicia el replica set `rs0` y crea el usuario root y `mongotUser`
(rol `searchCoordinator`). Si defines `MONGO_ADMIN_USERNAME` y `MONGO_ADMIN_PASSWORD`,
también crea ese administrador con `root` + `searchCoordinator`. Solo lo crea si no
existe: cambiar su password en `.env` no la actualiza en la base. Esto lo hace el healthcheck de `mongod` con
[scripts/mongod-init.js](scripts/mongod-init.js) y es idempotente.

## Conexión con mongosh o una app desde Windows

```
mongodb://admin:<password>@127.0.0.1:27017/?authSource=admin&directConnection=true
```

Usa `directConnection=true`: el miembro del replica set se anuncia como `mongod:27017`,
un nombre que solo existe dentro de la red de Docker.

## Conexión a PostgreSQL

```
postgresql://wellmart:<password>@127.0.0.1:5432/wellmart
```

La base, el usuario y la password salen de `POSTGRES_DB`, `POSTGRES_USER` y
`POSTGRES_PASSWORD` en `.env`. Solo se usan la primera vez que arranca con la carpeta
`postgres-data` vacía: cambiarlos después en `.env` no modifica la base existente.

## Aplicación wellmart-rag

Proyecto Maven en la raíz: `cloud.bigfito:wellmart-rag`, paquete base `cloud.bigfito.rag`,
con Java 25, Spring Boot 4.2.0 y Spring AI 2.1.0. Por ahora es solo el esqueleto.

```powershell
.\mvnw.cmd verify            # compila y ejecuta las pruebas
.\mvnw.cmd spring-boot:run   # arranca en http://127.0.0.1:8081
```

- Maven Wrapper fija Maven 3.10.3; no hace falta tenerlo instalado.
- Usa el puerto 8081 porque Compass Web ocupa el 8080.
- Lee las variables del `.env` de esta carpeta: `MONGODB_URI`, `POSTGRES_*`,
  `ANTHROPIC_API_KEY` y `VOYAGE_API_KEY`.
- El vector store de MongoDB está desactivado (`spring.ai.vectorstore.type: none` en
  `application.yml`) hasta que exista el modelo de embeddings de Voyage AI.
- **Logging:** escribe en consola y en `target/logs/wellmart-rag.log`, con rotación a los
  10 MB y 7 archivos de historial. `mvnw clean` borra ese archivo. El paquete `cloud.bigfito.rag` está en DEBUG. También
  registra el SQL que va a PostgreSQL y las consultas de MongoTemplate; esos niveles
  son para desarrollo, porque incluyen el contenido de las consultas.

## Probar Search

```js
use demo
db.movies.insertOne({ title: "Finding Nemo", plot: "A clownfish searches the ocean" })
db.movies.createSearchIndex("default", { mappings: { dynamic: true } })
// espera a que getSearchIndexes() marque queryable: true
db.movies.aggregate([{ $search: { text: { query: "ocean", path: "plot" } } }])
```

## Notas y limitaciones

- **MongoDB Search requiere el servidor 8.3 o posterior.** La tabla oficial de
  compatibilidad solo certifica 8.3 de forma explícita. Esta combinación (9.0.8 + 1.79.1)
  se probó en local con `$search` y `$vectorSearch`.
- **Compass Web no es oficial.** Es un port comunitario de Compass que funciona en el navegador.
  Permite explorar datos, hacer agregaciones y usar el shell. La sección
  "Search and Vector Search" de la pestaña Indexes no funciona porque está pensada para
  Atlas. Gestiona los índices de búsqueda desde el shell (botón *Open MongoDB shell*).
  Compass Desktop oficial se conecta con la cadena de arriba y sí incluye esa interfaz.
- Solo para desarrollo local: no hay TLS entre `mongod` y `mongot`, y los puertos
  se publican solo en `127.0.0.1`. El gRPC de mongot (27028) no se publica.
- Las passwords se insertan tal cual en la URI de Compass Web. Evita `@ : / ? # %`.
- **Datos en carpetas del proyecto:** `./mongo-data` (base de datos) y `./mongot-data`
  (índices de Search). Los archivos de Windows son más lentos que un volumen de Docker:
  el primer arranque de mongod tarda unos 40 s y un `up` completo, cerca de 1.5 min.
  Para borrar los datos, detén el stack y vacía esas dos carpetas.
- **PostgreSQL guarda sus datos en `./postgres-data`.** Desde la versión 18 la imagen
  usa `/var/lib/postgresql/<versión>/docker`, así que el compose monta
  `/var/lib/postgresql` y no `/var/lib/postgresql/data`.
- El keyfile y la password de mongot viven en el volumen `mongo-secrets`, porque
  necesitan permisos 400 que una carpeta de Windows no conserva. `docker compose down -v`
  lo borra, y el siguiente `up` genera un keyfile nuevo sin afectar los datos.
- Si vacías `mongo-data` pero no `mongot-data`, vacía también `mongot-data`: sus índices
  apuntarían a colecciones que ya no existen.
