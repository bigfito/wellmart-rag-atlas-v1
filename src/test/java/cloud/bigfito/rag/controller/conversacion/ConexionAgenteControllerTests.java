package cloud.bigfito.rag.controller.conversacion;

import java.time.Clock;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import cloud.bigfito.rag.config.memoria.MemoriaProperties;
import cloud.bigfito.rag.config.memoriacliente.MemoriaClienteProperties;
import cloud.bigfito.rag.controller.cliente.ClienteController;
import cloud.bigfito.rag.controller.cliente.ClienteController;
import cloud.bigfito.rag.model.cliente.ClientePerfil;
import cloud.bigfito.rag.model.memoriacliente.CierrePendiente;
import cloud.bigfito.rag.repository.memoriacliente.MemoriaClienteRepository;
import cloud.bigfito.rag.service.acceso.OperadorAutenticadoService;
import cloud.bigfito.rag.service.cliente.ClienteService;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import cloud.bigfito.rag.service.embeddings.EmbeddingsService;
import cloud.bigfito.rag.service.memoria.ControlConcurrenciaConversacion;
import cloud.bigfito.rag.service.memoria.ConversacionMemoriaService;
import cloud.bigfito.rag.service.memoria.TurnoMemoriaSessionService;
import cloud.bigfito.rag.service.memoriacliente.CierreConversacionService;
import cloud.bigfito.rag.service.memoriacliente.MemoriaClienteService;
import cloud.bigfito.rag.service.memoriacliente.ResumenConversacionService;
import cloud.bigfito.rag.service.pedido.PresentadorEstados;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * RF-52/RF-53: endpoints de conexión y desconexión del agente, con el copiloto simulado.
 */
@WebMvcTest(ConversacionController.class)
@WithMockUser(username = "prueba.it.conexion")
@Import({PresentadorEstados.class, OperadorAutenticadoService.class, ControlConcurrenciaConversacion.class,
        ConexionAgenteControllerTests.Configuracion.class})
class ConexionAgenteControllerTests {

    private static final Long CLIENTE = 910001L;
    private static final String OPERADOR = "prueba.it.conexion";
    private static final ZoneId ZONA = ZoneId.of("America/Mexico_City");

    @Autowired
    private MockMvc mockMvc;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    private ConversacionMemoriaService conversaciones;

    @Autowired
    private TurnoMemoriaSessionService sessionService;

    @Autowired
    private ControlConcurrenciaConversacion controlConcurrencia;

    @MockitoBean
    private CopilotoService copilotoService;

    @MockitoBean
    private ClienteService clienteService;

    @TestConfiguration
    static class Configuracion {

        @Bean
        ZoneId wellmartZoneId() {
            return ZONA;
        }

        @Bean
        Clock wellmartClock() {
            return Clock.system(ZONA);
        }

        @Bean
        InMemorySessionRepository repositorioSesiones() {
            return InMemorySessionRepository.builder().build();
        }

        @Bean
        TurnoMemoriaSessionService turnoMemoriaSessionService(InMemorySessionRepository repositorio) {
            return new TurnoMemoriaSessionService(repositorio, MemoriaProperties.porOmision());
        }

        @Bean
        EmbeddingsService embeddingsService() {
            EmbeddingsService embeddings = mock(EmbeddingsService.class);
            when(embeddings.vectorizarDocumento(anyString())).thenReturn(Collections.nCopies(1024, 0.03125d));
            return embeddings;
        }

        @Bean
        ConversacionMemoriaService conversacionMemoriaService(
                TurnoMemoriaSessionService sesiones, InMemorySessionRepository repositorio,
                EmbeddingsService embeddings, Clock reloj) {
            return new ConversacionMemoriaService(sesiones, repositorio, embeddings, MemoriaProperties.porOmision(), reloj);
        }

        @Bean
        MemoriaClienteRepository memoriaClienteRepository() {
            return mock(MemoriaClienteRepository.class);
        }

        @Bean
        MemoriaClienteService memoriaClienteService(
                MemoriaClienteRepository repositorio, EmbeddingsService embeddings, ClienteService clientes, Clock reloj) {
            return new MemoriaClienteService(repositorio, embeddings, clientes, MemoriaClienteProperties.conPuntaje(0.66d), reloj);
        }

        @Bean
        ChatModel modeloSimulado() {
            return (Prompt prompt) -> new ChatResponse(List.of(new Generation(
                    new AssistantMessage("Resumen de la conversación."),
                    ChatGenerationMetadata.builder().finishReason("end_turn")
                            .finishReasonCategory(FinishReasonCategory.COMPLETED).build())));
        }

        @Bean
        ResumenConversacionService resumenConversacionService(
                ChatModel modelo, ConversacionMemoriaService conversaciones, MemoriaClienteService memorias) {
            return new ResumenConversacionService(ChatClient.builder(modelo).build(), conversaciones, memorias,
                    MemoriaClienteProperties.conPuntaje(0.66d));
        }

        @Bean
        CierreConversacionService cierreConversacionService(
                ConversacionMemoriaService conversaciones, ResumenConversacionService resumen, MemoriaClienteService memorias) {
            return new CierreConversacionService(conversaciones, resumen, memorias);
        }
    }

    @BeforeEach
    void preparar() {
        when(clienteService.revalidar(anyLong())).thenReturn(Optional.of(
                new ClientePerfil(CLIENTE, "Bruno", "Keller", "no-se-usa@example.test", "0000000", 1L)));
        when(copilotoService.generarSaludo(any())).thenReturn("Hola, soy Copiloto ROC, el agente de IA de Wellmart. ¿En qué te ayudo?");
        when(copilotoService.generarDespedida()).thenReturn("Gracias, la conversación termina.");
    }

    private MockHttpSession sesionConConversacion() {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());
        return http;
    }

    private static RequestPostProcessor conversacionVisible() {
        return request -> {
            if ("/home/desconectar".equals(request.getRequestURI())
                    && request.getParameter("conversacionId") == null && request.getSession() != null
                    && request.getSession().getAttribute(ConversacionController.CONVERSACION_SESION) instanceof String id) {
                request.addParameter("conversacionId", id);
            }
            return request;
        };
    }

    private List<SessionEvent> eventosDeConexion(String conversacionId) {
        return sessionService.getEvents(conversacionId, EventFilter.all()).stream()
                .filter(ev -> ConversacionMemoriaService.EVENTO_AGENT_CONNECTED.equals(ev.getType())
                        || ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED.equals(ev.getType()))
                .toList();
    }

    @Test
    void conectarCreaConversacionSaludaUnaVezYGuardaAgentConnected() throws Exception {
        MockHttpSession http = new MockHttpSession();

        mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible()))
                .andExpect(status().isOk());

        String id = (String) http.getAttribute(ConversacionController.CONVERSACION_SESION);
        assertThat(id).isNotNull();
        verify(copilotoService, times(1)).generarSaludo(any());
        assertThat(eventosDeConexion(id)).singleElement()
                .satisfies(ev -> assertThat(ev.getType()).isEqualTo(ConversacionMemoriaService.EVENTO_AGENT_CONNECTED));
    }

    @Test
    void dobleClicNoGeneraOtroSaludoNiOtraConversacion() throws Exception {
        MockHttpSession http = new MockHttpSession();
        mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible())).andExpect(status().isOk());
        String primera = (String) http.getAttribute(ConversacionController.CONVERSACION_SESION);

        mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"));

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isEqualTo(primera);
        verify(copilotoService, times(1)).generarSaludo(any());
    }

    @Test
    void saludoFallidoSigueDesconectadoSinConversacionEnSesion() throws Exception {
        when(copilotoService.generarSaludo(any())).thenThrow(new IllegalStateException("modelo caído"));
        MockHttpSession http = new MockHttpSession();

        mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible()))
                .andExpect(status().isOk());

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
    }

    @Test
    void desconectadoImpideDesconectarTambienEnServidor() throws Exception {
        mockMvc.perform(post("/home/desconectar").session(new MockHttpSession()).with(csrf()).with(conversacionVisible()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"))
                .andExpect(flash().attributeExists(ConversacionController.ERROR_CONEXION));

        verify(copilotoService, never()).generarDespedida();
    }

    @Test
    void desconectarDesdeUnaPestanaAntiguaNoCierraLaConversacionActiva() throws Exception {
        Session a = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        Session b = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, b.id());

        mockMvc.perform(post("/home/desconectar").session(http).with(csrf()).with(conversacionVisible())
                        .param("conversacionId", a.id()))
                .andExpect(status().isConflict());

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isEqualTo(b.id());
        assertThat(conversaciones.estaCerrada(a.id())).isFalse();
        assertThat(conversaciones.estaCerrada(b.id())).isFalse();
        verify(copilotoService, never()).generarDespedida();
    }

    @Test
    void desconectarGeneraDespedidaGuardaAgentDisconnectedYCierraLaConversacion() throws Exception {
        MockHttpSession http = sesionConConversacion();
        String id = (String) http.getAttribute(ConversacionController.CONVERSACION_SESION);

        mockMvc.perform(post("/home/desconectar").session(http).with(csrf()).with(conversacionVisible()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"))
                .andExpect(flash().attribute("despedidaAgente", "Gracias, la conversación termina."));

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
        assertThat(http.getAttribute(ConversacionController.CONVERSACION_FINALIZADA_SESION)).isEqualTo(id);
        assertThat(eventosDeConexion(id)).singleElement()
                .satisfies(ev -> assertThat(ev.getType()).isEqualTo(ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED));
    }

    @Test
    void desconectadoImpideEnviarTurnoTambienEnServidor() throws Exception {
        MockHttpSession http = new MockHttpSession();
        mockMvc.perform(post("/home").session(http).with(csrf()).with(conversacionVisible())
                        .param("consulta", "¿Cuántos días tengo para devolver?").param("modo", "hibrida"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("Conecta al agente")));
        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
    }

    @Test
    void repintaElSaludoDelAgenteAlRecargarHome() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        conversaciones.registrarEventoConexionAgente(sesion.id(),
                ConversacionMemoriaService.EVENTO_AGENT_CONNECTED, "Hola, soy Copiloto ROC, el agente de IA de Wellmart.");
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());

        String html = mockMvc.perform(get("/home").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(html).contains("id=\"saludo-agente\"").contains("Hola, soy Copiloto ROC");
    }

    @Test
    void repintaLaDespedidaDeLaConversacionFinalizada() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        conversaciones.registrarEventoConexionAgente(sesion.id(),
                ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED, "Gracias, la conversación termina.");
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_FINALIZADA_SESION, sesion.id());

        String html = mockMvc.perform(get("/home").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(html).contains("id=\"despedida-agente\"").contains("Gracias, la conversación termina.");
    }

    @Test
    void cierreInlineMuestraElResumenYLosBotonesDeDecision() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        long version = conversaciones.versionDeEventos(sesion.id());
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ClienteController.CLIENTE_SESION, CLIENTE);
        http.setAttribute(ConversacionController.CONVERSACION_FINALIZADA_SESION, sesion.id());
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(sesion.id(), version, "Resumen de prueba."));

        String html = mockMvc.perform(get("/home").param("cierreInline", "1").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(html).contains("id=\"cierre-inline\"").contains("Resumen de prueba.")
                .contains("Guardar resumen").contains("No guardar")
                .contains("action=\"/home/desconectar/guardar\"").contains("action=\"/home/desconectar/sin-guardar\"");
    }

    @Test
    void descartarResumenTrasDesconectarLimpiaLaPropuestaSinPersistir() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        long version = conversaciones.versionDeEventos(sesion.id());
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(sesion.id(), version, "Resumen."));

        mockMvc.perform(post("/home/desconectar/sin-guardar").session(http).with(csrf()).with(conversacionVisible())
                        .param("conversacionId", sesion.id()).param("version", String.valueOf(version)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"));

        assertThat(http.getAttribute(CierrePendiente.ATRIBUTO_SESION)).isNull();
        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
    }

    @Test
    void dosConexionesConcurrentesGeneranUnSoloSaludoYUnaSolaConversacion() throws Exception {
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        when(copilotoService.generarSaludo(any())).thenAnswer(inv -> {
            dentro.countDown();
            assertThat(liberar.await(5, TimeUnit.SECONDS)).isTrue();
            return "Hola, soy Copiloto ROC, el agente de IA de Wellmart.";
        });
        MockHttpSession http = new MockHttpSession();
        ExecutorService ejecutor = Executors.newSingleThreadExecutor();
        org.springframework.security.core.context.SecurityContext contexto =
                org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            Future<?> primera = ejecutor.submit(() -> {
                org.springframework.security.core.context.SecurityContextHolder.setContext(contexto);
                try {
                    mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible())).andExpect(status().isOk());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    org.springframework.security.core.context.SecurityContextHolder.clearContext();
                }
            });
            assertThat(dentro.await(5, TimeUnit.SECONDS)).isTrue();
            mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible()))
                    .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/home"));
            // Sigue el 302 con GET /home en la misma sesión antes de liberar la primera: la reserva
            // separada no se borra y la primera conexión confirma sin revivir un contexto cambiado.
            mockMvc.perform(get("/home").session(http)).andExpect(status().isOk());
            liberar.countDown();
            primera.get(5, TimeUnit.SECONDS);
        } finally {
            liberar.countDown();
            ejecutor.shutdownNow();
        }
        String id = (String) http.getAttribute(ConversacionController.CONVERSACION_SESION);
        assertThat(id).isNotNull();
        assertThat(http.getAttribute(ConversacionController.RESERVA_CONEXION_SESION)).isNull();
        verify(copilotoService, times(1)).generarSaludo(any());
        assertThat(eventosDeConexion(id)).singleElement()
                .satisfies(ev -> assertThat(ev.getType()).isEqualTo(ConversacionMemoriaService.EVENTO_AGENT_CONNECTED));
        String recarga = mockMvc.perform(get("/home").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(recarga).contains("id=\"saludo-agente\"").contains("Agente conectado");
    }

    @Test
    void uuidInexistenteEnSesionNoCreaConversacionNiLlamaAlModelo() throws Exception {
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, "uuid-inexistente");

        mockMvc.perform(post("/home").session(http).with(csrf()).with(conversacionVisible()).param("consulta", "pregunta válida").param("modo", "hibrida")
                        .param("conversacionId", "uuid-inexistente"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("Conecta al agente")));

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
        verify(copilotoService, never()).responder(anyString(), any(), any(), anyString());
    }

    @Test
    void enviarDuranteLaReservaDeConexionSeBloqueaSinCrearConversacion() throws Exception {
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        when(copilotoService.generarSaludo(any())).thenAnswer(inv -> {
            dentro.countDown();
            assertThat(liberar.await(5, TimeUnit.SECONDS)).isTrue();
            return "Hola, soy Copiloto ROC.";
        });
        MockHttpSession http = new MockHttpSession();
        ExecutorService ejecutor = Executors.newSingleThreadExecutor();
        org.springframework.security.core.context.SecurityContext contexto =
                org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            Future<?> primera = ejecutor.submit(() -> {
                org.springframework.security.core.context.SecurityContextHolder.setContext(contexto);
                try {
                    mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible())).andExpect(status().isOk());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    org.springframework.security.core.context.SecurityContextHolder.clearContext();
                }
            });
            assertThat(dentro.await(5, TimeUnit.SECONDS)).isTrue();
            mockMvc.perform(post("/home").session(http).with(csrf()).with(conversacionVisible()).param("consulta", "consulta durante reserva").param("modo", "hibrida"))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                            .string(org.hamcrest.Matchers.containsString("Conecta al agente")));
            verify(copilotoService, never()).responder(anyString(), any(), any(), anyString());
            liberar.countDown();
            primera.get(5, TimeUnit.SECONDS);
        } finally {
            liberar.countDown();
            ejecutor.shutdownNow();
        }
    }

    @Test
    void terminarSinGuardarLegacyCierraDefinitivamenteYQuedaSoloLectura() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        conversaciones.registrarEventoConexionAgente(sesion.id(), ConversacionMemoriaService.EVENTO_AGENT_CONNECTED, "Hola.");
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());

        mockMvc.perform(post("/home/terminar/sin-guardar").session(http).with(csrf()).with(conversacionVisible()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/home"));

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
        assertThat(eventosDeConexion(sesion.id()))
                .filteredOn(ev -> ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED.equals(ev.getType())).hasSize(1);
        String html = mockMvc.perform(get("/home").param("conversacionId", sesion.id()).session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(html).contains("id=\"despedida-agente\"").doesNotContain("Agente conectado");
    }

    @Test
    void abrirConversacionCerradaPorIdNoLaReabreNiLaMuestraConectada() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        conversaciones.registrarEventoConexionAgente(sesion.id(), ConversacionMemoriaService.EVENTO_AGENT_CONNECTED, "Hola.");
        conversaciones.registrarEventoConexionAgente(sesion.id(), ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED, "Adiós.");
        MockHttpSession http = new MockHttpSession();

        String html = mockMvc.perform(get("/home").param("conversacionId", sesion.id()).session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
        assertThat(http.getAttribute(ConversacionController.CONVERSACION_FINALIZADA_SESION)).isEqualTo(sesion.id());
        assertThat(html).contains("id=\"despedida-agente\"").doesNotContain("Agente conectado");
    }

    @Test
    void enviarTurnoSobreConversacionCerradaSeBloqueaEnServidor() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        conversaciones.registrarEventoConexionAgente(sesion.id(), ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED, "Adiós.");
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());

        mockMvc.perform(post("/home").session(http).with(csrf()).with(conversacionVisible()).param("consulta", "otra pregunta").param("modo", "hibrida")
                        .param("conversacionId", sesion.id()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("Conecta al agente")));

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
        verify(copilotoService, never()).responder(anyString(), any(), any(), anyString());
    }

    @Test
    void elSaludoSeConservaAlEnviarTurnoYAlRecargar() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        conversaciones.registrarEventoConexionAgente(sesion.id(),
                ConversacionMemoriaService.EVENTO_AGENT_CONNECTED, "Hola, soy Copiloto ROC, el agente de IA de Wellmart.");
        when(copilotoService.responder(anyString(), any(), any(), anyString())).thenThrow(new RuntimeException("fallo simulado"));
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());

        String htmlPost = mockMvc.perform(post("/home").session(http).with(csrf()).with(conversacionVisible())
                        .param("consulta", "¿Cuántos días tengo para devolver?").param("modo", "hibrida")
                        .param("conversacionId", sesion.id()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String htmlGet = mockMvc.perform(get("/home").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(htmlPost).contains("id=\"saludo-agente\"").contains("Hola, soy Copiloto ROC");
        assertThat(htmlGet).contains("id=\"saludo-agente\"").contains("Hola, soy Copiloto ROC");
    }

    @Test
    void quitarClienteDuranteElSaludoLiberaLaReservaYPermiteReconectar() throws Exception {
        CountDownLatch dentro = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        when(copilotoService.generarSaludo(any())).thenAnswer(inv -> {
            dentro.countDown();
            assertThat(liberar.await(5, TimeUnit.SECONDS)).isTrue();
            return "Hola, soy Copiloto ROC.";
        });
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ClienteController.CLIENTE_SESION, CLIENTE);
        ExecutorService ejecutor = Executors.newSingleThreadExecutor();
        org.springframework.security.core.context.SecurityContext contexto =
                org.springframework.security.core.context.SecurityContextHolder.getContext();
        try {
            Future<?> primera = ejecutor.submit(() -> {
                org.springframework.security.core.context.SecurityContextHolder.setContext(contexto);
                try {
                    mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible()))
                            .andExpect(status().is3xxRedirection());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    org.springframework.security.core.context.SecurityContextHolder.clearContext();
                }
            });
            assertThat(dentro.await(5, TimeUnit.SECONDS)).isTrue();
            http.removeAttribute(ClienteController.CLIENTE_SESION);
            liberar.countDown();
            primera.get(5, TimeUnit.SECONDS);
        } finally {
            liberar.countDown();
            ejecutor.shutdownNow();
        }
        assertThat(http.getAttribute(ConversacionController.RESERVA_CONEXION_SESION)).isNull();
        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();

        when(copilotoService.generarSaludo(any())).thenReturn("Hola, soy Copiloto ROC, el agente de IA de Wellmart.");
        mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible())).andExpect(status().isOk());
        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNotNull();
    }

    @Test
    void desconectarDosSesionesSobreElMismoIdGeneraUnaSolaDespedida() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        conversaciones.registrarEventoConexionAgente(sesion.id(), ConversacionMemoriaService.EVENTO_AGENT_CONNECTED, "Hola.");
        MockHttpSession a = new MockHttpSession();
        a.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());
        MockHttpSession b = new MockHttpSession();
        mockMvc.perform(get("/home").param("conversacionId", sesion.id()).session(b)).andExpect(status().isOk());
        assertThat(b.getAttribute(ConversacionController.CONVERSACION_SESION)).isEqualTo(sesion.id());

        mockMvc.perform(post("/home/desconectar").session(a).with(csrf()).with(conversacionVisible())).andExpect(redirectedUrl("/home"));
        mockMvc.perform(post("/home/desconectar").session(b).with(csrf()).with(conversacionVisible())).andExpect(redirectedUrl("/home"));

        verify(copilotoService, times(1)).generarDespedida();
        assertThat(eventosDeConexion(sesion.id()))
                .filteredOn(ev -> ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED.equals(ev.getType())).hasSize(1);
    }

    @Test
    void noGuardarDeUnaPropuestaAntiguaNoCierraLaConversacionNueva() throws Exception {
        Session a = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        long verA = conversaciones.versionDeEventos(a.id());
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ClienteController.CLIENTE_SESION, CLIENTE);
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(a.id(), verA, "Resumen A."));
        mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible())).andExpect(status().isOk());
        String idB = (String) http.getAttribute(ConversacionController.CONVERSACION_SESION);
        assertThat(idB).isNotEqualTo(a.id());

        mockMvc.perform(post("/home/desconectar/sin-guardar").session(http).with(csrf()).with(conversacionVisible())
                        .param("conversacionId", a.id()).param("version", String.valueOf(verA)))
                .andExpect(redirectedUrl("/home"));

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isEqualTo(idB);
    }

    @Test
    void guardarDeUnaPropuestaAntiguaNoGuardaLaConversacionNueva() throws Exception {
        Session a = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        long verA = conversaciones.versionDeEventos(a.id());
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ClienteController.CLIENTE_SESION, CLIENTE);
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(a.id(), verA, "Resumen A."));
        mockMvc.perform(post("/home/conectar").session(http).with(csrf()).with(conversacionVisible())).andExpect(status().isOk());
        String idB = (String) http.getAttribute(ConversacionController.CONVERSACION_SESION);

        mockMvc.perform(post("/home/desconectar/guardar").session(http).with(csrf()).with(conversacionVisible())
                        .param("conversacionId", a.id()).param("version", String.valueOf(verA)))
                .andExpect(redirectedUrl("/home"));

        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isEqualTo(idB);
    }

    @Test
    void laPropuestaDeOtraConversacionNoSeMuestraSobreLaActiva() throws Exception {
        Session a = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        long verA = conversaciones.versionDeEventos(a.id());
        Session b = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ClienteController.CLIENTE_SESION, CLIENTE);
        http.setAttribute(ConversacionController.CONVERSACION_SESION, b.id());
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(a.id(), verA, "Resumen A."));

        String html = mockMvc.perform(get("/home").param("cierreInline", "1").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(html).doesNotContain("id=\"cierre-inline\"");
        assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isEqualTo(b.id());
    }

    @Test
    void falloAlRegistrarLaDespedidaNoFingeCierreYPermiteReintentar() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_SESION, sesion.id());
        org.mockito.Mockito.doThrow(new com.mongodb.MongoException("mongo caído"))
                .when(conversaciones).registrarEventoConexionAgente(
                        org.mockito.ArgumentMatchers.eq(sesion.id()),
                        org.mockito.ArgumentMatchers.eq(ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED),
                        anyString());
        try {
            mockMvc.perform(post("/home/desconectar").session(http).with(csrf()).with(conversacionVisible()))
                    .andExpect(redirectedUrl("/home"))
                    .andExpect(flash().attributeExists(ConversacionController.ERROR_CONEXION));
            assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isEqualTo(sesion.id());
            assertThat(eventosDeConexion(sesion.id()))
                    .filteredOn(ev -> ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED.equals(ev.getType())).isEmpty();

            org.mockito.Mockito.doCallRealMethod().when(conversaciones).registrarEventoConexionAgente(
                    anyString(), any(), anyString());
            mockMvc.perform(post("/home/desconectar").session(http).with(csrf()).with(conversacionVisible()))
                    .andExpect(redirectedUrl("/home"));
            assertThat(http.getAttribute(ConversacionController.CONVERSACION_SESION)).isNull();
            assertThat(eventosDeConexion(sesion.id()))
                    .filteredOn(ev -> ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED.equals(ev.getType())).hasSize(1);
        } finally {
            org.mockito.Mockito.doCallRealMethod().when(conversaciones).registrarEventoConexionAgente(
                    anyString(), any(), anyString());
        }
    }

    @Test
    void laPropuestaDeBSeConservaYNoReapareceLaDeAAlQuitarCliente() throws Exception {
        Session a = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        long verA = conversaciones.versionDeEventos(a.id());
        Session b = conversaciones.asegurarConversacionActiva(null, OPERADOR, CLIENTE);
        long verB = conversaciones.versionDeEventos(b.id());
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ClienteController.CLIENTE_SESION, CLIENTE);
        http.setAttribute(ConversacionController.CONVERSACION_SESION, b.id());
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(b.id(), verB, "Resumen B."));

        String htmlB = mockMvc.perform(get("/home").param("cierreInline", "1").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(htmlB).contains("id=\"cierre-inline\"").contains("Resumen B.");

        http.removeAttribute(ClienteController.CLIENTE_SESION);
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(a.id(), verA, "Resumen A."));
        String htmlSin = mockMvc.perform(get("/home").param("cierreInline", "1").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(htmlSin).doesNotContain("id=\"cierre-inline\"");
    }

    @Test
    void descartarConversacionYaCerradaConsumeLaPropuestaSinDuplicarEvento() throws Exception {
        Session sesion = conversaciones.asegurarConversacionActiva(null, OPERADOR, null);
        conversaciones.registrarEventoConexionAgente(sesion.id(), ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED, "Adiós.");
        long version = conversaciones.versionDeEventos(sesion.id());
        MockHttpSession http = new MockHttpSession();
        http.setAttribute(ConversacionController.CONVERSACION_FINALIZADA_SESION, sesion.id());
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(sesion.id(), version, "Resumen."));

        mockMvc.perform(post("/home/desconectar/sin-guardar").session(http).with(csrf()).with(conversacionVisible())
                        .param("conversacionId", sesion.id()).param("version", String.valueOf(version)))
                .andExpect(redirectedUrl("/home"));

        assertThat(http.getAttribute(CierrePendiente.ATRIBUTO_SESION)).isNull();
        assertThat(eventosDeConexion(sesion.id()))
                .filteredOn(ev -> ConversacionMemoriaService.EVENTO_AGENT_DISCONNECTED.equals(ev.getType())).hasSize(1);
        String html = mockMvc.perform(get("/home").param("cierreInline", "1").session(http))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(html).doesNotContain("id=\"cierre-inline\"");
    }

    @Test
    void desconectarDuranteUnaRespuestaSeRechazaCon409() throws Exception {
        MockHttpSession http = sesionConConversacion();
        String id = (String) http.getAttribute(ConversacionController.CONVERSACION_SESION);
        assertThat(controlConcurrencia.intentarAdquirir(id)).isTrue();
        try {
            mockMvc.perform(post("/home/desconectar").session(http).with(csrf()).with(conversacionVisible()))
                    .andExpect(status().isConflict());
            verify(copilotoService, never()).generarDespedida();
        } finally {
            controlConcurrencia.liberar(id);
        }
    }
}