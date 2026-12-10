# MongoDB Community 9.0 + MongoDB Search + Compass Web

| Servicio | Imagen | Acceso desde el host |
|---|---|---|
| `mongod` | `mongodb/mongodb-community-server:9.0.8-ubi9` | `127.0.0.1:27017` |
| `mongot` (Search) | `mongodb/mongodb-community-search:1.79.1` | métricas en `127.0.0.1:9946` |
| `compass` | `haohanyang/compass-web:0.5.2` (no oficial) | http://127.0.0.1:8080 |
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
- El keyfile y la password de mongot viven en el volumen `mongo-secrets`, porque
  necesitan permisos 400 que una carpeta de Windows no conserva. `docker compose down -v`
  lo borra, y el siguiente `up` genera un keyfile nuevo sin afectar los datos.
- Si vacías `mongo-data` pero no `mongot-data`, vacía también `mongot-data`: sus índices
  apuntarían a colecciones que ya no existen.
