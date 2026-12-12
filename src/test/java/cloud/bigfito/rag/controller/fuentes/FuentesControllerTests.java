package cloud.bigfito.rag.controller.fuentes;

import java.util.ArrayList;
import java.util.List;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cloud.bigfito.rag.config.busqueda.BusquedaProperties;
import cloud.bigfito.rag.model.busqueda.ColeccionConocimiento;
import cloud.bigfito.rag.model.busqueda.OrigenHibrido;
import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser(username = "prueba.it.fuentes")
@WebMvcTest(FuentesController.class)
class FuentesControllerTests {

    private static final String CONSULTA = "envio-demo";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BusquedaConocimientoService busqueda;

    @MockitoBean
    private BusquedaProperties propiedades;

    @BeforeEach
    void limiteDeLaPantalla() {
        when(propiedades.limiteMaximo()).thenReturn(50);
    }

    @Test
    @DisplayName("sin consulta no busca y pide escribir")
    void sinConsultaNoBuscaYPideEscribir() throws Exception {
        mockMvc.perform(get("/fuentes"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Escribe una consulta")))
                .andExpect(content().string(containsString("Volver a la consulta")))
                .andExpect(content().string(containsString("href=\"/home\"")));

        verifyNoInteractions(busqueda);
    }

    @Test
    @DisplayName("la híbrida es el tipo por omisión y pagina las dos listas sin perder la otra página")
    void laHibridaPaginaLasDosListasSinPerderLaOtraPagina() throws Exception {
        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.HIBRIDA), eq(50)))
                .thenReturn(resultados(TipoBusqueda.HIBRIDA, 15, 12));

        mockMvc.perform(get("/fuentes")
                        .param("consulta", CONSULTA)
                        .param("paginaFaqs", "2")
                        .param("paginaPoliticas", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("FAQ-011")))
                .andExpect(content().string(not(containsString("FAQ-001"))))
                .andExpect(content().string(containsString("POL-011")))
                .andExpect(content().string(containsString("paginaPoliticas=2")))
                .andExpect(content().string(containsString("paginaFaqs=2")))
                .andExpect(content().string(containsString("consulta=" + CONSULTA)))
                .andExpect(content().string(containsString("Texto y semántica")));

        verify(busqueda, times(1)).buscar(CONSULTA, TipoBusqueda.HIBRIDA, 50);
    }

    @Test
    @DisplayName("el tipo texto muestra más de una página")
    void elTipoTextoMuestraMasDeUnaPagina() throws Exception {
        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.TEXTO), eq(50)))
                .thenReturn(resultados(TipoBusqueda.TEXTO, 11, 1));

        mockMvc.perform(get("/fuentes").param("consulta", CONSULTA).param("tipo", "texto").param("paginaFaqs", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("FAQ-011")))
                .andExpect(content().string(containsString("tipo=texto")));
    }

    @Test
    @DisplayName("el tipo semántica muestra más de una página")
    void elTipoSemanticaMuestraMasDeUnaPagina() throws Exception {
        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.SEMANTICA), eq(50)))
                .thenReturn(resultados(TipoBusqueda.SEMANTICA, 11, 1));

        mockMvc.perform(get("/fuentes").param("consulta", CONSULTA).param("tipo", "semantica").param("paginaFaqs", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("FAQ-011")))
                .andExpect(content().string(containsString("tipo=semantica")));
    }

    @Test
    @DisplayName("cambiar el orden conserva la consulta y la página de la otra lista")
    void cambiarElOrdenConservaLaConsultaYLaPaginaDeLaOtraLista() throws Exception {
        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.TEXTO), eq(50)))
                .thenReturn(resultadosDesordenados());

        String html = mockMvc.perform(get("/fuentes")
                        .param("consulta", CONSULTA)
                        .param("tipo", "texto")
                        .param("ordenFaqs", "identificador-desc")
                        .param("paginaPoliticas", "2"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(html.indexOf("FAQ-Z")).isLessThan(html.indexOf("FAQ-A"));
        assertThat(html).contains("consulta=" + CONSULTA).contains("paginaPoliticas=2").contains("ordenFaqs=identificador-desc");
    }

    @Test
    @DisplayName("si fallan los vectores se ofrece texto y no se cambia el tipo en silencio")
    void siFallanLosVectoresSeOfreceTextoSinCambiarElTipo() throws Exception {
        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.HIBRIDA), eq(50)))
                .thenThrow(new ExcepcionEmbeddings(
                        ExcepcionEmbeddings.Codigo.SERVICIO_NO_DISPONIBLE,
                        "No se pudo conectar con el servicio local de embeddings."
                ));

        mockMvc.perform(get("/fuentes").param("consulta", CONSULTA).param("tipo", "hibrida"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(FuentesController.AVISO_VECTORES)))
                .andExpect(content().string(containsString("tipo=texto")))
                .andExpect(content().string(containsString("selected=\"selected\"")))
                .andExpect(content().string(containsString("value=\"hibrida\"")));

        verify(busqueda, never()).buscar(eq(CONSULTA), eq(TipoBusqueda.TEXTO), anyInt());
    }

    @Test
    @DisplayName("la página responde sin una clave de Claude")
    void laPaginaRespondeSinUnaClaveDeClaude() throws Exception {
        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.TEXTO), eq(50)))
                .thenReturn(resultados(TipoBusqueda.TEXTO, 1, 1));

        mockMvc.perform(get("/fuentes").param("consulta", CONSULTA).param("tipo", "texto"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("ANTHROPIC"))))
                .andExpect(content().string(not(containsString("api-key"))))
                .andExpect(content().string(containsString("Volver a los resultados")));
    }

    @Test
    @DisplayName("el texto de la consulta no se escribe en el log")
    void elTextoDeLaConsultaNoSeEscribeEnElLog() throws Exception {
        when(busqueda.buscar(eq("SECRETO-UNICO-XYZ"), eq(TipoBusqueda.TEXTO), eq(50)))
                .thenReturn(resultados(TipoBusqueda.TEXTO, 1, 0));
        Logger logger = (Logger) LoggerFactory.getLogger(FuentesController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            mockMvc.perform(get("/fuentes").param("consulta", "SECRETO-UNICO-XYZ").param("tipo", "texto"))
                    .andExpect(status().isOk());
            assertThat(appender.list).allSatisfy(evento ->
                    assertThat(evento.getFormattedMessage()).doesNotContain("SECRETO-UNICO-XYZ"));
        } finally {
            logger.detachAppender(appender);
        }
    }

    @Test
    @DisplayName("un fallo de la base muestra el error y no finge cero resultados")
    void unFalloDeLaBaseMuestraElError() throws Exception {
        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.TEXTO), eq(50)))
                .thenThrow(new DataAccessResourceFailureException("caída simulada"));

        mockMvc.perform(get("/fuentes").param("consulta", CONSULTA).param("tipo", "texto"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(FuentesController.ERROR_BUSQUEDA)))
                .andExpect(content().string(not(containsString("No hay preguntas frecuentes vigentes"))));
    }

    private static ResultadosBusqueda resultados(TipoBusqueda tipo, int faqs, int politicas) {
        return new ResultadosBusqueda(CONSULTA, tipo, serie(faqs, "FAQ-", ColeccionConocimiento.FAQ), serie(politicas, "POL-", ColeccionConocimiento.POLICY));
    }

    private static ResultadosBusqueda resultadosDesordenados() {
        List<ResultadoFuente> faqs = List.of(
                fuente(1, 0.1d, "FAQ-Z", ColeccionConocimiento.FAQ),
                fuente(2, 0.9d, "FAQ-A", ColeccionConocimiento.FAQ)
        );
        List<ResultadoFuente> politicas = serie(12, "POL-", ColeccionConocimiento.POLICY);
        return new ResultadosBusqueda(CONSULTA, TipoBusqueda.TEXTO, faqs, politicas);
    }

    private static List<ResultadoFuente> serie(int cantidad, String prefijo, ColeccionConocimiento coleccion) {
        List<ResultadoFuente> lista = new ArrayList<>();
        for (int i = 1; i <= cantidad; i++) {
            lista.add(fuente(i, cantidad - i + 1d, prefijo + String.format("%03d", i), coleccion));
        }
        return lista;
    }

    private static ResultadoFuente fuente(int posicion, double puntaje, String id, ColeccionConocimiento coleccion) {
        OrigenHibrido origen = new OrigenHibrido(1, 2);
        return new ResultadoFuente(
                posicion, puntaje, id, coleccion, id, coleccion == ColeccionConocimiento.POLICY ? 5 : null,
                "Título " + id, null, "Fragmento " + id, null, "Completo " + id,
                coleccion.nombreColeccion(), "cat", 1, "MX", "es",
                "2026-12-10", null, null, coleccion.estadoVigente(), 1, false, origen
        );
    }
}
