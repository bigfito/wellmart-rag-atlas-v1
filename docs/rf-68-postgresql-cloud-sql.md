# RF-68 · Migrar PostgreSQL 18 local a Cloud SQL para PostgreSQL 18

**Ola 9 · Requerimiento funcional obligatorio · Aprobado el 14 de diciembre de 2026 · Prioridad por definir**

[Documento base, sección 7](wellmart-mongodb-rag-v1.docx) · [Matriz de trazabilidad](matriz-trazabilidad.md) · [Plan de migración](../migration/MIGRATION-TO-CLOUDSQL.md)

## Objetivo y punto de partida

El operador debe poder identificar al cliente, consultar sus pedidos y obtener respuestas del copiloto con los mismos datos y permisos después de trasladar la base `wellmart` a Google Cloud SQL para PostgreSQL 18.

La referencia es la [estabilización local v1.0.2](estabilizacion-v1.0.2/README.md), con mediciones de pedidos y planes de consulta de PostgreSQL. La aplicación y MongoDB Community Server permanecen en local. La ola 9 puede ejecutarse en paralelo con [RF-64](rf-64-mongodb-atlas.md). Para verificarla se usa el perfil `cloudsql` sin activar Atlas.

## Alcance de la migración

El administrador traslada el esquema `retail` con sus tablas, datos sintéticos, restricciones, índices, secuencias, vistas, funciones y disparadores. Reproduce los permisos del rol `wellmart_copilot` y verifica la actualización de fechas en la zona horaria de Ciudad de México. La aplicación local se conecta mediante Cloud SQL Auth Proxy.

Antes de aprovisionar recursos o transferir datos se documentan el proyecto, la región, la conectividad, el presupuesto autorizado y el procedimiento de reversión. Las credenciales se mantienen fuera del repositorio. La ola excluye el despliegue de la aplicación en la nube.

## Criterios de aceptación

| Área | Evidencia para cerrar RF-68 |
|---|---|
| Integridad | Comparar identificadores, recuentos y contenido con la misma copia de origen. Las 50 reglas de [verificación de datos](../data-models/postgresql-model/05-verificar-datos.sql) deben arrojar cero infracciones. |
| Acceso | Comprobar que el rol de la aplicación solo lee las seis vistas autorizadas, sin acceso directo a tablas ni escritura. Los datos personales de las vistas de pantalla quedan fuera de las herramientas del modelo. |
| Funcionalidad | Repetir los cinco criterios de identificación y las consultas de pedidos, productos y devoluciones. Comparar los resultados con el entorno local, incluidos los casos sin coincidencia y los pedidos de otro cliente. |
| Fallo del servicio | Interrumpir el proxy en el entorno de prueba. Verificar el aviso en un máximo de 10 segundos, la conservación del chat y la consulta de políticas. Restablecer la conexión y repetir la consulta de pedidos. |
| Operación y reversión | Registrar tiempos y costos, ensayar el retorno a PostgreSQL local sin perder cambios y repetir las comprobaciones después del traslado. Si algún criterio falla, conservar la referencia local y dejar RF-68 abierto. |

Las pruebas se apoyan en RF-07, RF-25, RF-28, RF-32, RF-41, RF-45, RF-49 y RF-57. El cierre requiere evidencias propias de la ola 9.
