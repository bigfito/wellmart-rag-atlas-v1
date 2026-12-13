# RF-63 · Actividad del agente en tiempo real

**Aprobado · Opcional · Prioridad alta · Ola 6**

[Documento base, sección 7](wellmart-mongodb-rag-v1.docx) · [Matriz de trazabilidad](matriz-trazabilidad.md)

El operador de soporte podrá ver cómo avanza el turno en el chat. La respuesta seguirá apareciendo completa después de superar RF-08. RF-63 se aprobó el 13 de diciembre de 2026 y quedó planificado para la ola 6, después de RF-51, RF-55 y RF-56 por los archivos compartidos. Las olas 4 y 5 mantienen su alcance.

**Dependencias funcionales**

RF-02, RF-03, RF-07, RF-08, RF-10, RF-24, RF-28, RF-36, RF-44, RF-49, RF-51, RF-52 y RF-53.

## Maqueta de la interfaz de chat

| Vista | Qué se puede comprobar |
|---|---|
| [Trabajando](../frontend-mockups/chat.html?estado=trabajando) | La vista compacta muestra la actividad actual. |
| [Expandido](../frontend-mockups/chat.html?estado=expandido) | Se distingue lo que terminó, el paso en curso y la comprobación pendiente. |
| [Actividad fallida](../frontend-mockups/chat.html?estado=actividad-fallida) | Un fallo recuperable queda marcado mientras el turno continúa. |
| [Cancelado](../frontend-mockups/chat.html?estado=cancelado) | La pregunta conserva su marca. Se puede volver a escribir. |
| [Reconectando](../frontend-mockups/chat.html?estado=reconectando) | Se conserva el último estado confirmado mientras se recupera el canal. |

Las vistas son ejemplos estáticos con controles locales. El folio del ejemplo solo aparece en el mensaje del operador. Ninguna actividad incluye el folio.

## Flujo del turno

1. Al enviar un mensaje, el chat muestra de inmediato que el agente está trabajando.
2. El servidor ejecuta el turno y envía un evento por cada operación real, por Server-Sent Events (SSE).
3. El chat actualiza las actividades sin recargar la página.
4. La respuesta aparece **completa, después de pasar la comprobación de RF-08**.
5. Al terminar, la lista en vivo se cierra y queda el rastro de siempre, «Cómo se obtuvo la respuesta» (RF-10).

El componente tiene dos vistas. La **compacta**, por omisión, muestra solo la actividad actual. La **expandida** muestra todas con su estado. Cambiar de vista no interrumpe al agente.

Por ejemplo, el operador pregunta «¿Dónde está el pedido WM-0016 y qué puede hacer si ya se retrasó?». En la [vista expandida](../frontend-mockups/chat.html?estado=expandido) se ve la consulta del pedido terminada mientras se redacta la respuesta. La comprobación aún está pendiente.

## Actividades

Se usan los identificadores del [rastro de RF-10](../src/main/java/cloud/bigfito/rag/service/memoria/ConversacionMemoriaService.java). La redacción solo se muestra en vivo.

| Actividad | Paso del rastro | Cuándo aparece |
|---|---|---|
| Leyendo la conversación | `short_term_memory` | Siempre |
| Buscando memorias del cliente | `long_term_memory` | Con cliente identificado |
| Consultando políticas y preguntas frecuentes | `knowledge_search` | Siempre que se busque |
| Redactando la respuesta | Nuevo, solo en vivo | Cuando se llama al modelo |
| Consultando pedidos o productos | `order_tool` | Solo si el modelo pide una herramienta |
| Comprobando la respuesta | `validity_check` | Cuando hay respuesta del modelo |

Los estados son `PENDING`, `RUNNING`, `COMPLETED`, `FAILED`, `SKIPPED` y `CANCELLED`. Solo los pasos fijos pueden anunciarse como pendientes. Una herramienta se muestra cuando el modelo la solicita. Las llamadas sucesivas se distinguen por actividad.

## Eventos del servidor

El contrato propuesto incluye `AGENT_STARTED`, `AGENT_ACTIVITY`, `RESPONSE_COMPLETED`, `AGENT_COMPLETED`, `AGENT_FAILED` y `AGENT_CANCELLED`. Cada evento lleva `eventId`, `executionId`, `conversationId`, `eventType` y `timestamp` en UTC. Los de actividad añaden `activityId`, `activityType`, `status` y `message`.

```json
{
  "eventId": "12",
  "executionId": "exec-123",
  "conversationId": "conv-456",
  "eventType": "AGENT_ACTIVITY",
  "activityId": "act-3",
  "activityType": "knowledge_search",
  "status": "COMPLETED",
  "message": "Políticas y preguntas frecuentes consultadas",
  "timestamp": "2026-12-13T16:42:05Z"
}
```

## Criterios de aceptación

- [ ] El indicador aparece al enviar, antes de que responda el servidor.
- [ ] Cada actividad corresponde a una operación ejecutada. No hay actividades simuladas ni con tiempos inventados.
- [ ] Las actividades en vivo coinciden con los pasos que después muestra el rastro.
- [ ] Una actividad que falla se muestra como fallida. Si el turno puede seguir, sigue.
- [ ] La respuesta nunca se muestra, ni en parte, antes de pasar la comprobación.
- [ ] El operador puede expandir y contraer la lista con ratón y con teclado. El lector de pantalla anuncia los cambios sin repetir toda la lista.
- [ ] Un evento repetido no duplica una actividad.
- [ ] Si se corta la conexión, el chat se reconecta y recibe los eventos que faltaron. Si ya no están disponibles, muestra el resultado guardado.
- [ ] Al cancelar, no se ejecutan los pasos siguientes, la respuesta se descarta y la pregunta queda guardada con su marca.
- [ ] Un segundo mensaje durante un turno se rechaza, como hoy.
- [ ] Un operador no puede escuchar ni cancelar la ejecución de otro.
- [ ] Los eventos no llevan datos personales, folios, contenido de herramientas, consultas, instrucciones ni razonamiento del modelo.
- [ ] Sin JavaScript, enviar sigue funcionando con recarga de página.
- [ ] Funciona desde 320 px de ancho y respeta la preferencia de movimiento reducido.

## Límites

El modelo entrega datos estructurados. Una cifra sin respaldo puede invalidar toda la respuesta. Para evitar que el operador comunique información que después haya que retirar, se conserva la entrega completa de RF-51 tras la comprobación de RF-08. Se excluyen el envío parcial de texto, `RESPONSE_STARTED`, `RESPONSE_CHUNK` y el razonamiento del modelo.

RF-10 sigue siendo el único rastro guardado. Quedan fuera HTTPS local (RF-40), las consultas de ventas u otros datos no disponibles y los cambios destinados a reducir la latencia.

## Plan de implementación opcional

La revisión del código toma como referencia `main` en `d1cb301` y el trabajo de conversación de la ola 4. Los [dos encargos de la ola 6](encargos-rf-63.md) cubren primero los eventos del servidor y después la interfaz. Al terminar RF-51 se revisarán las rutas y líneas de referencia antes de asignarlos.

### Servidor

- [ConversacionController.java](../src/main/java/cloud/bigfito/rag/controller/conversacion/ConversacionController.java) gestionaría el inicio por POST, con devolución de `executionId`, el canal SSE por GET mediante `EventSource` y la cancelación por POST. Se propone usar `SseEmitter` del [Spring MVC ya incluido](../pom.xml), sin WebFlux ni dependencias nuevas. Conservar el envío clásico por POST cuando falte JavaScript.
- Capturar el operador, el cliente y la conversación antes de delegar el turno. Validar la titularidad en cada apertura, reconexión y cancelación. Un mismo hilo ejecutará todo el turno porque [TurnoMemoriaSessionService.java](../src/main/java/cloud/bigfito/rag/service/memoria/TurnoMemoriaSessionService.java) conserva contexto en un `ThreadLocal`.
- [ControlConcurrenciaConversacion.java](../src/main/java/cloud/bigfito/rag/service/memoria/ControlConcurrenciaConversacion.java) debe mantener la reserva hasta completar, fallar o cancelar la ejecución, aunque el POST de inicio ya haya respondido.
- [CopilotoService.java](../src/main/java/cloud/bigfito/rag/service/copiloto/CopilotoService.java) conservaría `.call()`. El servicio y [EjecutorHerramientas.java](../src/main/java/cloud/bigfito/rag/service/copiloto/herramientas/EjecutorHerramientas.java) notificarían operaciones mediante una interfaz independiente de SSE. [VerificadorRespuesta.java](../src/main/java/cloud/bigfito/rag/service/copiloto/VerificadorRespuesta.java) debe validar la respuesta antes de publicarla.
- Con una sola instancia basta una cola acotada en memoria durante la ejecución y unos minutos después. Reanudar desde `Last-Event-ID` y deduplicar por `eventId`. Si se agota la retención, consultar el resultado guardado. Los eventos en vivo quedan fuera de `session_event` y `customer_memory`.
- Si se pierde el canal, el turno continúa y se guarda. La cancelación explícita se comprueba entre pasos. Una llamada a Claude ya iniciada puede terminar y generar costo, pero se descarta su resultado.

### Interfaz

Tras aprobar el contrato de eventos, adaptar [home.html](../src/main/resources/templates/home.html), [copilot-response.html](../src/main/resources/templates/fragments/copilot-response.html) y los estilos y scripts de RF-51. Usar un anuncio breve por cambio y mantener el foco al expandir o contraer. Reservar el contenido definitivo para el resultado validado.

## Pruebas previstas

- Turno con política, con pedido, sin información y con cliente identificado: orden y estados de los eventos.
- Fallo de Claude, MongoDB, PostgreSQL y vectores a mitad del turno.
- Cancelar antes, durante y después de la llamada al modelo.
- Cortar la conexión y reconectar. Evento duplicado. Dos pestañas abiertas.
- Intento de escuchar la ejecución de otro operador.
- Búsqueda de datos personales y folios en todos los eventos.
- Comprobar que una respuesta con una cifra sin respaldo nunca llega a la pantalla.
- Revisión en el navegador en 1440, 1280, 1024, 768, 375 y 320 px.
