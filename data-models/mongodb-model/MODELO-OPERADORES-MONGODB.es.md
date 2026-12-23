# Modelo de datos de MongoDB — operadores de Wellmart ROC

[English](MODELO-OPERADORES-MONGODB.md) · **Español (México)**

En la base `wellmart`, una colección contiene a los operadores que inician sesión (RF-29 y
RF-38). Su nombre es configurable mediante `wellmart.acceso.coleccion` (variable de entorno
`WELLMART_COLECCION_OPERADORES`): el valor por omisión `USUARIO` se conserva para la
configuración base, el perfil `seed` y la toolchain de migración. El perfil `local`
(laboratorio Community) lo fija en `usuario` (minúscula) en `application-local.yml`, y el
perfil `atlas` lo fija en `usuario` en `application-atlas.yml`.
MongoDB distingue mayúsculas en los nombres de colección: la colección, los roles y los datos
deben usar el nombre que corresponde al perfil. Este documento usa `USUARIO` como nombre de
referencia; el laboratorio local y Atlas usan `usuario`.

La base de conocimiento está en [MODELO-DATOS-MONGODB.md](MODELO-DATOS-MONGODB.es.md) y la
memoria, en [MODELO-MEMORIA-MONGODB.md](MODELO-MEMORIA-MONGODB.es.md).

Son los usuarios **de la aplicación**. Los usuarios **de MongoDB** (`wellmart_app` y los
demás) no están aquí: los crea [07-usuarios-y-roles.js](07-usuarios-y-roles.js).

## Colección `USUARIO`

Un documento por operador.

| Campo | Tipo | Oblig. | Notas |
|---|---|:-:|---|
| `_id` | ObjectId | sí | |
| `username` | texto | sí | Nombre de usuario único con el que el operador inicia sesión. De 3 a 64 caracteres: letras sin acento en minúsculas, números, punto, guion y guion bajo. Empieza con letra o número |
| `passwordHash` | texto | sí | Hash BCrypt con factor de costo 12, sin el prefijo `{bcrypt}`. Nunca la contraseña |
| `displayName` | texto | sí | Nombre que se muestra en pantalla |

```json
{
  "_id": "… ObjectId …",
  "username": "ana.operadora",
  "passwordHash": "… hash BCrypt de 60 caracteres …",
  "displayName": "Ana Operadora"
}
```

El documento es **cerrado**: el validador rechaza cualquier otro campo. Eso incluye un campo
`password` y el campo `_class` que Spring Data agrega de forma predeterminada.

## Relación con la memoria

El campo `username` identifica al responsable de cada conversación y a quien aprueba cada memoria.

| Campo | Colección |
|---|---|
| `metadata.principal_name` | `session` |
| `metadata.approved_by` | `customer_memory` |

El diagrama con las cuatro colecciones es [modelo-memoria.html](modelo-memoria.html).

La aplicación convierte lo que escribe el operador a minúsculas y le quita los espacios de
los extremos antes de buscarlo. MongoDB no comprueba esta relación: si se borra un operador,
sus conversaciones siguen hasta que caducan.

## Índice

| Colección | Índice | Para qué |
|---|---|---|
| `USUARIO` | `usuario_username`: `username`, único | Buscar al operador al iniciar sesión y evitar nombres de usuario duplicados |

## Quién puede hacer qué

| Usuario de MongoDB | En la colección de operadores puede | Para qué |
|---|---|---|
| `wellmart_app` | Leer | Verificar la contraseña al iniciar sesión |
| `wellmart_alta` | Leer, agregar y modificar | El alta de operadores (perfil `seed`) |
| Un administrador | Todo | Crear la colección y borrar operadores |

La aplicación habitual solo lee la colección de operadores (`usuario` en el laboratorio local y en Atlas; el valor por omisión de la base sigue siendo `USUARIO`). El alta utiliza `wellmart_alta` en un proceso separado. En Atlas se combina `atlas,seed` con `MONGODB_ATLAS_ALTA_URI`. En Community se usa `local,seed` con `MONGODB_ALTA_URI`. Nunca suministres la credencial de alta de Atlas al proceso habitual. Consulta la [configuración por perfil](../../migration/8G-CONFIGURACION.es.md#perfiles-de-ejecución).

## Scripts

El script `09` elimina y recrea la base de prueba. Confirma que `WELLMART_PRUEBA_DB`
designa una base desechable y exclusiva (`wellmart_prueba` de forma predeterminada) y usa `wellmart_pruebas`.

| Archivo | Qué hace |
|---|---|
| [08-operadores-coleccion-e-indices.js](08-operadores-coleccion-e-indices.js) | Crea la colección con su validador y su índice. Se puede repetir: no borra documentos. No registra operadores |
| [07-usuarios-y-roles.js](07-usuarios-y-roles.js) | Da a `wellmart_app` la lectura de la colección de operadores y crea `wellmart_alta` |
| [09-prueba-operadores.js](09-prueba-operadores.js) | Prueba la colección en la base desechable `wellmart_prueba` y la borra |

Los scripts `07`, `08` y `09` toman el nombre de la colección de `WELLMART_COLECCION_OPERADORES`
(por omisión `USUARIO`, que se conserva para la configuración base, el seed y la toolchain de
migración). El laboratorio local (Community) lee `usuario`: constrúyelo y pruébalo con
`WELLMART_COLECCION_OPERADORES=usuario`. En Atlas, donde la aplicación también lee `usuario`,
ejecuta `08` con ese nombre; los roles de Atlas se crean en la consola o con Atlas CLI, no con
`07` (ver [MIGRATION-TO-ATLAS.es.md, sección 3.4](../../migration/MIGRATION-TO-ATLAS.es.md#34-seguridad-roles-de-privilegios-mínimos-y-usuarios-en-atlas-07-usuarios-y-rolesjs)).
El índice conserva el nombre `usuario_username` con cualquiera de los dos nombres de colección.
La prueba de humo `09` lee la misma variable: ejecútala con el mismo valor que `08` (por
omisión `USUARIO`, o `usuario` en el laboratorio local) en la base desechable.

```text
# Laboratorio local (Community): la aplicación lee "usuario" (application-local.yml)
WELLMART_COLECCION_OPERADORES=usuario mongosh "<uri de administrador>" 08-operadores-coleccion-e-indices.js
WELLMART_COLECCION_OPERADORES=usuario mongosh "<uri>" 09-prueba-operadores.js

# USUARIO por omisión (configuración base, seed, toolchain de migración)
mongosh "<uri de administrador>" 08-operadores-coleccion-e-indices.js
mongosh "<uri>" 09-prueba-operadores.js

# Atlas: la aplicación lee "usuario" (application-atlas.yml)
WELLMART_COLECCION_OPERADORES=usuario mongosh "<uri de administrador>" 08-operadores-coleccion-e-indices.js
```

## Qué está comprobado y qué no

Comprobado en MongoDB Community 9.0.8, en un contenedor aparte y vacío, con el nombre de
colección por omisión `USUARIO`. No describe una instalación de Atlas, donde la colección es
`usuario`:

- `08` se ejecuta dos veces sin error y no borra operadores.
- `09` pasa sus 20 comprobaciones con el usuario `wellmart_pruebas`.
- `wellmart_app` lee `USUARIO`, pero no puede agregar, modificar ni borrar.
- `wellmart_alta` lee, agrega y modifica. No puede borrar ni leer otras colecciones.

En la instalación inicial, `08` y `07` dejaron `USUARIO` vacía. El contenido depende de las
altas posteriores. El script `09` valida la forma de los hashes con datos simulados.
[OperadoresYAltaTests](../../src/test/java/cloud/bigfito/rag/service/acceso/OperadoresYAltaTests.java)
comprueba por separado la codificación BCrypt con contraseñas generadas durante la prueba.

## Construido después

- El alta de operadores (RF-38) y el inicio de sesión (RF-29) ya están programados y cerrados: `AltaOperadoresService` y `SeguridadConfig`.
