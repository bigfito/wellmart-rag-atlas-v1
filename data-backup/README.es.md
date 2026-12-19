# Wellmart ROC · Snapshots de bases de datos (`data-backup/`)

[English](README.md) · **Español (México)**

Este directorio guarda snapshots verificados y portables de **PostgreSQL 18.7** (esquema `retail`) y **MongoDB Community Server 9.0.8** (base `wellmart`) para que cualquier usuario nuevo pueda explorar Wellmart ROC con datos sintéticos listos y comprobados.

> **¿Quieres cargar estos datos en un clúster nuevo de MongoDB Atlas?** Sigue la guía paso a paso para principiantes: [ATLAS-MIGRATION-GUIDE.es.md](ATLAS-MIGRATION-GUIDE.es.md) (cubre `autoEmbed` / `voyage-4`, usuarios y roles requeridos en Atlas, tamaño del clúster, lista de IPs y solución de problemas).

> **Nota de seguridad:** No se incluye ningún archivo `.env`, contraseña de administrador ni volcado de roles del clúster (`pg_dumpall` / `admin` de MongoDB). Los comandos de restauración usan las credenciales definidas en tu propio `.env` local.

## Inventario

| Archivo | Motor / Base | Bytes | SHA-256 | Contenido restaurado (verificado) |
|---|---|---:|---|---|
| `postgresql-snapshot-2022612.dump` | PostgreSQL 18.7 (`wellmart` / `retail`) | `129485` | `d42733ea8573745304bcca8527dbf77874d62530ccfa00eea8cc38c3a90a76f1` | `12` tablas (`5 773` filas), `6` vistas, `9` secuencias, `1` función trigger (`fn_devolucion_no_excede`) |
| `mongodb-snapshot-2022612.archive.gz` | MongoDB Community 9.0.8 (`wellmart`) | `3529036` | `1e423cd3443dff09cbbd5377905a54db2f7b06070a0d0f1c92e38f6fbee89e23` | `6` colecciones (`366` docs: `faq` 87, `policy` 227, `session` 6, `session_event` 32, `customer_memory` 2, `USUARIO` 12), `20` índices ordinarios/TTL, `6/6` validadores JSON Schema |

### Conteo exacto de filas en PostgreSQL (esquema `retail`)

`categoria` (3), `cliente` (200), `control_fechas` (1), `detalle_orden` (2 895), `devolucion` (54), `direccion` (391), `orden` (1 000), `pago` (1 097), `pais` (7), `precio_producto` (105), `producto` (15), `tienda` (5).

---

## Restaurar PostgreSQL 18 (Docker Compose)

1. Inicia `postgres` desde la raíz del repositorio:

   ```powershell
   docker compose up -d --wait postgres
   ```

2. Copia el dump dentro del contenedor y restáuralo (sin sentencias de dueño ni privilegios):

   ```powershell
   docker compose cp data-backup/postgresql-snapshot-2022612.dump postgres:/tmp/postgresql-snapshot-2022612.dump
   docker compose exec -T postgres sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner --no-privileges --exit-on-error /tmp/postgresql-snapshot-2022612.dump && rm -f /tmp/postgresql-snapshot-2022612.dump'
   ```

3. Reaplica el rol de solo lectura del copiloto y los permisos sobre las vistas con tu contraseña elegida (ver [03-rol-solo-lectura.sql](../data-models/postgresql-model/03-rol-solo-lectura.sql)):

   ```powershell
   docker compose cp data-models/postgresql-model/03-rol-solo-lectura.sql postgres:/tmp/03-rol-solo-lectura.sql
   docker compose exec -T postgres sh -c 'psql -X -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v copilot_password="$POSTGRES_COPILOT_PASSWORD" -f /tmp/03-rol-solo-lectura.sql && rm -f /tmp/03-rol-solo-lectura.sql'
   ```

   *(Nota: proporciona `POSTGRES_COPILOT_PASSWORD` en el entorno de la sesión sin guardarla en el repositorio.)*

4. Inicia `fechas` para mantener al día las fechas de los pedidos recientes en `America/Mexico_City`:

   ```powershell
   docker compose up -d --wait fechas
   ```

---

## Restaurar MongoDB Community Server (Docker Compose)

1. Inicia los servicios locales de MongoDB (`mongod`, `mongot` y `embeddings`):

   ```powershell
   docker compose up -d --wait mongod mongot embeddings
   ```

2. Copia el archivo comprimido dentro de `mongod` y restaura la base `wellmart`:

   ```powershell
   docker compose cp data-backup/mongodb-snapshot-2022612.archive.gz mongod:/tmp/mongodb-snapshot-2022612.archive.gz
   docker compose exec -T mongod sh -c 'mongorestore --host=localhost --port=27017 -u "$MONGO_ROOT_USERNAME" -p "$MONGO_ROOT_PASSWORD" --authenticationDatabase=admin --gzip --archive=/tmp/mongodb-snapshot-2022612.archive.gz --drop && rm -f /tmp/mongodb-snapshot-2022612.archive.gz'
   ```

3. Crea o actualiza los usuarios de privilegios mínimos (`wellmart_app`, `wellmart_alta`, `wellmart_pruebas`) con [07-usuarios-y-roles.js](../data-models/mongodb-model/07-usuarios-y-roles.js) pasando sus contraseñas por variables de entorno.

4. Recrea los 7 índices de búsqueda textual y vectorial en `mongot` sobre los documentos restaurados (que ya incluyen sus vectores `voyage-4-nano`):
   - [01-colecciones-e-indices.js](../data-models/mongodb-model/01-colecciones-e-indices.js) (índices de `faq` y `policy`)
   - [04-memoria-colecciones-e-indices.js](../data-models/mongodb-model/04-memoria-colecciones-e-indices.js) (índices de `session` y `customer_memory`)

5. **Opcional — restablecer contraseñas de operadores:** la colección `USUARIO` restaurada contiene 12 cuentas sintéticas de demostración y prueba (`maria.lopez`, `teresa.aguilar`, `raul.ceballos`, `ines.molinari` y 8 cuentas `prueba.it.*`) únicamente con hashes BCrypt. Para asignar tus propias contraseñas locales, ejecuta la aplicación con el perfil `local,seed` según la [guía técnica](../docs/guia-tecnica.es.md).

6. Levanta la aplicación dockerizada en modo `local`:

   ```powershell
   $env:SPRING_PROFILES_ACTIVE='local'; docker compose up -d --wait
   ```
