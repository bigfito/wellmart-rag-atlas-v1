# MongoDB data model — Wellmart ROC operators

**English** · [Español (México)](MODELO-OPERADORES-MONGODB.es.md)

The `wellmart` database has one collection for operators who sign in (RF-29 and RF-38). Its name is configurable through `wellmart.acceso.coleccion` (environment variable `WELLMART_COLECCION_OPERADORES`) and defaults to `usuario` (lowercase), unified across the base configuration, the `local` profile (Community lab, `application-local.yml`), the `atlas` profile (`application-atlas.yml`), the `seed` profile, and the migration toolchain (the historical name was `USUARIO`). MongoDB collection names are case-sensitive, so the collection, the roles, and the data must use the same name.

See [MODELO-DATOS-MONGODB.md](MODELO-DATOS-MONGODB.md) for the knowledge base and [MODELO-MEMORIA-MONGODB.md](MODELO-MEMORIA-MONGODB.md) for memory.

These are **application users**. The `wellmart_app` account and other **MongoDB users** are created separately by [07-usuarios-y-roles.js](07-usuarios-y-roles.js).

## The `usuario` collection

One document per operator.

| Field | Type | Required | Notes |
|---|---|:-:|---|
| `_id` | ObjectId | yes | |
| `username` | string | yes | Unique username the operator uses to sign in. Must be 3 to 64 characters long and start with a letter or digit. Allowed characters are lowercase unaccented letters, digits, periods, hyphens, and underscores |
| `passwordHash` | string | yes | BCrypt hash with a cost factor of 12, without the `{bcrypt}` prefix. Never store the password itself |
| `displayName` | string | yes | Name displayed on screen |

```json
{
  "_id": "… ObjectId …",
  "username": "ana.operadora",
  "passwordHash": "… hash BCrypt de 60 caracteres …",
  "displayName": "Ana Operadora"
}
```

The document has a **closed schema**. The validator rejects all other fields, including `password` and the `_class` field that Spring Data adds by default.

## Relationship to memory

The `username` identifies the owner of each conversation and the operator who approved each memory.

| Field | Collection |
|---|---|
| `metadata.principal_name` | `session` |
| `metadata.approved_by` | `customer_memory` |

See [modelo-memoria.html](modelo-memoria.html) (Spanish) for a diagram of all four collections.

Before looking up the operator, the application converts the input to lowercase and trims leading and trailing spaces. MongoDB does not enforce this relationship. If an operator is deleted, their conversations remain until they expire.

## Index

| Collection | Index | Purpose |
|---|---|---|
| `usuario` | `usuario_username` (unique) on `username` | Look up the operator at sign-in and prevent duplicate usernames |

## Who can do what

| MongoDB user | Permissions on the operator collection | Purpose |
|---|---|---|
| `wellmart_app` | Read | Verify the password at sign-in |
| `wellmart_alta` | Read, insert, and update | Provision operators (`seed` profile) |
| Administrator | Full access | Create the collection and delete operators |

The application normally has read-only access to the operator collection (`usuario` by default across the base configuration, local lab, and Atlas). Operator provisioning runs in a separate process as `wellmart_alta`. On Atlas, use `atlas,seed` with `MONGODB_ATLAS_ALTA_URI`. On Community, use `local,seed` with `MONGODB_ALTA_URI`. Never pass the Atlas provisioning credential to the regular application process. See [configuration by profile](../../migration/8G-CONFIGURACION.md#runtime-profiles).

## Scripts

Script `09` drops and recreates the test database. Confirm that `WELLMART_PRUEBA_DB` points to a dedicated, disposable database (default `wellmart_prueba`) and use `wellmart_pruebas`.

| File | Description |
|---|---|
| [08-operadores-coleccion-e-indices.js](08-operadores-coleccion-e-indices.js) | Creates the collection, validator, and index. You can rerun it without deleting documents. It does not provision any operators |
| [07-usuarios-y-roles.js](07-usuarios-y-roles.js) | Grants `wellmart_app` read access to the operator collection and creates `wellmart_alta` |
| [09-prueba-operadores.js](09-prueba-operadores.js) | Tests the collection in the disposable `wellmart_prueba` database, then drops the database |

Scripts `07`, `08`, and `09` take the collection name from `WELLMART_COLECCION_OPERADORES` (default `usuario`, unified across Community, Atlas, `seed`, and the migration toolchain). On Atlas, run `08` directly (or with `WELLMART_COLECCION_OPERADORES=usuario`); Atlas roles are created in the console or with Atlas CLI, not with `07` (see [MIGRATION-TO-ATLAS.md, section 3.4](../../migration/MIGRATION-TO-ATLAS.md#34-security-least-privilege-roles-and-users-in-atlas-07-usuarios-y-rolesjs)). The index keeps the name `usuario_username` with any collection name. Smoke test `09` reads the same variable: run it with the same value as `08` (default `usuario`) in the disposable database.

```text
# Local lab (Community) and Atlas: default collection "usuario"
mongosh "<uri de administrador>" 08-operadores-coleccion-e-indices.js
mongosh "<uri>" 09-prueba-operadores.js

# Optional override (e.g., historical name USUARIO)
WELLMART_COLECCION_OPERADORES=USUARIO mongosh "<uri de administrador>" 08-operadores-coleccion-e-indices.js
WELLMART_COLECCION_OPERADORES=USUARIO mongosh "<uri>" 09-prueba-operadores.js
```

## Scope of verification

The initial checks below ran on MongoDB Community 9.0.8 in a separate, empty container when the historical collection name was `USUARIO`. They do not describe an Atlas installation, where the collection is `usuario`.

- `08` runs twice without errors and preserves existing operators.
- `09` passes all 20 checks as `wellmart_pruebas`.
- `wellmart_app` can read `USUARIO` but cannot insert, update, or delete documents.
- `wellmart_alta` can read, insert, and update documents. It cannot delete documents or read other collections.

During initial setup, `08` and `07` left `USUARIO` empty. Its contents depend on the operators provisioned later. Script `09` validates the hash format using mock data. [OperadoresYAltaTests](../../src/test/java/cloud/bigfito/rag/service/acceso/OperadoresYAltaTests.java) separately verifies BCrypt encoding with passwords generated during the test.

## Subsequent implementation

- Operator provisioning (RF-38) and sign-in (RF-29) are implemented and closed. See `AltaOperadoresService` and `SeguridadConfig`.
