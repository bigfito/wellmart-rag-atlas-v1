package cloud.bigfito.rag.controller.conversacion;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import cloud.bigfito.rag.controller.cliente.ClienteController;
import cloud.bigfito.rag.controller.historial.HistorialController;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.cliente.ClientePerfil;
import cloud.bigfito.rag.model.cliente.ExcepcionDatosCliente;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({ConversacionController.class, HistorialController.class})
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

        assertThat(html).contains(AVISO_CONOCIMIENTO).doesNotContain("Exception").doesNotContain("MongoTimeout");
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

    private static ClientePerfil perfil() {
        return new ClientePerfil(CLIENTE, "Nuria", "Fallos", "nuria@correo.demo", "+525500010007", 1L);
    }
}
