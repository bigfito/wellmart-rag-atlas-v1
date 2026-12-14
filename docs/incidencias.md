# Incidencias de pruebas manuales de Wellmart ROC

## INC-001 · El saludo de conexión muestra JSON en el chat

| Campo | Registro |
|---|---|
| Estado | Corregida en copia aislada · Pendiente de reinicio y validación manual |
| Prioridad propuesta | Alta. Afecta la primera interacción del operador al conectar. |
| Detectada | 13 de diciembre de 2026, tras la ola 6, en `main` (`3a0383c`) |
| Alcance | RF-52 (saludo), RF-53 (despedida) y RF-54 (identidad). |
| Evidencia | [Captura de la prueba manual](img/rf-52-saludo-json.png) |

### Reproducción y resultado observado

1. Iniciar sesión como `maria.lopez` y abrir el chat de `/home`.
2. Pulsar **Conectar agente** y observar el primer mensaje de Copiloto ROC.
3. Comprobar el mismo mensaje al recargar `/home`.

La captura muestra **Agente conectado**. Dentro de la burbuja aparecen un bloque Markdown
de JSON y campos internos como `respuestaDirecta`, `tipo`, `texto`, `fuenteId` y `citaTextual`.
El saludo y la presentación están dentro de los valores de `texto`. La recarga se comprobó
en la reproducción aislada.

### Comportamiento esperado

El operador debe leer un saludo natural de hasta cinco frases breves conforme a
[la identidad del agente](../src/main/resources/prompts/identidad-agente.md#al-conectarte).
Debe incluir el nombre de Copiloto ROC, su función como agente de IA de Wellmart, las ayudas
que ofrece, la situación real del cliente y una pregunta final. Evitar datos personales.

Ejemplo sin cliente identificado

> Hola, soy Copiloto ROC, el agente de IA de Wellmart. Puedo ayudarte con políticas, preguntas frecuentes, productos y pedidos. Para consultar los pedidos de un cliente, primero necesitamos identificarlo. ¿En qué puedo ayudarte?

### Diagnóstico y corrección

En la versión observada, [CopilotoService](../src/main/java/cloud/bigfito/rag/service/copiloto/CopilotoService.java)
incluía en el saludo y la despedida las instrucciones de salida estructurada de las consultas.
Aceptaba la respuesta completa como texto. Al simular JSON directo y JSON entre delimitadores
Markdown, el contenido técnico se guardaba en el evento y reaparecía al recargar.

La corrección carga la identidad y las reglas comunes al arrancar. Ambas encabezan el mensaje
de sistema del saludo, las consultas al modelo y la despedida. Solo las consultas llevan el
contrato de salida estructurada y pasan por la verificación de fuentes RF-08.
[MensajeConexion](../src/main/java/cloud/bigfito/rag/service/copiloto/MensajeConexion.java)
valida el texto y extrae el mensaje de los formatos admitidos.
[ConversacionMemoriaService](../src/main/java/cloud/bigfito/rag/service/memoria/ConversacionMemoriaService.java)
normaliza los eventos nuevos y adapta la lectura de los anteriores sin reescribir el historial.

### Criterios para cerrar la incidencia

- [x] Comprobar en los mensajes enviados al modelo simulado la identidad, las reglas comunes y el formato de cada tarea.
- [x] Verificar texto, JSON directo, bloques Markdown, respuestas malformadas y vacías. Si falla el saludo se puede reintentar. Si falla la despedida se usa el texto de respaldo.
- [x] Probar conexión, recarga, envío y desconexión. Revisar la presentación con y sin cliente y la lectura de eventos anteriores. En Chromium se comprobó el HTML generado por MockMvc a 320 y 1366 px con y sin JavaScript.
- [ ] Tras reiniciar, repetir la prueba manual con el modelo real y comprobar el saludo y la despedida.

## INC-002 · Orientación general sobre devoluciones

| Campo | Registro |
|---|---|
| Estado | Corregida en copia aislada · Pendiente de reinicio y validación manual |
| Detectada | 13 de diciembre de 2026, 22:46:12 CST, turno 2 |
| Alcance | RF-56 y verificación de fuentes RF-08 |
| Evidencia | [Captura de la consulta](img/rf-56-devoluciones.png) |

**Consulta del operador**

> El cliente tiene preguntas sobre nuestras políticas de devolución de productos.

La interfaz mostró «No tengo información suficiente» pese a recuperar secciones de
`POL-DEVO-001`. El registro confirmó que ninguna frase de la respuesta directa quedó
respaldada. Se desconoce la salida original del modelo. Se reprodujo el rechazo con
una respuesta vacía o una pregunta de aclaración sin datos citados.

Las instrucciones piden una orientación breve con fuentes y una pregunta de seguimiento.
Para una consulta general sobre devoluciones, si faltan afirmaciones y el pasaje recuperado
lo permite, [OrientacionDevoluciones](../src/main/java/cloud/bigfito/rag/service/copiloto/OrientacionDevoluciones.java)
extrae una cláusula literal de la política y añade una pregunta. RF-08 valida la respuesta.
La alternativa se limita a consultas generales y requiere disponer del pasaje en el turno.

- [x] Reproducir el turno con catálogo local y modelo simulado. Comprobar la cita y la pregunta de seguimiento.
- [ ] Repetir la consulta con el modelo real, abrir la cita y cotejar el texto con la política vigente.

## INC-003 · Pregunta sobre capacidades del agente

| Campo | Registro |
|---|---|
| Estado | Corregida en copia aislada · Pendiente de reinicio y validación manual |
| Detectada | 13 de diciembre de 2026, 22:52:02 CST, turno 3 |
| Alcance | RF-54 y RF-56 |
| Evidencia | [Captura de la consulta](img/rf-56-capacidades.png) |

**Consulta del operador**

> Hey. En qué me puedes ayudar?

El punto tras «Hey» impedía reconocer la intención. Se buscaron políticas y preguntas
frecuentes y se mostró «No tengo información suficiente».
[IntencionConversacion](../src/main/java/cloud/bigfito/rag/service/copiloto/IntencionConversacion.java)
ahora reconoce el saludo con puntuación seguido de una pregunta de capacidades y responde
localmente. Las preguntas que también solicitan datos comerciales conservan la verificación de fuentes.

- [x] Reproducir la pregunta después de la consulta de devoluciones y comprobar la respuesta sin otra llamada al modelo.
- [ ] Tras reiniciar, repetir la secuencia en la interfaz y verificar que el agente explica cómo puede ayudar.

### Evidencia de pruebas compartida

[CopilotoServiceTests](../src/test/java/cloud/bigfito/rag/service/copiloto/CopilotoServiceTests.java)
cubre las tres incidencias. [Fase1IntegracionIT](../src/test/java/cloud/bigfito/rag/Fase1IntegracionIT.java)
reproduce las dos últimas consultas en la misma conversación con el modelo simulado y los datos locales.
La ejecución aislada pasó 1015 pruebas de Surefire, 9 de integración y 36 de JavaScript.
