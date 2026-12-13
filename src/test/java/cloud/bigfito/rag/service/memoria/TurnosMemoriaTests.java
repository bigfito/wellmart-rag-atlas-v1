package cloud.bigfito.rag.service.memoria;

import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import cloud.bigfito.rag.config.copiloto.CopilotoProperties;
import cloud.bigfito.rag.config.memoria.MemoriaProperties;
import cloud.bigfito.rag.controller.cliente.ClienteController;
import cloud.bigfito.rag.controller.conversacion.ConversacionController;
import cloud.bigfito.rag.model.busqueda.ColeccionConocimiento;
import cloud.bigfito.rag.model.busqueda.OrigenHibrido;
import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.cliente.ClientePerfil;
import cloud.bigfito.rag.model.cliente.EstadoIdentificacionCliente;
import cloud.bigfito.rag.model.cliente.ResultadoIdentificacionCliente;
import cloud.bigfito.rag.model.conversacion.FormularioConsulta;
import cloud.bigfito.rag.model.conversacion.VistaTurno;
import cloud.bigfito.rag.model.copiloto.Escalamiento;
import cloud.bigfito.rag.model.copiloto.EstadoRespuestaCopiloto;
import cloud.bigfito.rag.model.copiloto.RespuestaCopiloto;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings.Codigo;
import cloud.bigfito.rag.model.memoria.ExcepcionConversacionAjena;
import cloud.bigfito.rag.model.memoria.ExcepcionTurnoEnCurso;
import cloud.bigfito.rag.model.memoria.MotivoFalloTurno;
import cloud.bigfito.rag.service.acceso.OperadorAutenticadoService;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import cloud.bigfito.rag.service.cliente.ClienteService;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import cloud.bigfito.rag.service.embeddings.EmbeddingsService;
import cloud.bigfito.rag.service.pedido.PresentadorEstados;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.EventType;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas unitarias de los turnos conversacionales con {@link ChatModel} simulado (T4: RF-03 y RF-44).
 */
@ExtendWith(OutputCaptureExtension.class)
class TurnosMemoriaTests {

    private static final ZoneId ZONA_MEXICO = ZoneId.of("America/Mexico_City");
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-11T18:00:00Z"), ZONA_MEXICO);

    private static final String TEXTO_POL_PLAZO =
            "Dispones de un plazo único de 30 días naturales contados a partir de la fecha de entrega.";
    private static final String TEXTO_POL_CONDICION =
            "El producto debe presentarse en su envase original sin roturas y conservar al menos el 80 % de su contenido.";

    private InMemorySessionRepository sessionRepository;
    private TurnoMemoriaSessionService sessionService;
    private EmbeddingsService embeddingsService;
    private BusquedaConocimientoService busquedaService;
    private ConversacionMemoriaService memoriaService;
    private CopilotoProperties copilotoProperties;

    @BeforeEach
    void preparar() {
        sessionRepository = InMemorySessionRepository.builder().build();
        MemoriaProperties memoriaProperties = MemoriaProperties.porOmision();
        sessionService = new TurnoMemoriaSessionService(sessionRepository, memoriaProperties);
        embeddingsService = mock(EmbeddingsService.class);
        when(embeddingsService.vectorizarDocumento(anyString()))
                .thenReturn(Collections.nCopies(1024, 0.03125d));

        busquedaService = mock(BusquedaConocimientoService.class);
        when(busquedaService.esFuenteVigente(any(ResultadoFuente.class), any(LocalDate.class))).thenReturn(true);

        memoriaService = new ConversacionMemoriaService(
                sessionService, sessionRepository, embeddingsService, memoriaProperties, RELOJ);
        copilotoProperties = CopilotoProperties.basicas(5, Duration.ofSeconds(30));
    }

    @Test
    void preguntaDeSeguimientoRecibeLaPrimeraEnSuContexto() {
        ResultadoFuente polPlazo = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        ResultadoFuente polCondicion = crearPolitica("POL-DEVO-001#4", TEXTO_POL_CONDICION);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("turno-1", TipoBusqueda.HIBRIDA, List.of(), List.of(polPlazo)))
                .thenReturn(new ResultadosBusqueda("turno-2", TipoBusqueda.HIBRIDA, List.of(), List.of(polCondicion)));

        AtomicReference<Prompt> promptSegundoTurno = new AtomicReference<>();
        ChatModel chatModel = new ChatModel() {
            private int ronda = 0;

            @Override
            public ChatResponse call(Prompt prompt) {
                ronda++;
                if (ronda == 1) {
                    return respuestaJson("""
                            {"informacionSuficiente": true,
                             "respuestaDirecta": [{"texto": "Tienes 30 días naturales desde la entrega.",
                               "tipo": "FUENTE", "fuenteId": "POL-DEVO-001#2",
                               "citaTextual": "plazo único de 30 días naturales"}],
                             "detalles": [], "condiciones": [], "explicacion": ""}
                            """);
                }
                promptSegundoTurno.set(prompt);
                return respuestaJson("""
                        {"informacionSuficiente": true,
                         "respuestaDirecta": [{"texto": "Debe conservar al menos el 80 % de su contenido.",
                           "tipo": "FUENTE", "fuenteId": "POL-DEVO-001#4",
                           "citaTextual": "conservar al menos el 80 % de su contenido"}],
                         "detalles": [], "condiciones": [], "explicacion": ""}
                        """);
            }
        };

        CopilotoService copiloto = crearCopiloto(chatModel, true, copilotoProperties);
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);

        RespuestaCopiloto r1 = copiloto.responder(
                "¿Cuántos días tengo para devolver un producto que compré en línea?",
                TipoBusqueda.HIBRIDA, null, sesion.id());
        RespuestaCopiloto r2 = copiloto.responder(
                "¿Y si ya lo abrió?",
                TipoBusqueda.HIBRIDA, null, sesion.id());

        assertThat(r1.estado()).isEqualTo(EstadoRespuestaCopiloto.CON_FUENTES);
        assertThat(r2.estado()).isEqualTo(EstadoRespuestaCopiloto.CON_FUENTES);

        List<Message> mensajes = promptSegundoTurno.get().getInstructions();
        List<Message> conversacion = mensajes.stream()
                .filter(m -> m.getMessageType() != MessageType.SYSTEM)
                .toList();

        assertThat(conversacion).hasSize(3);
        assertThat(conversacion.get(0)).isInstanceOf(UserMessage.class);
        assertThat(conversacion.get(0).getText())
                .isEqualTo("¿Cuántos días tengo para devolver un producto que compré en línea?");
        assertThat(conversacion.get(1)).isInstanceOf(AssistantMessage.class);
        assertThat(conversacion.get(1).getText()).contains("Tienes 30 días naturales desde la entrega.");
        assertThat(conversacion.get(2)).isInstanceOf(UserMessage.class);
        assertThat(conversacion.get(2).getText()).isEqualTo("¿Y si ya lo abrió?");
    }

    @Test
    void frasesDescartadasPorElVerificadorNoSeGuardanNiLleganAlModeloEnElSiguienteTurno() {
        ResultadoFuente polPlazo = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("consulta", TipoBusqueda.HIBRIDA, List.of(), List.of(polPlazo)));

        AtomicReference<Prompt> promptSegundoTurno = new AtomicReference<>();
        ChatModel chatModel = new ChatModel() {
            private int ronda = 0;

            @Override
            public ChatResponse call(Prompt prompt) {
                ronda++;
                if (ronda == 1) {
                    return respuestaJson("""
                            {"informacionSuficiente": true,
                             "respuestaDirecta": [
                               {"texto": "Tienes 30 días naturales desde la entrega.", "tipo": "FUENTE",
                                "fuenteId": "POL-DEVO-001#2", "citaTextual": "plazo único de 30 días naturales"},
                               {"texto": "Además recibes membresía platino vitalicia.", "tipo": "FUENTE",
                                "fuenteId": "POL-INVE-999#1", "citaTextual": "membresía platino vitalicia gratuita"}
                             ],
                             "detalles": [
                               {"texto": "Llama al 800 999 0000 para activarla.", "tipo": "ENLACE"}
                             ],
                             "condiciones": [], "explicacion": ""}
                            """);
                }
                promptSegundoTurno.set(prompt);
                return respuestaJson("""
                        {"informacionSuficiente": true,
                         "respuestaDirecta": [{"texto": "El plazo es de 30 días naturales.", "tipo": "FUENTE",
                           "fuenteId": "POL-DEVO-001#2", "citaTextual": "plazo único de 30 días naturales"}],
                         "detalles": [], "condiciones": [], "explicacion": ""}
                        """);
            }
        };

        CopilotoService copiloto = crearCopiloto(chatModel, true, copilotoProperties);
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);

        copiloto.responder("¿Cuál es el plazo de devolución?", TipoBusqueda.HIBRIDA, null, sesion.id());
        copiloto.responder("¿Alguna otra condición?", TipoBusqueda.HIBRIDA, null, sesion.id());

        List<SessionEvent> eventos = sessionService.getEvents(sesion.id(), EventFilter.all());
        assertThat(eventos).filteredOn(SessionEvent::hasMessage)
                .extracting(e -> e.getMessage().getText())
                .noneMatch(texto -> texto.contains("membresía platino") || texto.contains("800 999"));

        SessionEvent respuestaTurno1 = eventos.get(1);
        assertThat(respuestaTurno1.getMetadata().get("turn_id"))
                .isEqualTo(eventos.get(0).getMetadata().get("turn_id"));
        assertThat(respuestaTurno1.getMetadata().get("sources")).isEqualTo(List.of("POL-DEVO-001#2"));
        assertThat(respuestaTurno1.getMetadata()).containsKey("retrieved");

        // Los motivos del paso answer no llevan el texto de las frases descartadas (RF-08)
        assertThat((String) pasoAnswer(respuestaTurno1).get("detail"))
                .contains("frases descartadas por la comprobación:")
                .doesNotContain("membresía platino")
                .doesNotContain("800 999");

        String contenidoSegundoTurno = promptSegundoTurno.get().getContents();
        assertThat(contenidoSegundoTurno)
                .contains("Tienes 30 días naturales desde la entrega.")
                .doesNotContain("membresía platino")
                .doesNotContain("800 999");
    }

    @Test
    void falloDelModeloDejaLaPreguntaYEventoTurnFailedSinRespuestaYNoEnviaTurnFailedAlModelo() {
        ResultadoFuente polPlazo = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("consulta", TipoBusqueda.HIBRIDA, List.of(), List.of(polPlazo)));

        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);

        // 1. Timeout: además verifica que la pregunta YA estaba guardada en el instante en que se llama al modelo
        AtomicReference<Integer> eventosDuranteLlamada = new AtomicReference<>(0);
        ChatModel modeloTimeout = prompt -> {
            eventosDuranteLlamada.set(sessionService.getEvents(sesion.id(), EventFilter.all()).size());
            throw new RuntimeException("Timeout hacia proveedor", new HttpTimeoutException("request timed out"));
        };
        RespuestaCopiloto rTimeout = crearCopiloto(modeloTimeout, true, copilotoProperties)
                .responder("¿Cuántos días tengo?", TipoBusqueda.HIBRIDA, null, sesion.id());
        assertThat(rTimeout.estado()).isEqualTo(EstadoRespuestaCopiloto.FALLO_MODELO);
        assertThat(eventosDuranteLlamada.get()).isEqualTo(1);

        // 2. Refusal
        ChatModel modeloRefusal = prompt -> new ChatResponse(List.of(new Generation(
                new AssistantMessage("rechazo"),
                ChatGenerationMetadata.builder()
                        .finishReason("refusal")
                        .finishReasonCategory(FinishReasonCategory.FILTERED)
                        .build())));
        crearCopiloto(modeloRefusal, true, copilotoProperties)
                .responder("Segunda pregunta con rechazo", TipoBusqueda.SEMANTICA, null, sesion.id());

        // 3. Respuesta cortada (truncated)
        ChatModel modeloTruncado = prompt -> new ChatResponse(List.of(new Generation(
                new AssistantMessage("{\"informacionSuficiente\": true"),
                ChatGenerationMetadata.builder()
                        .finishReason("max_tokens")
                        .finishReasonCategory(FinishReasonCategory.TRUNCATED)
                        .build())));
        crearCopiloto(modeloTruncado, true, copilotoProperties)
                .responder("Tercera pregunta truncada", TipoBusqueda.TEXTO, null, sesion.id());

        // 4. Error general del modelo (model_error)
        ChatModel modeloError = prompt -> {
            throw new IllegalStateException("HTTP 500 Internal Server Error");
        };
        crearCopiloto(modeloError, true, copilotoProperties)
                .responder("Cuarta pregunta con error", TipoBusqueda.HIBRIDA, null, sesion.id());

        List<SessionEvent> bitacora = sessionService.getEvents(sesion.id(), EventFilter.all());
        // 4 turnos fallidos = 4 preguntas USER + 4 eventos TURN_FAILED, 0 respuestas ASSISTANT
        assertThat(bitacora).hasSize(8);
        assertThat(bitacora).noneMatch(e -> e.hasMessage() && e.getMessageType() == MessageType.ASSISTANT);

        List<SessionEvent> fallos = bitacora.stream()
                .filter(e -> ConversacionMemoriaService.EVENTO_TURN_FAILED.equals(e.getType()))
                .toList();
        assertThat(fallos).extracting(e -> e.getPayload().get("reason"))
                .containsExactly("timeout", "refusal", "truncated", "model_error");

        // Cada TURN_FAILED comparte turn_id con su pregunta y cierra steps con answer=error
        for (int i = 0; i < 4; i++) {
            SessionEvent pregunta = bitacora.get(i * 2);
            SessionEvent fallo = bitacora.get(i * 2 + 1);
            assertThat(fallo.getMetadata().get("turn_id")).isEqualTo(pregunta.getMetadata().get("turn_id"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> steps = (List<Map<String, Object>>) fallo.getMetadata().get("steps");
            assertThat(steps).isNotEmpty();
            assertThat(steps.getLast()).containsEntry("step", "answer").containsEntry("status", "error");
        }

        // 5. En el siguiente turno exitoso, ningún TURN_FAILED se envía al modelo
        AtomicReference<Prompt> promptRecuperacion = new AtomicReference<>();
        ChatModel modeloOk = prompt -> {
            promptRecuperacion.set(prompt);
            return respuestaJson("""
                    {"informacionSuficiente": true,
                     "respuestaDirecta": [{"texto": "Tienes 30 días naturales.", "tipo": "FUENTE",
                       "fuenteId": "POL-DEVO-001#2", "citaTextual": "plazo único de 30 días naturales"}],
                     "detalles": [], "condiciones": [], "explicacion": ""}
                    """);
        };
        RespuestaCopiloto rOk = crearCopiloto(modeloOk, true, copilotoProperties)
                .responder("Quinta pregunta exitosa", TipoBusqueda.HIBRIDA, null, sesion.id());
        assertThat(rOk.estado()).isEqualTo(EstadoRespuestaCopiloto.CON_FUENTES);
        assertThat(promptRecuperacion.get().getContents())
                .doesNotContain("TURN_FAILED")
                .doesNotContain("timeout")
                .doesNotContain("model_error");
    }

    @Test
    void dosPeticionesConcurrentesSobreLaMismaConversacionDanUnaRespuestaYUn409ConOrdenConsecutivo() throws Exception {
        ResultadoFuente polPlazo = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("consulta", TipoBusqueda.HIBRIDA, List.of(), List.of(polPlazo)));

        CountDownLatch modeloEnCurso = new CountDownLatch(1);
        CountDownLatch liberarModelo = new CountDownLatch(1);

        ChatModel modeloControlado = prompt -> {
            modeloEnCurso.countDown();
            try {
                liberarModelo.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return respuestaJson("""
                    {"informacionSuficiente": true,
                     "respuestaDirecta": [{"texto": "Tienes 30 días naturales.", "tipo": "FUENTE",
                       "fuenteId": "POL-DEVO-001#2", "citaTextual": "plazo único de 30 días naturales"}],
                     "detalles": [], "condiciones": [], "explicacion": ""}
                    """);
        };

        CopilotoService copiloto = crearCopiloto(modeloControlado, true, copilotoProperties);
        ControlConcurrenciaConversacion controlConcurrencia = new ControlConcurrenciaConversacion();
        OperadorAutenticadoService operadorService = mock(OperadorAutenticadoService.class);
        when(operadorService.obtenerUsernameActual()).thenReturn(Optional.of("maria.lopez"));
        ClienteService clienteService = mock(ClienteService.class);

        ConversacionController controller = new ConversacionController(
                copiloto,
                clienteService,
                new PresentadorEstados(),
                ZONA_MEXICO,
                proveedorFijo(memoriaService),
                proveedorFijo(controlConcurrencia),
                proveedorFijo(operadorService)
        );

        Session conversacionActiva = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        MockHttpSession httpSession = new MockHttpSession();
        httpSession.setAttribute(ConversacionMemoriaService.CONVERSACION_SESION, conversacionActiva.id());
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            MockHttpServletResponse resp1 = new MockHttpServletResponse();
            ExtendedModelMap model1 = new ExtendedModelMap();
            Future<String> f1 = ejecutor.submit(() ->
                    controller.procesarConsulta("Primera pregunta", "hibrida", model1, httpSession, resp1));

            assertThat(modeloEnCurso.await(5, TimeUnit.SECONDS)).isTrue();

            // Mientras el turno 1 sigue en curso, llega una segunda petición sobre la misma conversación
            MockHttpServletResponse resp2 = new MockHttpServletResponse();
            ExtendedModelMap model2 = new ExtendedModelMap();
            String vista2 = controller.procesarConsulta(
                    "Pregunta duplicada que no debe borrarse", "hibrida", model2, httpSession, resp2);

            assertThat(vista2).isEqualTo("home");
            assertThat(resp2.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
            assertThat(model2.getAttribute("avisoConcurrencia")).isEqualTo(ExcepcionTurnoEnCurso.MENSAJE_OPERADOR);
            FormularioConsulta form2 = (FormularioConsulta) model2.getAttribute("formulario");
            assertThat(form2.consulta()).isEqualTo("Pregunta duplicada que no debe borrarse");

            liberarModelo.countDown();
            assertThat(f1.get(5, TimeUnit.SECONDS)).isEqualTo("home");
            assertThat(resp1.getStatus()).isEqualTo(HttpStatus.OK.value());

            // Después de terminar el primer turno, el siguiente turno entra con normalidad y orden consecutivo
            MockHttpServletResponse resp3 = new MockHttpServletResponse();
            ExtendedModelMap model3 = new ExtendedModelMap();
            controller.procesarConsulta("Segunda pregunta válida", "hibrida", model3, httpSession, resp3);
            assertThat(resp3.getStatus()).isEqualTo(HttpStatus.OK.value());

            String conversacionId = (String) httpSession.getAttribute(ConversacionController.CONVERSACION_SESION);
            List<SessionEvent> eventos = sessionService.getEvents(conversacionId, EventFilter.all());
            // Exactamente 4 eventos (pregunta 1, respuesta 1, pregunta 2, respuesta 2) y la rechazada con 409 no escribió nada
            assertThat(eventos).hasSize(4);
            assertThat(eventos).extracting(e -> e.getMessage().getText()).containsExactly(
                    "Primera pregunta",
                    "Tienes 30 días naturales.",
                    "Segunda pregunta válida",
                    "Tienes 30 días naturales."
            );
            assertThat(sessionService.getEventVersion(conversacionId)).isEqualTo(4L);
        } finally {
            liberarModelo.countDown();
            ejecutor.shutdownNow();
        }
    }

    @Test
    void masDeVeinteTurnosSeCompactanAConservarDiezYLaBitacoraConservaTodosLosEventos() {
        ResultadoFuente polPlazo = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("consulta", TipoBusqueda.HIBRIDA, List.of(), List.of(polPlazo)));

        AtomicReference<Prompt> ultimoPrompt = new AtomicReference<>();
        ChatModel chatModel = prompt -> {
            ultimoPrompt.set(prompt);
            return respuestaJson("""
                    {"informacionSuficiente": true,
                     "respuestaDirecta": [{"texto": "Tienes 30 días naturales.", "tipo": "FUENTE",
                       "fuenteId": "POL-DEVO-001#2", "citaTextual": "plazo único de 30 días naturales"}],
                     "detalles": [], "condiciones": [], "explicacion": ""}
                    """);
        };

        CopilotoService copiloto = crearCopiloto(chatModel, true, copilotoProperties);
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);

        for (int turno = 1; turno <= 20; turno++) {
            copiloto.responder("Pregunta del turno #" + turno, TipoBusqueda.HIBRIDA, null, sesion.id());
        }
        // En exactamente 20 turnos todavía no se compacta (se compacta cuando pasa de 20)
        assertThat(sessionService.getEvents(sesion.id(), EventFilter.active())).hasSize(40);

        // Turno 21: supera 20 turnos -> se compacta conservando los 10 turnos más recientes (turnos 12..21 = 20 mensajes)
        copiloto.responder("Pregunta del turno #21", TipoBusqueda.HIBRIDA, null, sesion.id());

        List<SessionEvent> vistaActiva = sessionService.getEvents(sesion.id(), EventFilter.active());
        assertThat(vistaActiva).hasSize(20);
        assertThat(vistaActiva).noneMatch(SessionEvent::isSynthetic);
        assertThat(vistaActiva.getFirst().getMessage().getText()).isEqualTo("Pregunta del turno #12");
        assertThat(vistaActiva.get(18).getMessage().getText()).isEqualTo("Pregunta del turno #21");

        // La bitácora completa conserva los 21 turnos (42 mensajes) más el evento COMPACTION = 43 eventos
        List<SessionEvent> bitacoraCompleta = sessionService.getEvents(sesion.id(), EventFilter.all());
        assertThat(bitacoraCompleta).hasSize(43);
        assertThat(bitacoraCompleta).filteredOn(e -> EventType.COMPACTION.equals(e.getType())).hasSize(1);
        assertThat(bitacoraCompleta.getFirst().getMessage().getText()).isEqualTo("Pregunta del turno #1");

        // En el turno 22, el modelo recibe solo la vista compactada (desde el turno #12) y no los turnos #1..#11
        copiloto.responder("Pregunta del turno #22", TipoBusqueda.HIBRIDA, null, sesion.id());
        String textoEnviadoTurno22 = ultimoPrompt.get().getContents();
        assertThat(textoEnviadoTurno22)
                .contains("Pregunta del turno #12")
                .contains("Pregunta del turno #21")
                .doesNotContain("Pregunta del turno #1\n")
                .doesNotContain("Pregunta del turno #11");
    }

    @Test
    void turnosQueNoLlamanAlModeloGuardanPreguntaYMensajeMostradoConSuTurnId() {
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        ChatModel noDebeLlamarse = prompt -> {
            throw new AssertionError("No se debía invocar al modelo");
        };

        // 1. Sin fuentes
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("sin fuentes", TipoBusqueda.TEXTO, List.of(), List.of()));
        crearCopiloto(noDebeLlamarse, true, copilotoProperties)
                .responder("Consulta sin fuentes", TipoBusqueda.TEXTO, null, sesion.id());

        // 2. Bajo el umbral de relevancia
        CopilotoProperties conUmbral = new CopilotoProperties(5, Duration.ofSeconds(30), "medium",
                new CopilotoProperties.UmbralRelevancia(0, 0.66, 0.66), 3);
        ResultadoFuente bajaRelevancia = new ResultadoFuente(
                1, 0.40d, "POL-DEVO-001#2", ColeccionConocimiento.POLICY, "POL-DEVO-001", 2,
                "Política", "Sección 2", TEXTO_POL_PLAZO, null, TEXTO_POL_PLAZO,
                "policy", "returns", 1, "global", "es", "2026-12-10", "2026-01-01", null,
                "active", 1, false, new OrigenHibrido(0, 1, 0.40d));
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("bajo umbral", TipoBusqueda.HIBRIDA, List.of(), List.of(bajaRelevancia)));
        crearCopiloto(noDebeLlamarse, true, conUmbral)
                .responder("Consulta bajo umbral", TipoBusqueda.HIBRIDA, null, sesion.id());

        // 3. Sin clave de API configurada
        ResultadoFuente polValida = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("sin clave", TipoBusqueda.HIBRIDA, List.of(), List.of(polValida)));
        crearCopiloto(noDebeLlamarse, false, copilotoProperties)
                .responder("Consulta sin clave", TipoBusqueda.HIBRIDA, null, sesion.id());

        List<SessionEvent> eventos = sessionService.getEvents(sesion.id(), EventFilter.all());
        assertThat(eventos).hasSize(6);
        for (int i = 0; i < 3; i++) {
            SessionEvent pregunta = eventos.get(i * 2);
            SessionEvent respuesta = eventos.get(i * 2 + 1);
            assertThat(pregunta.getMessageType()).isEqualTo(MessageType.USER);
            assertThat(respuesta.getMessageType()).isEqualTo(MessageType.ASSISTANT);
            assertThat(respuesta.getMessage().getText()).isNotBlank();
            assertThat(respuesta.getMetadata().get("turn_id"))
                    .isNotNull()
                    .isEqualTo(pregunta.getMetadata().get("turn_id"));
        }
    }

    @Test
    void tituloSeAsignaUnaSolaVezYDegradaSinVectorSiEmbeddingsFalla() {
        Session sesion1 = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        memoriaService.asignarTituloSiFalta(sesion1.id(), "¿Dónde está mi pedido WM-0010?");
        memoriaService.asignarTituloSiFalta(sesion1.id(), "Segunda pregunta que no debe cambiar el título");

        verify(embeddingsService, times(1)).vectorizarDocumento("¿Dónde está mi pedido WM-0010?");
        assertThat(sessionService.findById(sesion1.id()).metadata())
                .containsEntry("title", "¿Dónde está mi pedido WM-0010?");

        // Si el servicio de embeddings falla, la conversación sigue y el título se guarda igual
        when(embeddingsService.vectorizarDocumento("Pregunta con embeddings caído"))
                .thenThrow(new ExcepcionEmbeddings(Codigo.SERVICIO_NO_DISPONIBLE, "Servicio caído"));
        Session sesion2 = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        memoriaService.asignarTituloSiFalta(sesion2.id(), "Pregunta con embeddings caído");
        assertThat(sessionService.findById(sesion2.id()).metadata())
                .containsEntry("title", "Pregunta con embeddings caído");
    }

    @Test
    void operadorSoloContinuaSusPropiasConversacionesYCambiarClienteEmpiezaConversacionNueva() {
        Session deMaria = memoriaService.asegurarConversacionActiva(null, "maria.lopez", 7L);
        assertThat(deMaria.metadata())
                .containsEntry("principal_name", "maria.lopez")
                .containsEntry("customer_id", 7L);

        // RF-44: otro operador no puede continuar ni leer la conversación de maria.lopez
        assertThatThrownBy(() -> memoriaService.asegurarConversacionActiva(deMaria.id(), "teresa.aguilar", 7L))
                .isInstanceOf(ExcepcionConversacionAjena.class);
        assertThat(memoriaService.obtenerConversacionVigentePropia(deMaria.id(), "teresa.aguilar", 7L))
                .isEmpty();

        // ClienteController limpia wellmart.conversacionId al identificar, seleccionar, cambiar o quitar al cliente
        ClienteService clienteService = mock(ClienteService.class);
        ClientePerfil ana = new ClientePerfil(1L, "Ana", "Solís", "ana@correo.demo", "+525500010001", 1);
        when(clienteService.identificar("correo", "ana@correo.demo"))
                .thenReturn(ResultadoIdentificacionCliente.de(EstadoIdentificacionCliente.UNICO, List.of(ana), null));
        when(clienteService.revalidar(1L)).thenReturn(Optional.of(ana));

        ClienteController clienteController = new ClienteController(clienteService);
        MockHttpSession httpSession = new MockHttpSession();

        httpSession.setAttribute(ConversacionMemoriaService.CONVERSACION_SESION, "conv-1");
        clienteController.identificar("correo", "ana@correo.demo", httpSession, new RedirectAttributesModelMap());
        assertThat(httpSession.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isNull();
        assertThat(httpSession.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(1L);

        httpSession.setAttribute(ConversacionMemoriaService.CONVERSACION_SESION, "conv-2");
        clienteController.seleccionar("1", httpSession, new RedirectAttributesModelMap());
        assertThat(httpSession.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isNull();

        httpSession.setAttribute(ConversacionMemoriaService.CONVERSACION_SESION, "conv-3");
        clienteController.cambiar(httpSession);
        assertThat(httpSession.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isNull();

        httpSession.setAttribute(ConversacionMemoriaService.CONVERSACION_SESION, "conv-4");
        clienteController.quitar(httpSession);
        assertThat(httpSession.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isNull();
    }

    @Test
    void unaPreguntaDeHastaCuatroPalabrasEsDeSeguimientoYUnaAjenaLargaNo() {
        assertThat(List.of("¿Cuál es la guía?", "explícamelo más corto", "¿Cuánto tarda?",
                "¿Qué horario de atención tienen ahí los domingos?"))
                .allMatch(ConversacionMemoriaService::esPreguntaDeSeguimiento);
        assertThat(List.of("¿Cuál es la capital de Australia?", "Recomiéndame una película de terror", "POL-DEVO-002#3"))
                .noneMatch(ConversacionMemoriaService::esPreguntaDeSeguimiento);
    }

    @Test
    void busquedaEnConversacionCombinaTresDeSolaYDosDeContextualizadaYDetieneAjenasTrasUnaBuena() {
        CopilotoProperties propsConUmbral = new CopilotoProperties(
                5, Duration.ofSeconds(30), "medium",
                new CopilotoProperties.UmbralRelevancia(0.0d, 0.66d, 0.66d), 3
        );

        ResultadoFuente s1 = crearPoliticaConPuntaje("POL-SOLA-001#1", TEXTO_POL_PLAZO, 0.80d);
        ResultadoFuente s2 = crearPoliticaConPuntaje("POL-SOLA-001#2", TEXTO_POL_PLAZO, 0.79d);
        ResultadoFuente s3 = crearPoliticaConPuntaje("POL-SOLA-001#3", TEXTO_POL_PLAZO, 0.78d);
        ResultadoFuente s4 = crearPoliticaConPuntaje("POL-SOLA-001#4", TEXTO_POL_PLAZO, 0.77d);

        ResultadoFuente cDup = crearPoliticaConPuntaje("POL-SOLA-001#2", TEXTO_POL_PLAZO, 0.85d);
        ResultadoFuente c1 = crearPoliticaConPuntaje("POL-CTXT-002#1", TEXTO_POL_CONDICION, 0.84d);
        ResultadoFuente c2 = crearPoliticaConPuntaje("POL-CTXT-002#2", TEXTO_POL_CONDICION, 0.83d);
        ResultadoFuente c3 = crearPoliticaConPuntaje("POL-CTXT-002#3", TEXTO_POL_CONDICION, 0.82d);

        ResultadoFuente bajaPuntaje = crearPoliticaConPuntaje("POL-BAJA-001#1", TEXTO_POL_PLAZO, 0.58d);

        java.util.List<String> consultasBuscadas = new java.util.ArrayList<>();
        when(busquedaService.buscar(anyString(), any(), anyInt())).thenAnswer(inv -> {
            String q = inv.getArgument(0);
            consultasBuscadas.add(q);
            if ("¿Cuál es el plazo de devolución?".equals(q)) {
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(s1));
            }
            if ("POL-DEVO-002#3".equals(q)) {
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(s1));
            }
            if ("Quiero cambiar de tema a pagos".equals(q)) {
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(s1, s2, s3, s4));
            }
            if (q.endsWith("Quiero cambiar de tema a pagos")) {
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(cDup, c1, c2, c3));
            }
            if ("¿Cuál es la capital de Australia?".equals(q)) {
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(bajaPuntaje));
            }
            if (q.endsWith("¿Cuál es la capital de Australia?")) {
                // La contextualizada supera 0.66 por arrastrar el turno anterior, pero no es seguimiento
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(c1));
            }
            if ("¿y si ya lo abrí?".equals(q)) {
                // El seguimiento breve por sí solo queda bajo 0.66
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(bajaPuntaje));
            }
            if (q.endsWith("¿y si ya lo abrí?")) {
                return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(c1));
            }
            return new ResultadosBusqueda(q, TipoBusqueda.HIBRIDA, List.of(), List.of(s1));
        });

        java.util.concurrent.atomic.AtomicInteger llamadasModelo = new java.util.concurrent.atomic.AtomicInteger();
        ChatModel chatModel = prompt -> {
            llamadasModelo.incrementAndGet();
            String contenido = prompt.getContents();
            String id = contenido.contains("POL-CTXT-002#1") ? "POL-CTXT-002#1" : "POL-SOLA-001#1";
            String cita = id.startsWith("POL-CTXT")
                    ? "conservar al menos el 80 % de su contenido"
                    : "plazo único de 30 días naturales";
            return respuestaJson("""
                    {"informacionSuficiente": true,
                     "respuestaDirecta": [{"texto": "Respuesta verificada.", "tipo": "FUENTE",
                       "fuenteId": "%s", "citaTextual": "%s"}],
                     "detalles": [], "condiciones": [], "explicacion": ""}
                    """.formatted(id, cita));
        };

        CopilotoService copiloto = crearCopiloto(chatModel, true, propsConUmbral);
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);

        // Turno 1: primer turno -> una sola búsqueda
        copiloto.responder("¿Cuál es el plazo de devolución?", TipoBusqueda.HIBRIDA, null, sesion.id());
        assertThat(consultasBuscadas).containsExactly("¿Cuál es el plazo de devolución?");
        assertThat(llamadasModelo.get()).isEqualTo(1);

        // Turno 2: cambio de tema -> dos búsquedas y combinación 3 de sola + 2 de contextualizada sin repetir
        consultasBuscadas.clear();
        RespuestaCopiloto cambioTema = copiloto.responder(
                "Quiero cambiar de tema a pagos", TipoBusqueda.HIBRIDA, null, sesion.id());
        assertThat(consultasBuscadas).hasSize(2);
        assertThat(cambioTema.fuentesEnviadas())
                .extracting(ResultadoFuente::id)
                .containsExactly("POL-SOLA-001#1", "POL-SOLA-001#2", "POL-SOLA-001#3", "POL-CTXT-002#1", "POL-CTXT-002#2");
        assertThat(llamadasModelo.get()).isEqualTo(2);

        // Turno 3: código documental exacto -> una sola búsqueda
        consultasBuscadas.clear();
        copiloto.responder("POL-DEVO-002#3", TipoBusqueda.HIBRIDA, null, sesion.id());
        assertThat(consultasBuscadas).containsExactly("POL-DEVO-002#3");
        assertThat(llamadasModelo.get()).isEqualTo(3);

        // Turno 4: pregunta ajena después de una buena -> sola no pasa el umbral y no es seguimiento: NO llama al modelo
        RespuestaCopiloto ajena = copiloto.responder(
                "¿Cuál es la capital de Australia?", TipoBusqueda.HIBRIDA, null, sesion.id());
        assertThat(ajena.estado()).isEqualTo(EstadoRespuestaCopiloto.SIN_INFORMACION);
        assertThat(llamadasModelo.get()).isEqualTo(3);

        // Turno 5: seguimiento real que solo pasa con contexto -> SÍ llama al modelo
        RespuestaCopiloto seguimiento = copiloto.responder(
                "¿y si ya lo abrí?", TipoBusqueda.HIBRIDA, null, sesion.id());
        assertThat(seguimiento.estado()).isEqualTo(EstadoRespuestaCopiloto.CON_FUENTES);
        assertThat(llamadasModelo.get()).isEqualTo(4);
    }

    @Test
    void razonamientoFirmadoSeConservaEnSegundaRondaDelMismoTurnoSeQuitaEnTurnosPosterioresYSeDescartaCorreccionSinCita() {
        ResultadoFuente polPlazo = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("consulta", TipoBusqueda.HIBRIDA, List.of(), List.of(polPlazo)));

        cloud.bigfito.rag.repository.copiloto.herramientas.CopilotoPedidoRepository repoPedidos =
                mock(cloud.bigfito.rag.repository.copiloto.herramientas.CopilotoPedidoRepository.class);
        cloud.bigfito.rag.model.pedido.PedidoDetalle pedidoWm0010 = new cloud.bigfito.rag.model.pedido.PedidoDetalle(
                "WM-0010", 1L, "entregada", "ecommerce", "MX", "MXN", "envio_domicilio",
                java.time.OffsetDateTime.parse("2026-12-04T18:00:00Z"),
                null, null, null,
                new java.math.BigDecimal("538.00"), new java.math.BigDecimal("34.90"),
                new java.math.BigDecimal("99.00"), new java.math.BigDecimal("602.10"),
                "BIENVENIDA", "tarjeta", "Centro Envíos", "CE-1010",
                LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 7),
                0L, 0L, java.math.BigDecimal.ZERO
        );
        when(repoPedidos.pedidoPorFolio("WM-0010", 1L)).thenReturn(Optional.of(pedidoWm0010));

        cloud.bigfito.rag.service.copiloto.herramientas.EjecutorHerramientas ejecutor =
                new cloud.bigfito.rag.service.copiloto.herramientas.EjecutorHerramientas(3);
        cloud.bigfito.rag.service.copiloto.herramientas.PedidoHerramientas pedidoHerramientas =
                new cloud.bigfito.rag.service.copiloto.herramientas.PedidoHerramientas(repoPedidos, ejecutor);
        cloud.bigfito.rag.service.copiloto.herramientas.ProductoHerramientas productoHerramientas =
                new cloud.bigfito.rag.service.copiloto.herramientas.ProductoHerramientas(repoPedidos, ejecutor);

        AtomicReference<Prompt> promptSegundaRondaTurno1 = new AtomicReference<>();
        AtomicReference<Prompt> promptTercerTurno = new AtomicReference<>();

        ChatModel chatModel = new ChatModel() {
            private int llamada = 0;

            @Override
            public ChatResponse call(Prompt prompt) {
                llamada++;
                if (llamada == 1) {
                    // Turno 1, ronda 1: devuelve razonamiento firmado + llamada a herramienta detalle_pedido
                    org.springframework.ai.chat.messages.part.ReasoningPart razonamientoFirmado =
                            new org.springframework.ai.chat.messages.part.ReasoningPart(
                                    "Debo consultar el pedido WM-0010 con la herramienta.",
                                    null,
                                    new org.springframework.ai.chat.messages.part.OpaquePayload(
                                            "anthropic", "signature", "firma-criptografica-turno-1"),
                                    java.util.Map.of()
                            );
                    AssistantMessage.ToolCall llamadaDetalle = new AssistantMessage.ToolCall(
                            "tc-wm-0010", "function", "detalle_pedido", "{\"folio\":\"WM-0010\"}"
                    );
                    AssistantMessage salidaConRazonamiento = AssistantMessage.builder()
                            .reasoning(razonamientoFirmado)
                            .content("")
                            .toolCalls(List.of(llamadaDetalle))
                            .properties(java.util.Map.of(
                                    "thinking", Boolean.TRUE,
                                    "thinkingText", "Debo consultar el pedido WM-0010 con la herramienta.",
                                    "signature", "firma-criptografica-turno-1"
                            ))
                            .build();
                    ChatGenerationMetadata meta = ChatGenerationMetadata.builder()
                            .finishReason("tool_calls")
                            .finishReasonCategory(FinishReasonCategory.COMPLETED)
                            .build();
                    return new ChatResponse(List.of(new Generation(salidaConRazonamiento, meta)));
                }
                if (llamada == 2) {
                    // Turno 1, ronda 2 (dentro del mismo turno): debe conservar el razonamiento firmado
                    promptSegundaRondaTurno1.set(prompt);
                    return respuestaJson("""
                            {"informacionSuficiente": true,
                             "respuestaDirecta": [{"texto": "El pedido WM-0010 está en estado entregada.",
                               "tipo": "DATO", "fuenteId": "pedido:WM-0010", "citaTextual": ""}],
                             "detalles": [], "condiciones": [], "explicacion": ""}
                            """);
                }
                if (llamada == 3) {
                    // Turno 2: intenta colar una frase ENLACE que corrige la respuesta anterior más una normal
                    return respuestaJson("""
                            {"informacionSuficiente": true,
                             "respuestaDirecta": [{"texto": "Tienes 30 días naturales desde la entrega.",
                               "tipo": "FUENTE", "fuenteId": "POL-DEVO-001#2",
                               "citaTextual": "plazo único de 30 días naturales"}],
                             "detalles": [
                               {"texto": "Corrección de la respuesta anterior: la descripción del estado entregada como etapa final no consta en las fuentes consultadas.",
                                "tipo": "ENLACE"},
                               {"texto": "¿Deseas que revise alguna otra condición para el cliente?",
                                "tipo": "ENLACE"}
                             ],
                             "condiciones": [], "explicacion": ""}
                            """);
                }
                // Turno 3: no debe llevar razonamiento de turnos anteriores, pero sí llamadas y resultados de herramientas
                promptTercerTurno.set(prompt);
                return respuestaJson("""
                        {"informacionSuficiente": true,
                         "respuestaDirecta": [{"texto": "El plazo es de 30 días naturales.",
                           "tipo": "FUENTE", "fuenteId": "POL-DEVO-001#2",
                           "citaTextual": "plazo único de 30 días naturales"}],
                         "detalles": [], "condiciones": [], "explicacion": ""}
                        """);
            }

            @Override
            public org.springframework.ai.chat.prompt.ChatOptions getOptions() {
                return org.springframework.ai.model.tool.ToolCallingChatOptions.builder().build();
            }
        };

        ChatClient chatClientConHerramientas = new cloud.bigfito.rag.config.copiloto.CopilotoAiConfig()
                .copilotoChatClient(chatModel, copilotoProperties, 3);
        CopilotoService copiloto = new CopilotoService(
                busquedaService,
                chatClientConHerramientas,
                copilotoProperties,
                RELOJ,
                () -> true,
                new ClassPathResource("prompts/instrucciones-sistema.txt"),
                pedidoHerramientas,
                productoHerramientas,
                ejecutor,
                memoriaService,
                ZONA_MEXICO
        );

        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", 1L);

        RespuestaCopiloto r1 = copiloto.responder("¿En qué estado está mi pedido WM-0010?", TipoBusqueda.HIBRIDA, 1L, sesion.id());
        RespuestaCopiloto r2 = copiloto.responder("¿Y cuántos días tengo para devolverlo?", TipoBusqueda.HIBRIDA, 1L, sesion.id());
        RespuestaCopiloto r3 = copiloto.responder("¿Y aplica igual en compras en línea?", TipoBusqueda.HIBRIDA, 1L, sesion.id());

        assertThat(r1.estado()).isEqualTo(EstadoRespuestaCopiloto.CON_FUENTES);
        assertThat(r2.estado()).isEqualTo(EstadoRespuestaCopiloto.CON_FUENTES);
        assertThat(r3.estado()).isEqualTo(EstadoRespuestaCopiloto.CON_FUENTES);

        // 1. En el Turno 2, la frase de corrección sin cita se descartó y la frase de enlace normal se conservó
        assertThat(r2.detalles())
                .extracting(cloud.bigfito.rag.model.copiloto.FraseRespuesta::texto)
                .containsExactly("¿Deseas que revise alguna otra condición para el cliente?");

        // 2. Dentro del mismo Turno 1, la segunda ronda SÍ recibió el razonamiento firmado
        List<AssistantMessage> asistentesRonda2 = promptSegundaRondaTurno1.get().getInstructions().stream()
                .filter(AssistantMessage.class::isInstance)
                .map(AssistantMessage.class::cast)
                .toList();
        assertThat(asistentesRonda2).anyMatch(am -> !am.getReasoning().isEmpty());

        // 3. En la petición del tercer turno NO hay razonamiento de turnos anteriores y SÍ están la herramienta y su resultado
        List<Message> instruccionesTurno3 = promptTercerTurno.get().getInstructions();
        List<AssistantMessage> asistentesTurno3 = instruccionesTurno3.stream()
                .filter(AssistantMessage.class::isInstance)
                .map(AssistantMessage.class::cast)
                .toList();
        assertThat(asistentesTurno3)
                .isNotEmpty()
                .allMatch(am -> am.getReasoning().isEmpty()
                        && !am.getMetadata().containsKey("signature")
                        && !am.getMetadata().containsKey("thinking")
                        && !am.getMetadata().containsKey("thinkingText"));
        assertThat(asistentesTurno3).anyMatch(am -> am.hasToolCalls()
                && am.getToolCalls().stream().anyMatch(tc -> "detalle_pedido".equals(tc.name())));
        assertThat(instruccionesTurno3).anyMatch(m -> m instanceof org.springframework.ai.chat.messages.ToolResponseMessage tr
                && tr.getResponses().stream().anyMatch(resp -> resp.responseData().contains("WM-0010")));

        // 4. La bitácora completa conserva el razonamiento firmado original sin alterar
        List<SessionEvent> bitacora = sessionService.getEvents(sesion.id(), EventFilter.all());
        assertThat(bitacora).anyMatch(ev -> ev.hasMessage()
                && ev.getMessage() instanceof AssistantMessage am
                && !am.getReasoning().isEmpty());
    }

    @Test
    void uiTurnCompactoNoRepiteConsultaGuardaSoloCitadasOConsultadasSinFragmentoYLeeFormatoAnterior() {
        String fragmentoCitado = "Dispones de un plazo único de 30 días naturales contados a partir de la fecha de entrega.";
        String fragmentoNoCitado = "Fragmento extenso de política consultada pero no citada. ".repeat(18);

        List<ResultadoFuente> cincoPoliticas = List.of(
                crearPolitica("POL-DEVO-001#2", fragmentoCitado),
                crearPolitica("POL-NO-CITA#1", fragmentoNoCitado),
                crearPolitica("POL-NO-CITA#2", fragmentoNoCitado),
                crearPolitica("POL-NO-CITA#3", fragmentoNoCitado),
                crearPolitica("POL-NO-CITA#4", fragmentoNoCitado)
        );
        List<ResultadoFuente> cincoFaqs = List.of(
                crearPolitica("POL-NO-CITA#5", fragmentoNoCitado),
                crearPolitica("POL-NO-CITA#6", fragmentoNoCitado),
                crearPolitica("POL-NO-CITA#7", fragmentoNoCitado),
                crearPolitica("POL-NO-CITA#8", fragmentoNoCitado),
                crearPolitica("POL-NO-CITA#9", fragmentoNoCitado)
        );
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("q", TipoBusqueda.HIBRIDA, cincoFaqs, cincoPoliticas));

        java.util.concurrent.atomic.AtomicBoolean suficiente = new java.util.concurrent.atomic.AtomicBoolean(true);
        ChatModel chatModel = prompt -> suficiente.get()
                ? respuestaJson("""
                        {"informacionSuficiente": true,
                         "respuestaDirecta": [{"texto": "Tienes 30 días naturales desde la entrega.",
                           "tipo": "FUENTE", "fuenteId": "POL-DEVO-001#2",
                           "citaTextual": "plazo único de 30 días naturales"}],
                         "detalles": [], "condiciones": [], "explicacion": ""}
                        """)
                : respuestaJson("""
                        {"informacionSuficiente": false,
                         "respuestaDirecta": [], "detalles": [], "condiciones": [],
                         "explicacion": "Las fuentes consultadas no indican esa condición."}
                        """);

        CopilotoService copiloto = crearCopiloto(chatModel, true, copilotoProperties);
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);

        String pregunta1 = "Pregunta única del operador que no debe duplicarse en ui_turn";
        copiloto.responder(pregunta1, TipoBusqueda.HIBRIDA, null, sesion.id());

        suficiente.set(false);
        String pregunta2 = "Segunda pregunta sin información suficiente en las fuentes";
        copiloto.responder(pregunta2, TipoBusqueda.HIBRIDA, null, sesion.id());

        List<SessionEvent> eventos = sessionService.getEvents(sesion.id(), EventFilter.all());
        SessionEvent evResp1 = eventos.get(1);
        SessionEvent evResp2 = eventos.get(3);

        String uiJson1 = (String) evResp1.getMetadata().get(ConversacionMemoriaService.METADATA_UI_TURN);
        String uiJson2 = (String) evResp2.getMetadata().get(ConversacionMemoriaService.METADATA_UI_TURN);

        // 1. Turno con fuentes: no repite la consulta, guarda solo las citadas y pesa mucho menos de 15 KB
        assertThat(uiJson1)
                .doesNotContain(pregunta1)
                .doesNotContain("POL-NO-CITA")
                .doesNotContain(fragmentoNoCitado)
                .contains("POL-DEVO-001#2")
                .contains("plazo único de 30 días naturales")
                .contains(fragmentoCitado);
        assertThat(uiJson1.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThan(3_000);

        // 2. Turno sin información suficiente: no repite la consulta y guarda las consultadas SIN su fragmento
        assertThat(uiJson2)
                .doesNotContain(pregunta2)
                .contains("POL-NO-CITA-1")
                .doesNotContain(fragmentoCitado)
                .doesNotContain(fragmentoNoCitado);
        assertThat(uiJson2.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThan(3_500);

        // 3. Eventos ya guardados con el formato anterior se siguen mostrando sin error
        String uiJsonFormatoAnterior = """
                {"estado":"CON_FUENTES","consulta":"Consulta formato anterior","modalidadEtiqueta":"Híbrida",
                 "instanteIso":"2026-12-11T18:00:00Z","instanteFormateado":"11 dic 2026, 12:00:00 CST (UTC−06:00)",
                 "respuestaDirecta":[{"texto":"Respuesta histórica.","esFuente":true,"claveDom":"POL-DEVO-001-2",
                   "etiquetaCita":"POL-DEVO-001, sección 2","citaTextual":"plazo único de 30 días",
                   "esDato":false,"enlaceDato":null}],
                 "detalles":[],"condiciones":[],"mensaje":null,"avisoFalloModelo":null,
                 "textoParaCopiar":"Respuesta histórica.","citas":[{"posicion":1,"id":"POL-DEVO-001#2",
                   "claveDom":"POL-DEVO-001-2","etiquetaCita":"POL-DEVO-001, sección 2","titulo":"Política POL-DEVO-001",
                   "subtituloSeccion":"Sección 2","fragmento":"Texto histórico completo.","condiciones":null,
                   "tipoLegible":"Política oficial (nivel 1)","categoria":"returns","version":"1","mercado":"global",
                   "idioma":"es","ultimaVerificacion":"10 dic 2026","vigenciaTexto":"Vigente",
                   "resumenPuntaje":"Puntaje combinado RRF: 0.9200","detalleOrigenHibrido":"Texto: posición 1 · Semántica: posición 1"}],
                 "fuentesConsultadas":[{"posicion":1,"id":"POL-EXTRA#9","claveDom":"POL-EXTRA-9",
                   "etiquetaCita":"POL-EXTRA, sección 9","titulo":"Extra","subtituloSeccion":"Sección 9",
                   "fragmento":"Fragmento viejo consultado","condiciones":null,"tipoLegible":"Política",
                   "categoria":"returns","version":"1","mercado":"global","idioma":"es",
                   "ultimaVerificacion":"10 dic 2026","vigenciaTexto":"Vigente",
                   "resumenPuntaje":"0.5","detalleOrigenHibrido":null}],
                 "politicasRecuperadas":[],"faqsRecuperadas":[]}
                """;
        long ver = sessionService.getEventVersion(sesion.id());
        sessionService.appendEvents(sesion.id(), List.of(
                SessionEvent.builder()
                        .id(java.util.UUID.randomUUID().toString())
                        .sessionId(sesion.id())
                        .timestamp(Instant.now(RELOJ))
                        .message(new UserMessage("Pregunta del evento con formato anterior"))
                        .metadata("turn_id", "turno-historico")
                        .metadata("search_type", "hybrid")
                        .build(),
                SessionEvent.builder()
                        .id(java.util.UUID.randomUUID().toString())
                        .sessionId(sesion.id())
                        .timestamp(Instant.now(RELOJ))
                        .message(new AssistantMessage("Respuesta histórica."))
                        .metadata("turn_id", "turno-historico")
                        .metadata("search_type", "hybrid")
                        .metadata(ConversacionMemoriaService.METADATA_UI_TURN, uiJsonFormatoAnterior)
                        .build()
        ), ver);

        List<cloud.bigfito.rag.model.conversacion.VistaTurno> reconstruidos =
                memoriaService.listarTurnosDeConversacion(sesion.id(), ZONA_MEXICO);
        assertThat(reconstruidos).hasSize(3);

        assertThat(reconstruidos.get(0).consulta()).isEqualTo(pregunta1);
        assertThat(reconstruidos.get(0).citas()).singleElement().satisfies(c ->
                assertThat(c.fragmento()).isEqualTo(fragmentoCitado));
        assertThat(reconstruidos.get(0).respuestaDirecta()).singleElement().satisfies(fr ->
                assertThat(fr.citaTextual()).isEqualTo("plazo único de 30 días naturales"));
        assertThat(reconstruidos.get(0).fuentesConsultadas()).isEmpty();

        assertThat(reconstruidos.get(1).consulta()).isEqualTo(pregunta2);
        assertThat(reconstruidos.get(1).fuentesConsultadas()).hasSize(10)
                .allSatisfy(fc -> assertThat(fc.fragmento()).isNull());

        assertThat(reconstruidos.get(2).consulta()).isEqualTo("Pregunta del evento con formato anterior");
        assertThat(reconstruidos.get(2).textoParaCopiar()).isEqualTo("Respuesta histórica.");
        assertThat(reconstruidos.get(2).citas()).singleElement().satisfies(c ->
                assertThat(c.fragmento()).isEqualTo("Texto histórico completo."));
    }

    @Test
    void elPasoAnswerGuardaElDetalleConCeroUnoYCuatroDescartes() {
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);

        String motivoGeneral = "cifra sin respaldo en la pregunta, las fuentes, las herramientas o las memorias citadas";
        registrarConDescartes(sesion.id(), List.of());
        registrarConDescartes(sesion.id(), List.of("respuesta #1: cita ausente"));
        registrarConDescartes(sesion.id(), List.of("respuesta #1: cita ausente",
                "detalles #1: frase de enlace con cifras", "condiciones #1: tipo de frase no admitido",
                "respuesta #2: cita ausente"));
        registrarConDescartes(sesion.id(), List.of("respuesta #1: cita ausente", "respuesta #1: cita ausente",
                "detalles #1: frase de enlace con cifras", "condiciones #1: tipo de frase no admitido",
                "respuesta #2: cita ausente"));
        registrarConDescartes(sesion.id(), List.of("respuesta #1: " + "x".repeat(400)));
        registrarConDescartes(sesion.id(), List.of(motivoGeneral));
        registrarConDescartes(sesion.id(), List.of("respuesta #1: cita ausente", motivoGeneral));

        List<SessionEvent> respuestas = sessionService.getEvents(sesion.id(), EventFilter.all()).stream()
                .filter(e -> e.hasMessage() && e.getMessageType() == MessageType.ASSISTANT)
                .toList();
        assertThat(respuestas).hasSize(7);

        assertThat(pasoAnswer(respuestas.get(0))).doesNotContainKey("detail");
        assertThat(pasoAnswer(respuestas.get(1)).get("detail"))
                .isEqualTo("1 frase descartada por la comprobación: respuesta #1: cita ausente");
        assertThat(pasoAnswer(respuestas.get(2)).get("detail"))
                .isEqualTo("4 frases descartadas por la comprobación: respuesta #1: cita ausente; "
                        + "detalles #1: frase de enlace con cifras; condiciones #1: tipo de frase no admitido");
        assertThat(pasoAnswer(respuestas.get(3)).get("detail"))
                .isEqualTo("5 frases descartadas por la comprobación: respuesta #1: cita ausente; "
                        + "detalles #1: frase de enlace con cifras; condiciones #1: tipo de frase no admitido");
        assertThat((String) pasoAnswer(respuestas.get(4)).get("detail")).hasSize(300);
        assertThat(pasoAnswer(respuestas.get(5)).get("detail"))
                .isEqualTo("Respuesta descartada por la comprobación: " + motivoGeneral);
        assertThat(pasoAnswer(respuestas.get(6)).get("detail"))
                .isEqualTo("1 frase descartada por la comprobación: respuesta #1: cita ausente; " + motivoGeneral);
    }

    @Test
    void cadaTurnoDejaUnaSolaLineaInfoSinConsultaRespuestaClienteNiFolio(CapturedOutput output) {
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        Instant inicio = Instant.parse("2026-12-11T17:59:58Z");
        String consultaSecreta = "consulta secreta del operador sobre el pedido WM-0016";
        RespuestaCopiloto respuesta = new RespuestaCopiloto(
                EstadoRespuestaCopiloto.CON_FUENTES, consultaSecreta, TipoBusqueda.HIBRIDA,
                Instant.parse("2026-12-11T18:00:00Z"),
                List.of(), List.of(), List.of(), null, null, List.of(), List.of(),
                new ResultadosBusqueda(consultaSecreta, TipoBusqueda.HIBRIDA, List.of(), List.of()))
                .conDescartes(List.of("motivo uno", "motivo dos"));

        memoriaService.registrarTurnoSinModelo(sesion.id(), "turno-sin-modelo", respuesta, inicio, 0, ZONA_MEXICO);
        memoriaService.registrarRespuestaVerificada(sesion.id(), "turno-verificado", false, respuesta, inicio, 0,
                List.of("detalle_pedido", "pedidos_cliente"), ZONA_MEXICO);
        memoriaService.registrarTurnoFallido(sesion.id(), "turno-fallido", false, consultaSecreta,
                TipoBusqueda.HIBRIDA, MotivoFalloTurno.TIMEOUT, List.of(), inicio, 0, List.of());

        assertThat(output.getAll())
                .contains("turn_id=turno-sin-modelo estado=CON_FUENTES duracion_ms=2000 busqueda=hybrid "
                        + "herramientas=0 citas=0 descartes=2 escalado=false motivo_fallo=-")
                .contains("turn_id=turno-verificado estado=CON_FUENTES duracion_ms=2000 busqueda=hybrid "
                        + "herramientas=2 citas=0 descartes=2 escalado=false motivo_fallo=-")
                .contains("turn_id=turno-fallido estado=FALLO_MODELO duracion_ms=2000 busqueda=hybrid "
                        + "herramientas=0 citas=0 descartes=0 escalado=false motivo_fallo=timeout")
                .doesNotContain(consultaSecreta)
                .doesNotContain("WM-0016");
        assertThat(output.getAll().lines().filter(linea -> linea.contains("Turno: turn_id=")).count())
                .isEqualTo(3);
    }

    @Test
    void laSalidaSinRespaldoConservaSusDescartesEnLaRespuestaYEnLaBitacora() {
        ResultadoFuente polPlazo = crearPolitica("POL-DEVO-001#2", TEXTO_POL_PLAZO);
        when(busquedaService.buscar(anyString(), any(), anyInt()))
                .thenReturn(new ResultadosBusqueda("consulta", TipoBusqueda.HIBRIDA, List.of(), List.of(polPlazo)));
        ChatModel chatModel = prompt -> respuestaJson("""
                {"informacionSuficiente": true,
                 "respuestaDirecta": [{"texto": "Recibes membresía platino vitalicia.", "tipo": "FUENTE",
                   "fuenteId": "POL-INVE-999#1", "citaTextual": "membresía platino vitalicia"}],
                 "detalles": [], "condiciones": [], "explicacion": ""}
                """);

        CopilotoService copiloto = crearCopiloto(chatModel, true, copilotoProperties);
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        RespuestaCopiloto resp = copiloto.responder(
                "¿Qué membresía recibo con mi compra?", TipoBusqueda.HIBRIDA, null, sesion.id());

        assertThat(resp.estado()).isEqualTo(EstadoRespuestaCopiloto.SIN_INFORMACION);
        assertThat(resp.descartes()).singleElement().satisfies(motivo ->
                assertThat((String) motivo).startsWith("respuesta #1:"));

        SessionEvent eventoRespuesta = sessionService.getEvents(sesion.id(), EventFilter.all()).get(1);
        assertThat((String) pasoAnswer(eventoRespuesta).get("detail"))
                .isEqualTo("1 frase descartada por la comprobación: " + resp.descartes().get(0));
    }

    @Test
    void laLineaDeRegistroDiceEscaladoTrueCuandoElTurnoSeEscalo(CapturedOutput output) {
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        Instant inicio = Instant.parse("2026-12-11T17:59:58Z");
        RespuestaCopiloto respuesta = new RespuestaCopiloto(
                EstadoRespuestaCopiloto.SIN_INFORMACION, "consulta escalada", TipoBusqueda.HIBRIDA,
                Instant.parse("2026-12-11T18:00:00Z"),
                List.of(), List.of(), List.of(), "No encontré información suficiente.", null, List.of(), List.of(),
                new ResultadosBusqueda("consulta escalada", TipoBusqueda.HIBRIDA, List.of(), List.of()))
                .conEscalamiento(new Escalamiento("posible fraude", null, null, null));

        memoriaService.registrarRespuestaVerificada(sesion.id(), "turno-escalado", false, respuesta, inicio, 0,
                List.of(), ZONA_MEXICO);

        assertThat(output.getAll())
                .contains("turn_id=turno-escalado estado=SIN_INFORMACION duracion_ms=2000 busqueda=hybrid "
                        + "herramientas=0 citas=0 descartes=0 escalado=true motivo_fallo=-");
    }

    @Test
    void unEventoGuardadoConEscalationRequiredFalsoNoMuestraElAviso() {
        Session sesion = memoriaService.asegurarConversacionActiva(null, "maria.lopez", null);
        long version = sessionService.getEventVersion(sesion.id());
        sessionService.appendEvents(sesion.id(), List.of(
                SessionEvent.builder()
                        .id(UUID.randomUUID().toString())
                        .sessionId(sesion.id())
                        .timestamp(Instant.now(RELOJ))
                        .message(new UserMessage("consulta guardada"))
                        .metadata("turn_id", "turno-sin-aviso")
                        .metadata("search_type", "hybrid")
                        .build(),
                SessionEvent.builder()
                        .id(UUID.randomUUID().toString())
                        .sessionId(sesion.id())
                        .timestamp(Instant.now(RELOJ))
                        .message(new AssistantMessage("respuesta guardada"))
                        .metadata("turn_id", "turno-sin-aviso")
                        .metadata("search_type", "hybrid")
                        .metadata("escalation", Map.of("required", false, "reason", "posible fraude"))
                        .build()
        ), version);

        List<VistaTurno> turnos = memoriaService.listarTurnosDeConversacion(sesion.id(), ZONA_MEXICO);

        assertThat(turnos).singleElement().satisfies(turno ->
                assertThat(turno.tieneAvisoEscalamiento()).isFalse());
    }

    private void registrarConDescartes(String conversacionId, List<String> descartes) {
        RespuestaCopiloto respuesta = new RespuestaCopiloto(
                EstadoRespuestaCopiloto.CON_FUENTES, "consulta de prueba", TipoBusqueda.TEXTO, Instant.now(RELOJ),
                List.of(), List.of(), List.of(), null, null, List.of(), List.of(),
                new ResultadosBusqueda("consulta de prueba", TipoBusqueda.TEXTO, List.of(), List.of()))
                .conDescartes(descartes);
        memoriaService.registrarRespuestaVerificada(conversacionId, UUID.randomUUID().toString(),
                false, respuesta, Instant.now(RELOJ), 0, List.of(), ZONA_MEXICO);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> pasoAnswer(SessionEvent evento) {
        List<Map<String, Object>> steps = (List<Map<String, Object>>) evento.getMetadata().get("steps");
        return steps.stream()
                .filter(paso -> "answer".equals(paso.get("step")))
                .findFirst()
                .orElseThrow();
    }

    private CopilotoService crearCopiloto(ChatModel chatModel, boolean conClave, CopilotoProperties props) {
        return new CopilotoService(
                busquedaService,
                ChatClient.builder(chatModel).build(),
                props,
                RELOJ,
                () -> conClave,
                new ClassPathResource("prompts/instrucciones-sistema.txt"),
                null,
                null,
                null,
                memoriaService,
                ZONA_MEXICO
        );
    }

    private static ChatResponse respuestaJson(String json) {
        ChatGenerationMetadata meta = ChatGenerationMetadata.builder()
                .finishReason("end_turn")
                .finishReasonCategory(FinishReasonCategory.COMPLETED)
                .build();
        return new ChatResponse(List.of(new Generation(new AssistantMessage(json), meta)));
    }

    private static ResultadoFuente crearPolitica(String id, String texto) {
        return crearPoliticaConPuntaje(id, texto, 0.92d);
    }

    private static ResultadoFuente crearPoliticaConPuntaje(String id, String texto, double puntajeSemantico) {
        String docId = id.substring(0, id.indexOf('#'));
        int seccion = Integer.parseInt(id.substring(id.indexOf('#') + 1));
        return new ResultadoFuente(
                1, puntajeSemantico, id, ColeccionConocimiento.POLICY, docId, seccion,
                "Política " + docId, "Sección " + seccion, texto, null, texto,
                "policy", "returns", 1, "global", "es", "2026-12-10", "2026-01-01", null,
                "active", 1, false, new OrigenHibrido(1, 1, puntajeSemantico)
        );
    }

    private static <T> ObjectProvider<T> proveedorFijo(T instancia) {
        return new ObjectProvider<>() {
            @Override
            public T getObject() {
                return instancia;
            }

            @Override
            public T getObject(Object... args) {
                return instancia;
            }

            @Override
            public T getIfAvailable() {
                return instancia;
            }

            @Override
            public T getIfUnique() {
                return instancia;
            }
        };
    }
}
