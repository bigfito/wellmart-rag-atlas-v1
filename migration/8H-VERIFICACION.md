# 8H · Verificación posterior al traslado de RF-64

**Preparación en 8G.** El corte y la evaluación real de 8H siguen pendientes de autorización. Las pruebas de este módulo son sintéticas. El criterio de cierre procede de [RF-64](../docs/rf-64-mongodb-atlas.md#criterios-de-aceptación).

```mermaid
flowchart LR
    A[Capturas estables] --> B[Conciliación de datos e índices]
    C[RF-41 en copia aislada] --> D[Contraste de dictámenes con fuentes]
    B --> E[Decisión del responsable]
    D --> E
    F[Permisos y recorridos de aplicación] --> E
```

## Controles antes de reanudar escrituras

**Verificación con los permisos actuales.** Tras el traslado, obtener una lectura nueva de los índices de búsqueda del M10 y enviarla por entrada estándar a `python -B -m migration.traslado verificar --indices-atlas-stdin`. Seguir el [procedimiento del conector](8G-OPERACION.md#índices-de-búsqueda-con-el-conector). Mantener la identidad temporal para verificar los TTL y los documentos. No reutilizar la lectura de `plan` o `aplicar`.

La [verificación de solo lectura](verificacion_posterior.py) recibe clientes distintos para las dos bases `wellmart`. La persona que ejecuta el traslado debe confirmar el M10, el origen local, la configuración TLS y los permisos conforme a la [guía de configuración](8G-CONFIGURACION.md). La identidad de lectura necesita `find` en ambas bases sobre las seis colecciones y enumerarlas con `authorizedCollections`. En el destino requiere también `listIndexes` y `listSearchIndexes` para esas colecciones. Mantener estos permisos separados de la identidad normal de la aplicación.

- La consulta directa y la lectura del conector exigen siete índices de búsqueda consultables y en estado `READY`. Verifica `autoEmbed` de texto con `voyage-4` sobre `content` en FAQ y políticas. Los vectores de títulos y memorias conservan 1024 dimensiones y similitud coseno. Rechaza índices de búsqueda adicionales y verifica tres índices TTL sin filtros parciales y con caducidad absoluta. El estado de los índices no acredita la actualización del último documento.
- El modo `verificar` exige dos lecturas coincidentes de cada base, repite el control de índices y aplica la [aceptación de la opción B](aceptacion_traslado.py). Retorna únicamente los seis conteos conciliados. Mantener suspendidas las escrituras, pues la lectura doble no congela el origen ni detiene la caducidad automática.
- Si una comprobación falla, detener la aceptación. Conciliar las diferencias antes de repetir la lectura. Mantener disponible el origen local según el [plan de reversión](MIGRATION-TO-ATLAS.md#5-estrategia-de-reversión-al-entorno-local-sin-pérdida-de-cambios).

## Evidencia independiente de RF-41

Ejecutar las treinta preguntas después del traslado, sobre una copia aislada y con presupuesto autorizado. Conservar en privado los archivos `real.json` y `real-entradas-juez.json` generados por [EvaluacionAplicacion](../src/test/java/cloud/bigfito/rag/evaluacion/EvaluacionAplicacion.java). Identificar en el acta la ejecución, la copia de origen y quién hizo la revisión. No publicar los archivos del juez.

Para cada elemento de `muestrasJuez`, cotejar la frase y su dictamen con la fuente correspondiente o el evento de herramienta del turno. Registrar por separado la huella devuelta por `huella_muestra(muestra)`, el booleano `confirmado` y una `justificacion` escrita por quien revisó. Registrar cinco filas distintas. Una discrepancia requiere conciliación antes de continuar. El validador no genera confirmaciones.

```python
from migration.verificacion_posterior import verificar_rf41

resultado = verificar_rf41(informe_real, entradas_juez, acta["revisiones"])
```

Los dos primeros argumentos son los objetos JSON completos. Se cotejan los identificadores Q01 a Q30, el texto y los grupos del [banco de preguntas](../src/test/resources/evaluacion/preguntas.json), las respuestas, posiciones, herramientas y citas. Se recalculan los aciertos y se exigen al menos 27, los nueve críticos Q22 a Q30 correctos, cero citas no vigentes y las cinco revisiones vinculadas. Un informe parcial, simulado o sin acta no acredita el cierre. La huella vincula una revisión al contenido de la muestra. Acreditar su autoría, el origen de los archivos y que corresponden al traslado actual requiere control independiente.

## Controles pendientes en el entorno autorizado

1. Comprobar el acceso y las restricciones de cada rol. Verificar el corpus con [verificar_mongodb.py](../knowledge-base/carga/verificar_mongodb.py) y `--skip-repeat` tras confirmar el perfil y el destino. Consultar [RF-33](../data-models/mongodb-model/10-eliminar-datos-cliente.js) solo en modo conteo, sin `WELLMART_CONFIRMAR`.
2. Comprobar en la copia aislada el acceso de dos operadores, dos clientes, pedidos, conversaciones, memoria, historial, vigencias, eliminación y recuperación ante fallos. Verificar cada modalidad de búsqueda y el contenido recuperado después de sincronizar.
3. Registrar recuentos, resultados, incidencias y decisión del responsable. Los controles de lectura y las pruebas unitarias por sí solos no autorizan el corte ni el cierre.

## Pruebas sin conexión

Con las [dependencias de migración](requirements.txt) instaladas, ejecutar desde la raíz del proyecto en PowerShell

```powershell
target/venv8f/Scripts/python.exe -B -m unittest migration.tests.test_verificacion_posterior
```
