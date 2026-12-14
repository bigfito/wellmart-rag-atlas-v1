# RF-64 · Operación preparada para el traslado

**14 de diciembre de 2026. Corte pendiente de autorización expresa.** Se preparó el procedimiento para la opción B en la rama `codex/roc8-atlas`. La ejecución de preparación utilizó dos réplicas locales desechables. El M10 y la aplicación habitual conservaron su estado.

## Qué se preparó

| Frente | Entrega | Comprobación |
|---|---|---|
| Sincronización | [Herramienta de traslado](traslado.py) y [transacción de altas](sincronizacion_atlas.py) | El modo por omisión planifica. Solo permite altas operativas al aplicar. Comprueba ambas capturas y rechaza conflictos. |
| Configuración | [Control de Spring Boot](8G-CONFIGURACION.md) | El host explícito activa la comprobación del destino, las identidades, TLS, la base y el modo vectorial. Se conserva la configuración del piloto cuando falta ese valor. |
| Aceptación | [Guía de 8H](8H-VERIFICACION.md) y [verificador](verificacion_posterior.py) | Comprueba inventarios, índices de búsqueda, caducidades y evidencia de RF-41. La evaluación posterior al traslado sigue pendiente. |

## Ensayo de la operación

Se utilizaron dos conjuntos de réplica de un nodo, vinculados a puertos locales distintos y con datos en memoria. Se obtuvo el origen a partir de una copia en memoria del directorio local montado en modo de solo lectura. Los tamaños y fechas de modificación del origen permanecieron iguales. El destino de prueba se construyó con el conocimiento de esa copia sin sus vectores manuales y las colecciones operativas vacías. El [ensayo anterior](8G-PREPARACION.md) ya había comprobado ese contenido frente al M10.

Se usaron los validadores y los índices convencionales del proyecto. Se simuló la conexión SRV y la inspección de los índices de Atlas, cubiertas por pruebas sin conexión. Se comprobó primero que la protección de host rechazara una réplica local. Para ejercitar la transacción entre ambas réplicas se sustituyó esa comprobación solo en el proceso de pruebas. Las operaciones de MongoDB, la autenticación, la separación de permisos y el cifrado de los archivos se ejecutaron realmente en el laboratorio.

| Prueba | Resultado |
|---|---|
| Cuenta administrativa en lugar de las identidades previstas | Rechazada antes de transferir datos. |
| Plan sobre 314 documentos de conocimiento | 39 altas previstas, con 12 operadores, 4 sesiones, 22 eventos y 1 memoria. |
| Respaldos cifrados | Recuperación verificada con claves independientes y vinculación de cada archivo al extremo correspondiente. Se usaron claves efímeras. |
| Error de validación de eventos después de insertar operadores y sesiones | La transacción abortó. Se cotejó el destino íntegro con la captura anterior y no quedaron escrituras parciales. |
| Reintento con el validador normal | Se conciliaron 353 documentos en seis colecciones. Se conservaron identificadores, tipos, versiones y vencimientos. |
| Reenvío con archivos anteriores y nueva planificación | Se rechazó la copia anterior. El nuevo plan calculó cero altas. |

Pasaron 90/90 pruebas de migración en Python, 1094/1094 pruebas Java, 58/58 de JavaScript y 11/11 de carga en Python. Los archivos de ensayo se eliminaron. Tampoco quedan contenedores, redes o volúmenes de ese laboratorio. Las cifras corresponden a esta lectura. No fijan el número de documentos que se trasladarán en la ventana real.

En una comprobación aparte, el conector de Atlas devolvió en modo de lectura los siete índices de búsqueda del M10 en estado `READY` y consultables. Se confirmaron `autoEmbed` con `voyage-4` en `content` para FAQ y políticas, y los vectores operativos de 1024 dimensiones con similitud coseno. Los tres índices de caducidad coincidieron por nombre y campo. El conector no expuso `expireAfterSeconds` ni los filtros parciales de esos índices. La comprobación completa de TTL sigue pendiente con la identidad temporal.

## Identidades y límites

El responsable debe confirmar el host del M10 por una fuente independiente y restringir las cuentas al clúster previsto. Comprobar en el plano de administración de Atlas qué acciones admite el [rol personalizado](https://www.mongodb.com/docs/atlas/security-add-mongodb-roles/). La herramienta verifica la identidad autenticada y los privilegios efectivos mediante [connectionStatus](https://www.mongodb.com/docs/manual/reference/command/connectionstatus/). Si faltan permisos, se detectan asignaciones adicionales o la respuesta del proveedor difiere de lo previsto, detenerse y revisar el rol antes de escribir.

| Identidad | Vigencia y ámbito |
|---|---|
| `wellmart_app` local | Lectura del origen por conexión directa a la réplica local `rs0`. La herramienta no modifica el origen. |
| `wellmart_migracion` en Atlas | Temporal, solo en el M10. Se requieren exactamente `find`, `listIndexes` y `listSearchIndexes` sobre cada una de las seis colecciones de `wellmart`, más `insert` en `USUARIO`, `session`, `session_event` y `customer_memory`. Sin actualización, borrado ni administración. Revocar al terminar la verificación o cancelar la ventana. |
| `wellmart_app` en Atlas | Aplicación habitual con el [rol de RF-09](MIGRATION-TO-ATLAS.md#34-seguridad-roles-mínimos-y-usuarios-en-atlas-07-usuarios-y-rolesjs). No recibe la credencial de migración. |
| `wellmart_alta` en Atlas | Alta separada de nuevos operadores con `atlas,seed`. Para restaurar los operadores existentes no se necesita ejecutar el alta. |

Las [acciones de lectura de índices](https://www.mongodb.com/docs/manual/reference/privilege-actions/) se comprueban por colección. La inspección del proveedor y la prueba de la cuenta real siguen pendientes. No ampliar el acceso a toda la base para resolver una discrepancia.

## Interfaz de operación

Ejecutar desde la raíz con el entorno de [Python de migración](8G-PREPARACION.md#reproducción). La ayuda se puede consultar sin conectar a ninguna base.

```powershell
target/venv8f/Scripts/python.exe -B -m migration.traslado --help
```

La herramienta lee exclusivamente el entorno del proceso. No carga `.env`. Inyectar las credenciales y claves mediante un canal privado. No incluirlas en argumentos, capturas, archivos del proyecto, actas ni mensajes.

| Parámetro del proceso | Uso |
|---|---|
| `WELLMART_ATLAS_HOST` | Nombre DNS SRV confirmado del M10, sin credenciales, puerto, ruta o parámetros. El cliente remoto usa TLS y la base `wellmart`. |
| `MONGO_PORT` | Puerto del origen en `127.0.0.1`. Valor por omisión 27017. |
| `WELLMART_LOCAL_PASSWORD`, `WELLMART_MIGRACION_PASSWORD` | Credenciales distintas para el origen local y la cuenta temporal de Atlas. |
| `WELLMART_CLAVE_LOCAL`, `WELLMART_CLAVE_ATLAS` | Solo para crear o recuperar los respaldos. Cada clave debe proceder de 32 bytes aleatorios, expresados como 64 caracteres hexadecimales. Mantenerlas en custodia externa e independiente de los archivos. |

| Modo | Efecto |
|---|---|
| `plan` u omisión | Comprueba identidades, permisos, índices y datos. Devuelve altas por colección sin escribir. |
| `respaldar` con `--carpeta` | Crea `local.bson.enc` y `atlas.bson.enc` en un directorio privado nuevo fuera de Git. Requiere enlaces duros en el mismo volumen. Recupera los archivos y coteja ambas lecturas. No modifica bases. Si falla un archivo, no reutilizar el par incompleto. |
| `aplicar` con `--carpeta` y `--confirmar-corte` | Solo después de autorización expresa y con escrituras detenidas en ambos extremos. Requiere los dos archivos de esta ventana. Revalida los datos y solo inserta las altas operativas que faltan. El indicador no sustituye la autorización. |
| `verificar` | Solo lectura. Devuelve los seis totales si coinciden los datos, los siete índices de búsqueda y los tres índices de caducidad. Ejecutar con la identidad temporal antes de retirarla. |

El [ensayo local anterior](preparacion_traslado.py) mantiene sus restricciones originales. Sus archivos de laboratorio no sustituyen los respaldos definitivos. La herramienta de operación vincula los archivos al host de destino y al puerto de origen.

## Orden de decisión

1. **Antes de la ventana.** Confirmar identidad y permisos del M10, validar la configuración efectiva de Spring, acordar custodia externa de claves y restauración, y establecer duración máxima de la interrupción y presupuesto posterior. El modo `plan` solo se ejecutará contra los extremos reales con acceso autorizado.
2. **Tras la autorización del corte.** Suspender escrituras, repetir inventarios y preservar los respaldos del [plan de migración](MIGRATION-TO-ATLAS.md). Crear y recuperar los dos archivos de la ventana. Si hay cambios, bajas, caducidades o discrepancias pendientes, detener el procedimiento. Conservar intactos los volúmenes locales.
3. **Durante el traslado.** Revalidar el plan. La transacción emplea lectura de instantánea y confirmación por mayoría. La congelación de escrituras sigue siendo necesaria porque no existe una transacción común entre ambos servidores. Ante una confirmación incierta, conservar las copias y conciliar antes de decidir si procede otro intento.
4. **Antes de reanudar.** Verificar los datos, el estado de los índices y la recuperación de documentos recientes. Comprobar configuración y permisos de la aplicación. Si falla un criterio, detener la apertura y seguir el [procedimiento de reversión](MIGRATION-TO-ATLAS.md#5-estrategia-de-reversión-al-entorno-local-sin-pérdida-de-cambios).
5. **Aceptación.** Completar [8H](8H-VERIFICACION.md) con los recorridos y la corrida real autorizada. Retirar accesos temporales. El cierre de RF-64 requiere la evidencia posterior al traslado.
