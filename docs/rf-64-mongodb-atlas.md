# RF-64 · Evaluar la migración de Wellmart ROC a MongoDB Atlas

**Aprobado el 13 de diciembre de 2026 · Opcional · Ola 7 · Prioridad por definir**

[Documento base, sección 7](wellmart-mongodb-rag-v1.docx) · [Matriz de trazabilidad](matriz-trazabilidad.md)

## Cuándo iniciar la evaluación

En la ola 7, una vez validado el funcionamiento de Wellmart ROC de extremo a extremo en local, comparar MongoDB Community Server con MongoDB Atlas. La evaluación debe determinar si conviene trasladar a Atlas la persistencia y las búsquedas que hoy presta MongoDB, y si los embeddings automáticos de texto simplifican la operación sin perder calidad. RF-64 es independiente de RF-63.

La referencia será una versión identificada por su commit, con pruebas unitarias y de integración satisfactorias (RF-45), recorrido de la demostración verificado (RF-42) y resultados de las 30 preguntas de RF-41. Conservar el corpus, las consultas y las métricas de esa versión para repetir la comparación.

## Alcance del piloto

Usar datos ficticios y comparar los mismos recorridos en ambos entornos. Antes de contratar recursos o transferir datos, documentar la región, el nivel de servicio, los modelos compatibles, el tratamiento de los textos y el costo previsto. La aprobación de RF-64 cubre su planificación. La autorización del piloto y la decisión de migrar quedan pendientes.

| Área | Qué se debe comprobar |
|---|---|
| Conocimiento | Probar `autoEmbed` sobre `content` en `faq` y `policy`. Atlas debe generar los embeddings del texto indexado y de la consulta, y actualizar la representación de un documento cuando cambie su contenido. |
| Historial y memoria | Evaluar por separado los títulos de `session` y el texto aprobado de `customer_memory` antes de habilitar la generación automática en esos campos. Mantener el aislamiento, la caducidad y el borrado. Preservar el orden y la integridad de `session_event` sin crear búsquedas sobre los mensajes del chat. |
| Operadores y datos | Conservar los permisos de `USUARIO`, los identificadores, las relaciones, los validadores y los índices necesarios. Excluir credenciales y datos personales de los campos que se vectorizan. |
| Aplicación | Mantener PostgreSQL para clientes y pedidos. Conservar la comprobación de las respuestas, las citas, el rastro y los avisos ante fallos. El entorno local sigue disponible para la demostración y la reversión. |

## Pruebas de búsqueda en el motor de Atlas

| Modalidad | Operación propuesta | Evidencia esperada |
|---|---|---|
| Texto completo | MongoDB Search con `$search` | Recuperar identificadores, códigos y palabras en español sin depender de los vectores. |
| Semántica | MongoDB Vector Search con `$vectorSearch` y `query.text` sobre el campo configurado con `autoEmbed` | Recuperar la fuente esperada ante una paráfrasis. Comprobar que la aplicación envía texto y prescinde del servicio local de embeddings para ese campo. |
| Híbrida | Combinar los dos resultados dentro de Atlas, con `$rankFusion` como primera opción de evaluación | Conservar coincidencias exactas y semánticas, evitar duplicados y comprobar las posiciones de cada origen. |

Comprobar que las consultas de recuperación solo devuelvan documentos vigentes y autorizados. Los catálogos conservan los documentos no vigentes en sus listados de consulta. En el piloto, cambiar un texto de prueba y verificar que se encuentra la versión nueva y que la anterior deja de aparecer una vez actualizado el índice.

Para los campos gestionados por Atlas, separar el flujo automático de la generación local de RF-34. Validar el modelo, el idioma, las dimensiones y la métrica de similitud. Si cambia el espacio vectorial, regenerar el índice correspondiente. Evitar mezclar vectores incompatibles o enviar a la vez `query.text` y `queryVector`. Quedan fuera imágenes, audio y video.

## Cómo decidir

1. **Comprobar los datos.** Comparar recuentos, identificadores y contenido de origen. Probar acceso, conversación, pedidos, memoria e historial con dos operadores y dos clientes. Verificar caducidad, eliminación y recuperación tras un fallo. Ensayar el regreso al entorno local manteniendo los cambios posteriores a la copia.
2. **Medir la calidad.** Repetir RF-41 en las mismas condiciones. Se exigen al menos 27 aciertos de 30 y cero fallos en los grupos de escalamiento, falta de información, documentos no vigentes y acciones no permitidas. Ninguna cita puede proceder de una fuente no vigente. Comparar también la presencia de la fuente correcta entre las tres primeras, su posición y las diferencias por modalidad.
3. **Comparar tiempos y costos.** Registrar latencia por consulta y tiempo de actualización del índice. Comparar almacenamiento, cómputo de búsqueda, generación de embeddings y transferencia para el mismo volumen de uso. Documentar el costo y el trabajo operativo de cada alternativa.
4. **Resolver la migración.** Presentar resultados, diferencias, riesgos y recomendación. Si se aprueba el cambio, definir el corte de escrituras, la sincronización final y la reversión. Repetir los controles después del traslado. Si se decide conservar Community Server, registrar los motivos y mantener el entorno local.

## Referencias para la evaluación

El material aportado, *MongoDB Atlas para búsqueda semántica y vectorial multimodal*, propone estas guías de MongoDB. Confirmar su vigencia y la compatibilidad de las funciones en la región elegida antes del piloto.

[Automated Embedding](https://www.mongodb.com/docs/vector-search/crud-embeddings/automated-embedding/) · [Búsqueda híbrida](https://www.mongodb.com/docs/vector-search/hybrid-search/vector-search-with-full-text-search/) · [Índices vectoriales](https://www.mongodb.com/docs/vector-search/indexes/vector-search-type/) · [Consultas vectoriales](https://www.mongodb.com/docs/vector-search/query/aggregation-stages/vector-search-stage/)
