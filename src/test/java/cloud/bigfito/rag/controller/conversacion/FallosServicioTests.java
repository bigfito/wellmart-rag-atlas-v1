package cloud.bigfito.rag.controller.conversacion;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import cloud.bigfito.rag.controller.cliente.ClienteController;
import cloud.bigfito.rag.controller.historial.HistorialController;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.cliente.ClientePerfil;
import cloud.bigfito.rag.model.cliente.EstadoIdentificacionCliente;
import cloud.bigfito.rag.model.cliente.ExcepcionDatosCliente;
import cloud.bigfito.rag.model.cliente.ResultadoIdentificacionCliente;
import cloud.bigfito.rag.model.conversacion.VistaTurno;
import cloud.bigfito.rag.model.conversacion.rastro.VistaRastro;
import cloud.bigfito.rag.model.memoriacliente.CierrePendiente;
import cloud.bigfito.rag.model.copiloto.EstadoRespuestaCopiloto;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings;
import cloud.bigfito.rag.model.historial.PaginaConversaciones;
import cloud.bigfito.rag.model.historial.ResumenConversacion;
import cloud.bigfito.rag.service.memoriacliente.CierreConversacionService;
import cloud.bigfito.rag.service.acceso.OperadorAutenticadoService;
import cloud.bigfito.rag.service.cliente.ClienteService;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import cloud.bigfito.rag.service.historial.HistorialService;
import cloud.bigfito.rag.service.memoria.ControlConcurrenciaConversacion;
import cloud.bigfito.rag.service.memoria.ConversacionMemoriaService;
import cloud.bigfito.rag.service.pedido.PresentadorEstados;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.session.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ConversacionController.class, HistorialController.class, ClienteController.class})
@WithMockUser(username = "prueba.it.fallos")
@Import({PresentadorEstados.class, OperadorAutenticadoService.class, ControlConcurrenciaConversacion.class,
        FallosServicioTests.Zona.class})
class FallosServicioTests {

    private static final long CLIENTE = 7L;
    private static final String CONVERSACION = "conv-fallos";
    private static final String PREGUNTA = "¿Cuántos días de garantía tiene la lámpara?";
    private static final String AVISO_CONOCIMIENTO =
            "No pudimos consultar la base de conocimiento en este momento. Tu consulta se conservó; inténtalo de nuevo.";
    private static final String AVISO_CLIENTE =
            "No pudimos consultar los datos del cliente en este momento. La selección se conserva.";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CopilotoService copilotoService;

    @MockitoBean
    private ClienteService clienteService;

    @MockitoBean
    private ConversacionMemoriaService memoria;

    @MockitoBean
    private HistorialService historial;

    @MockitoBean
    private CierreConversacionService cierre;

    private final Session sesionMongo = mock(Session.class);

    @TestConfiguration
    static class Zona {
        @Bean
        ZoneId wellmartZoneId() {
            return ZoneId.of("America/Mexico_City");
        }
    }

    @BeforeEach
    void preparar() {
        when(sesionMongo.id()).thenReturn(CONVERSACION);
        when(clienteService.revalidar(CLIENTE)).thenReturn(Optional.of(perfil()));
        when(memoria.obtenerConversacionVigentePropia(eq(CONVERSACION), anyString(), eq(CLIENTE)))
                .thenReturn(Optional.of(sesionMongo));
        when(memoria.listarTurnosDeConversacion(anyString(), any())).thenReturn(List.of());
    }

    @Test
    void sinMongoLaConsultaResponde200YConservaPreguntaClienteYConversacion() throws Exception {
        when(memoria.asegurarConversacionConIdReservado(anyString(), anyString(), eq(CLIENTE)))
                .thenThrow(new DataAccessResourceFailureException("mongodb://localhost:27017"));
        when(memoria.listarTurnosDeConversacion(anyString(), any()))
                .thenThrow(new DataAccessResourceFailureException("127.0.0.1"));

        MockHttpSession http = sesionHttp();
        String html = pagina(post("/home").session(http).with(csrf())
                .param("consulta", PREGUNTA).param("modo", "hibrida"));

        assertThat(html).contains(AVISO_CONOCIMIENTO).contains(PREGUNTA).contains("value=\"hibrida\" selected");
        assertThat(html).doesNotContain("Buscar en texto").doesNotContain("Exception")
                .doesNotContain("mongodb").doesNotContain("127.0.0.1").doesNotContain("jdbc:");
        assertThat(http.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(CLIENTE);
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isEqualTo(CONVERSACION);
    }

    @Test
    void sinMongoLaPantallaPrincipalTambienResponde200() throws Exception {
        when(memoria.obtenerConversacionVigentePropia(anyString(), anyString(), eq(CLIENTE)))
                .thenThrow(new DataAccessResourceFailureException("MongoTimeoutException"));

        MockHttpSession http = sesionHttp();
        String html = pagina(get("/home").session(http));

        assertThat(html).contains("No pudimos consultar la conversación en este momento. Inténtalo de nuevo.")
                .doesNotContain("Tu consulta se conservó")
                .doesNotContain("Exception").doesNotContain("MongoTimeout");
        assertThat(http.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(CLIENTE);
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isEqualTo(CONVERSACION);
    }

    @Test
    void sinPostgresqlConservaLaSeleccionYAlVolverElClienteSigueIdentificado() throws Exception {
        when(clienteService.revalidar(CLIENTE)).thenThrow(new ExcepcionDatosCliente());
        when(memoria.asegurarConversacionConIdReservado(anyString(), anyString(), eq(CLIENTE))).thenReturn(sesionMongo);
        when(copilotoService.responder(anyString(), eq(TipoBusqueda.HIBRIDA), eq(CLIENTE), anyString()))
                .thenThrow(new ExcepcionEmbeddings(ExcepcionEmbeddings.Codigo.SERVICIO_NO_DISPONIBLE, "vectores"));
        MockHttpSession http = sesionHttp();

        String caido = pagina(post("/home").session(http).with(csrf())
                .param("consulta", PREGUNTA).param("modo", "hibrida"));

        assertThat(caido).contains(AVISO_CLIENTE).contains(PREGUNTA).doesNotContain("Exception");
        assertThat(http.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(CLIENTE);
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isEqualTo(CONVERSACION);

        doReturn(Optional.of(perfil())).when(clienteService).revalidar(CLIENTE);

        String recuperado = pagina(get("/home").session(http));
        assertThat(recuperado).contains("Nuria Fallos");
    }

    @Test
    void unClienteInexistenteSeQuitaDeLaSesion() throws Exception {
        when(clienteService.revalidar(CLIENTE)).thenReturn(Optional.empty());
        MockHttpSession http = sesionHttp();

        pagina(get("/home").session(http));

        assertThat(http.getAttribute(ClienteController.CLIENTE_SESION)).isNull();
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isNull();
    }

    @Test
    void buscarEnTextoSoloApareceCuandoFallanLosVectores() throws Exception {
        when(memoria.asegurarConversacionConIdReservado(anyString(), anyString(), eq(CLIENTE))).thenReturn(sesionMongo);
        when(copilotoService.responder(anyString(), eq(TipoBusqueda.HIBRIDA), eq(CLIENTE), anyString()))
                .thenThrow(new ExcepcionEmbeddings(
                        ExcepcionEmbeddings.Codigo.SERVICIO_NO_DISPONIBLE, "http://127.0.0.1:8082/v1/embeddings"));

        String html = pagina(post("/home").session(sesionHttp()).with(csrf())
                .param("consulta", PREGUNTA).param("modo", "hibrida"));

        assertThat(html).contains("No pude usar la búsqueda de vectores")
                .contains("Buscar en texto")
                .contains("name=\"_csrf\"")
                .contains("value=\"texto\"")
                .contains("value=\"hibrida\" selected")
                .contains(PREGUNTA)
                .doesNotContain("Exception")
                .doesNotContain("127.0.0.1");
    }

    @Test
    void elHistorialAvisaYOfreceReintentarSinDecirQueNoExiste() throws Exception {
        when(historial.listar(anyLong(), any(), anyInt(), anyInt()))
                .thenThrow(new DataAccessResourceFailureException("mongo"));

        String html = pagina(get("/historial").session(sesionHttp()));

        assertThat(html).contains("Reintentar").contains("No pudimos consultar el historial")
                .doesNotContain("No encontramos esa conversación")
                .doesNotContain("Exception");
    }

    @Test
    void laReservaDeLaConversacionCaidaConservaLaPregunta() throws Exception {
        when(memoria.obtenerConversacionVigentePropia(eq(CONVERSACION), anyString(), eq(CLIENTE)))
                .thenThrow(new DataAccessResourceFailureException("mongo"));

        String html = pagina(post("/home").session(sesionHttp()).with(csrf())
                .param("consulta", PREGUNTA).param("modo", "hibrida"));

        assertThat(html).contains(AVISO_CONOCIMIENTO).contains(PREGUNTA).doesNotContain("Exception");
    }

    @Test
    void elDetalleDeHistorialSinMongoAvisaYNoResponde404() throws Exception {
        when(historial.abrir(eq(CONVERSACION), eq(CLIENTE)))
                .thenThrow(new DataAccessResourceFailureException("mongo"));

        MvcResult resultado = mockMvc.perform(get("/historial/" + CONVERSACION).session(sesionHttp()))
                .andExpect(status().isOk())
                .andReturn();
        String html = resultado.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(html).contains("Reintentar").contains("No pudimos consultar el historial")
                .doesNotContain("No encontramos esa conversación");
        assertThat(resultado.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void elHistorialConPostgresqlCaidoSigueMostrandoLaListaDelCliente() throws Exception {
        when(clienteService.revalidar(CLIENTE)).thenThrow(new ExcepcionDatosCliente());
        when(historial.listar(eq(CLIENTE), any(), anyInt(), anyInt())).thenReturn(new PaginaConversaciones(
                List.of(new ResumenConversacion("s1", "Garantía guardada", Instant.parse("2026-12-12T16:00:00Z"), "prueba.it.fallos")),
                1, 50, 1, 1, false));

        String html = pagina(get("/historial").session(sesionHttp()));

        assertThat(html).contains("Garantía guardada")
                .doesNotContain("Identifica al cliente para ver su historial");
    }

    @Test
    void seleccionarConPostgresqlCaidoNoReemplazaAlCliente() throws Exception {
        when(clienteService.revalidar(99L)).thenThrow(new ExcepcionDatosCliente());
        MockHttpSession http = sesionHttp();

        mockMvc.perform(post("/clientes/seleccionar").session(http).with(csrf()).param("clienteId", "99"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"))
                .andExpect(flash().attribute("errorIdentificacion",
                        "No pudimos confirmar ese cliente. Vuelve a identificarlo."));

        assertThat(http.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(CLIENTE);
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isEqualTo(CONVERSACION);
    }

    @Test
    void identificarConPostgresqlCaidoConservaLaSeleccion() throws Exception {
        when(clienteService.identificar(any(), any())).thenReturn(ResultadoIdentificacionCliente.de(
                EstadoIdentificacionCliente.ERROR, List.of(), "No pudimos consultar los clientes en este momento."));
        MockHttpSession http = sesionHttp();
        http.setAttribute(ClienteController.CONVERSACION_FINALIZADA_SESION, "finalizada");
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION, new CierrePendiente(CONVERSACION, 1L, null));

        mockMvc.perform(post("/clientes/identificar").session(http).with(csrf()).param("campo", "nombre").param("criterio", "Ana"))
                .andExpect(status().is3xxRedirection());

        assertThat(http.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(CLIENTE);
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isEqualTo(CONVERSACION);
        assertThat(http.getAttribute(ClienteController.CONVERSACION_FINALIZADA_SESION)).isEqualTo("finalizada");
        assertThat(http.getAttribute(CierrePendiente.ATRIBUTO_SESION)).isNotNull();
    }

    @Test
    void identificarConPostgresqlCaidoMuestraElAviso() throws Exception {
        when(clienteService.identificar(any(), any())).thenReturn(ResultadoIdentificacionCliente.de(
                EstadoIdentificacionCliente.ERROR, List.of(),
                "No pudimos consultar los clientes en este momento. Inténtalo de nuevo."));
        MockHttpSession http = new MockHttpSession();

        mockMvc.perform(post("/clientes/identificar").session(http).with(csrf()).param("campo", "nombre").param("criterio", "Ana"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"));

        String html = pagina(get("/home").session(http));
        assertThat(html).contains("No pudimos consultar los clientes en este momento. Inténtalo de nuevo.");
    }

    @Test
    void terminarSinMongoRedirigeConElAvisoNuevo() throws Exception {
        when(cierre.preparar(anyString(), anyString(), eq(CLIENTE)))
                .thenThrow(new DataAccessResourceFailureException("mongo"));
        MockHttpSession http = sesionHttp();

        mockMvc.perform(post("/home/terminar").session(http).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"))
                .andExpect(flash().attribute("errorSistema",
                        "No pudimos terminar la conversación en este momento. Inténtalo de nuevo."));

        String html = pagina(get("/home").session(http));
        assertThat(html).contains("No pudimos terminar la conversación en este momento. Inténtalo de nuevo.")
                .doesNotContain("No hay resumen para guardar")
                .doesNotContain("Tu consulta se conservó");
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isEqualTo(CONVERSACION);
    }

    @Test
    void losTurnosAnterioresSiguenVisiblesCuandoFallanLosVectores() throws Exception {
        when(memoria.asegurarConversacionConIdReservado(anyString(), anyString(), eq(CLIENTE))).thenReturn(sesionMongo);
        when(memoria.listarTurnosDeConversacion(eq(CONVERSACION), any())).thenReturn(List.of(turnoPrevio()));
        when(historial.rastros(eq(CONVERSACION), eq(1))).thenReturn(List.of(rastroPrevio()));
        when(copilotoService.responder(anyString(), eq(TipoBusqueda.HIBRIDA), eq(CLIENTE), anyString()))
                .thenThrow(new ExcepcionEmbeddings(ExcepcionEmbeddings.Codigo.SERVICIO_NO_DISPONIBLE, "vectores"));

        String html = pagina(post("/home").session(sesionHttp()).with(csrf())
                .param("consulta", PREGUNTA).param("modo", "hibrida"));

        assertThat(html).contains("turno-previo-visible").contains("rastro-previo-visible")
                .contains("Cómo se obtuvo la respuesta")
                .contains("Buscar en texto").contains(PREGUNTA);
    }

    @Test
    void guardarResumenSinMongoRedirigeConElAvisoNuevo() throws Exception {
        when(cierre.guardarResumen(any(), anyString(), anyString(), eq(CLIENTE)))
                .thenThrow(new DataAccessResourceFailureException("mongo"));
        MockHttpSession http = sesionHttp();
        http.setAttribute(CierrePendiente.ATRIBUTO_SESION,
                new CierrePendiente(CONVERSACION, 1L, "Resumen de la lámpara"));

        mockMvc.perform(post("/home/terminar/guardar").session(http).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"))
                .andExpect(flash().attribute("errorSistema",
                        "No pudimos terminar la conversación en este momento. Inténtalo de nuevo."));

        String html = pagina(get("/home").session(http));
        assertThat(html).contains("No pudimos terminar la conversación en este momento. Inténtalo de nuevo.")
                .doesNotContain("Resumen guardado en la memoria del cliente");
        assertThat(http.getAttribute(ConversacionMemoriaService.CONVERSACION_SESION)).isEqualTo(CONVERSACION);
    }

    private String pagina(org.springframework.test.web.servlet.RequestBuilder peticion) throws Exception {
        MvcResult resultado = mockMvc.perform(peticion).andExpect(status().isOk()).andReturn();
        return resultado.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static MockHttpSession sesionHttp() {
        MockHttpSession sesion = new MockHttpSession();
        sesion.setAttribute(ClienteController.CLIENTE_SESION, CLIENTE);
        sesion.setAttribute(ConversacionMemoriaService.CONVERSACION_SESION, CONVERSACION);
        return sesion;
    }

    private static VistaRastro rastroPrevio() {
        return new VistaRastro(
                "turn-previo",
                List.of(), List.of(), List.of(), List.of(),
                null,
                Duration.ofMillis(850),
                "rastro-previo-visible");
    }

    private static VistaTurno turnoPrevio() {
        return new VistaTurno(
                EstadoRespuestaCopiloto.FALLO_MODELO,
                "turno-previo-visible",
                "Híbrida",
                "2026-12-12T16:00:00Z",
                "12 dic 2026, 10:00:00 CST (UTC−06:00)",
                List.of(), List.of(), List.of(),
                null,
                "No pudimos generar la respuesta.",
                "",
                List.of(), List.of(), List.of(), List.of()
        );
    }

    private static ClientePerfil perfil() {
        return new ClientePerfil(CLIENTE, "Nuria", "Fallos", "nuria@correo.demo", "+525500010007", 1L);
    }
}
