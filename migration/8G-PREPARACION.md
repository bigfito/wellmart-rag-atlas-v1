# RF-64 · Preparación del traslado a MongoDB Atlas

**14 de diciembre de 2026 · 8G en preparación · Corte pendiente de autorización**

El responsable aprobó el cierre del [ensayo de reversión de 8F](8F-REVERSION.md) y autorizó preparar 8G. La aplicación habitual conserva su perfil y sus conexiones. El M10 se consultó en modo de lectura. Todo el ensayo de escritura se realizó en una réplica local desechable.

La [guía operativa de 8G](8G-OPERACION.md) documenta el segundo ensayo entre réplicas independientes y los controles para el corte futuro. La [aceptación de 8H](8H-VERIFICACION.md) está preparada y pendiente de ejecución.

## Inventario y decisión

| Colección | Origen local | M10 antes y después | Altas en el laboratorio | Resultado en el laboratorio |
|---|---:|---:|---:|---:|
| `faq` | 87 | 87 | 0 | 87 |
| `policy` | 227 | 227 | 0 | 227 |
| `USUARIO` | 12 | 0 | 12 | 12 |
| `session` | 4 | 0 | 4 | 4 |
| `session_event` | 22 | 0 | 22 | 22 |
| `customer_memory` | 1 | 0 | 1 | 1 |
| **Total** | **353** | **314** | **39** | **353** |

El corpus coincidió después de excluir únicamente los vectores manuales de conocimiento del origen local. Los 39 registros operativos son una previsión de esta lectura, sujeta a actividad y caducidad. Al preparar el corte se volverán a calcular las diferencias.

Se mantiene la opción B. Atlas usa `voyage-4` y `autoEmbed` para el contenido de FAQ y políticas. El cálculo de vectores de títulos y memoria, PostgreSQL y la aplicación permanecen en local.

## Trabajo en paralelo y controles

| Responsable | Resultado comprobado |
|---|---|
| Frente 1 · Respaldo | [Archivos BSON cifrados](archivo_cifrado.py) con AES-256-GCM. Las pruebas cubren claves incorrectas, intercambio de procedencia, alteración, truncado y rechazo de sobrescritura. |
| Frente 2 · Configuración | [Pruebas y guía de Spring Boot](8G-CONFIGURACION.md). En el primer ensayo pasaron cinco casos nuevos y 28 del conjunto dirigido. La preparación operativa amplió el conjunto a 33. La cuenta de alta solo corresponde al proceso separado de alta. |
| Frente 3 · Aceptación | [Comparación independiente](aceptacion_traslado.py) por identificador y tipo BSON. Mantiene el orden de las listas y admite diferencias de orden de claves. Comprueba integridad, fechas, relaciones y vectores operativos. |
| Coordinación · Ensayo | [Planificación y transacción](preparacion_traslado.py) en `wellmart_prueba` de una réplica aislada. El código de ensayo rechaza `wellmart`, servidores remotos, el puerto habitual y conexiones sin destino directo. |

```mermaid
flowchart LR
    A[Lectura estable del origen] --> B[Respaldo local cifrado]
    C[Lectura del piloto] --> D[Respaldo del piloto cifrado]
    B --> E[Recuperar y comparar]
    D --> E
    E --> F[Simular altas en réplica desechable]
    F --> G[Verificar seis colecciones]
    H[Comprobar configuración y permisos] --> I[Decisión del responsable]
    G --> I
```

## Alcance del ensayo

1. Se comprobó que el origen local estaba detenido. Se montó su directorio en modo de solo lectura y se inició una copia en memoria, sin red externa, con autenticación. Los tamaños y fechas de modificación del origen se conservaron. Se extrajeron seis flujos BSON con `mongodump` y se validó la vigencia en UTC.
2. Se contaron las seis colecciones en Atlas. Dos lecturas ordenadas del conocimiento por el conector coincidieron. El archivo del piloto contiene los documentos JSON que devuelve el conector, codificados como BSON, más cuatro listas vacías. La comparación por tipos confirmó su equivalencia con el conocimiento local bajo la opción B.
3. Se generaron dos archivos cifrados fuera de Git con claves aleatorias independientes de 32 bytes y contextos `local` y `atlas`. Se recuperaron ambos archivos y se cotejó la representación BSON por identificador. Las claves fueron efímeras. Se eliminaron los archivos al terminar. La prueba verifica el recorrido de archivos externos, sin probar todavía la recuperación desde una custodia permanente.
4. Se cargó el respaldo del piloto en una réplica desechable con almacenamiento en memoria y validadores del proyecto. Se usaron los índices convencionales de las colecciones. Las búsquedas del M10 y la creación de índices de Atlas quedaron fuera de este ensayo. Se insertaron únicamente las altas operativas en una transacción y se verificaron los resultados dentro y después de ella.
5. Se rechazó una segunda ejecución con la copia previa del destino. Tras renovar esa copia se calcularon cero altas y no cambió ningún documento. Se retiraron los contenedores, redes y volúmenes de ensayo. El inventario final del M10 se mantuvo en 314 documentos.

La operación local de lectura de los archivos, planificación, transacción y aceptación tardó **303 ms** en una ejecución. Excluye el aprovisionamiento, la captura, la red hacia el M10, las comprobaciones de la aplicación y el regreso al entorno anterior. No permite fijar la duración de la ventana de mantenimiento.

## Reproducción

En la raíz del proyecto, usar Python 3.13 y un entorno virtual independiente. Si ya existe el entorno de 8F, omitir la primera orden y actualizar sus dependencias.

```powershell
uv venv --python 3.13 target/venv8f
uv pip install --python target/venv8f/Scripts/python.exe -r migration/requirements.txt
target/venv8f/Scripts/python.exe -B -m unittest discover -s migration/tests
```

En la primera preparación pasaron 56 pruebas de migración y 1089 Java. La regresión de la [preparación operativa](8G-OPERACION.md) pasó **90/90** pruebas de migración, incluidas las 30 de 8F, **1094/1094** pruebas Java en 92 clases, **58/58** pruebas JavaScript y **11/11** de carga en Python. Las 33 pruebas dirigidas de configuración forman parte de la regresión Java.

Para repetir la integración, preparar una réplica local desechable `rs0` con conexión directa a `127.0.0.1`, puerto alternativo y fechas UTC conscientes. En `wellmart_prueba` crear las seis colecciones con los validadores de la opción B y cargar la instantánea del piloto. El laboratorio debe estar aislado y sin otros escritores. El directorio de respaldo debe ser privado, externo a cualquier repositorio y admitir enlaces duros. El siguiente ejemplo recibe los datos, la base y las claves en memoria. Los nombres de archivo deben ser nuevos.

```python
from migration.archivo_cifrado import guardar
from migration.preparacion_traslado import ensayar_archivos

def probar(laboratorio, carpeta, local, atlas, clave_local, clave_atlas):
    origen = carpeta / "local.bson.enc"
    piloto = carpeta / "atlas.bson.enc"
    guardar(origen, local, clave_local, "local")
    guardar(piloto, atlas, clave_atlas, "atlas")
    return ensayar_archivos(
        laboratorio, archivo_local=origen, archivo_atlas=piloto,
        clave_local=clave_local, clave_atlas=clave_atlas,
    )
```

## Pendientes antes de autorizar el corte

- [ ] Acordar una ventana de mantenimiento y el criterio para cancelar el traslado. Confirmar qué actividad y vencimientos han cambiado desde este inventario.
- [ ] Acordar la ubicación privada de los respaldos definitivos y la custodia externa de sus claves. Probar la recuperación con esa custodia. No guardar secretos en el proyecto ni enviarlos por chat.
- [ ] Verificar el M10, los permisos mínimos y la identidad temporal de migración. Durante esta preparación no había usuarios `wellmart_*` en Atlas. La cuenta normal `wellmart_app` no tiene permiso de inserción en `USUARIO`. Separar el trabajo de migración del servicio de la aplicación y del alta de operadores.
- [ ] Revisar los valores efectivos de [configuración](8G-CONFIGURACION.md) con las cuentas elegidas. No introducir credenciales de administración en Spring Boot. Las pruebas de configuración usan destinos ficticios.
- [ ] Acordar el presupuesto de RF-41 posterior al traslado. No se usó Claude en 8G. La conciliación de cargos del piloto continúa como seguimiento administrativo con límite acumulado de 5 USD en Atlas.
- [ ] Obtener autorización expresa para el corte. El [ensayo local](preparacion_traslado.py) sigue restringido al laboratorio. La [herramienta de operación](traslado.py) se probó en réplicas aisladas y solo calcula altas por omisión.

Solo después de la autorización se suspenden las escrituras, se capturan los respaldos definitivos y se comprueba que sigan siendo recuperables. Repetir el plan sobre datos actuales. Ante diferencias de contenido, bajas, datos caducados o identidades sin conciliar, detenerse antes de modificar el destino. No borrar ni sustituir registros del M10 automáticamente.

El [procedimiento de corte y reversión](MIGRATION-TO-ATLAS.md#5-estrategia-de-reversión-al-entorno-local-sin-pérdida-de-cambios) mantiene el origen local disponible. Para cerrar RF-64 se requiere comprobar las seis colecciones, los siete índices de búsqueda, los accesos, la interfaz y las pruebas de aceptación sobre una copia aislada del estado migrado.
