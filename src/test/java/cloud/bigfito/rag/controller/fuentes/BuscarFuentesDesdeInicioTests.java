package cloud.bigfito.rag.controller.fuentes;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cloud.bigfito.rag.controller.conversacion.ConversacionController;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import cloud.bigfito.rag.service.cliente.ClienteService;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import cloud.bigfito.rag.service.pedido.PresentadorEstados;
import cloud.bigfito.rag.config.busqueda.BusquedaProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * El botón «Buscar fuentes» arma un GET con la consulta y el tipo, sin el token de la consulta.
 */
@WithMockUser(username = "prueba.it.cuatro")
@WebMvcTest({ConversacionController.class, FuentesController.class})
@Import({PresentadorEstados.class, BuscarFuentesDesdeInicioTests.ZonaTestConfig.class})
class BuscarFuentesDesdeInicioTests {

    private static final String CONSULTA = "dias de devolucion";
    private static final Pattern NOMBRE_CAMPO = Pattern.compile("name=\"([^\"]+)\"");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CopilotoService copilotoService;

    @MockitoBean
    private ClienteService clienteService;

    @MockitoBean
    private BusquedaConocimientoService busqueda;

    @MockitoBean
    private BusquedaProperties propiedades;

    @BeforeEach
    void limiteDeLaPantalla() {
        when(propiedades.limiteMaximo()).thenReturn(50);
    }

    @Test
    @DisplayName("Buscar fuentes desde inicio envía el tipo texto y la página lo deja seleccionado")
    void buscarFuentesDesdeInicioEnviaElTipoTexto() throws Exception {
        String inicio = html(get("/home"));
        String formulario = formularioFuentes(inicio);
        String script = new String(new ClassPathResource("static/js/fuentes.js").getContentAsByteArray(), StandardCharsets.UTF_8);

        assertThat(inicio).contains("id=\"search-submit\"").contains("form=\"form-fuentes\"");
        assertThat(formulario).contains("method=\"get\"").contains("action=\"/fuentes\"").contains("name=\"tipo\"");
        assertThat(script)
                .contains("search-mode")
                .contains("fuentes-tipo")
                .contains("addEventListener(\"submit\"");

        when(busqueda.buscar(eq(CONSULTA), eq(TipoBusqueda.TEXTO), eq(50)))
                .thenReturn(new ResultadosBusqueda(CONSULTA, TipoBusqueda.TEXTO, List.of(), List.of()));

        String fuentes = html(get("/fuentes").param("consulta", CONSULTA).param("tipo", "texto"));

        assertThat(fuentes).containsPattern("value=\"texto\"\\s+selected=\"selected\">Texto</option>");
        assertThat(formularioDeClase(fuentes, "fuentes-busqueda")).doesNotContain("_csrf");
        verify(busqueda).buscar(eq(CONSULTA), eq(TipoBusqueda.TEXTO), eq(50));
    }

    @Test
    @DisplayName("la dirección de Buscar fuentes no contiene el token")
    void laDireccionDeBuscarFuentesNoContieneElToken() throws Exception {
        String inicio = html(get("/home"));
        String formulario = formularioFuentes(inicio);
        List<String> nombres = nombresDeCampos(formulario);

        assertThat(formulario).doesNotContain("_csrf");
        assertThat(nombres).containsExactly("consulta", "tipo");

        String accion = accion(formulario);
        String direccion = accion + "?consulta=" + CONSULTA + "&tipo=texto";
        assertThat(direccion).doesNotContain("_csrf").doesNotContain("modo=");
        assertThat(direccion).isEqualTo("/fuentes?consulta=" + CONSULTA + "&tipo=texto");
    }

    private String html(org.springframework.test.web.servlet.RequestBuilder peticion) throws Exception {
        return mockMvc.perform(peticion)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private static String formularioFuentes(String html) {
        return formularioDeClase(html, "id=\"form-fuentes\"");
    }

    private static String formularioDeClase(String html, String marca) {
        int id = html.indexOf(marca);
        assertThat(id).isGreaterThanOrEqualTo(0);
        int apertura = html.lastIndexOf("<form", id);
        int cierre = html.indexOf("</form>", id);
        assertThat(apertura).isGreaterThanOrEqualTo(0);
        assertThat(cierre).isGreaterThan(id);
        return html.substring(apertura, cierre);
    }

    private static List<String> nombresDeCampos(String formulario) {
        Matcher matcher = NOMBRE_CAMPO.matcher(formulario);
        List<String> nombres = new ArrayList<>();
        while (matcher.find()) {
            nombres.add(matcher.group(1));
        }
        return nombres;
    }

    private static String accion(String formulario) {
        int marca = formulario.indexOf("action=\"");
        assertThat(marca).isGreaterThanOrEqualTo(0);
        int inicio = marca + "action=\"".length();
        int fin = formulario.indexOf('"', inicio);
        return formulario.substring(inicio, fin);
    }

    @TestConfiguration
    static class ZonaTestConfig {
        @Bean
        java.time.ZoneId wellmartZoneId() {
            return java.time.ZoneId.of("America/Mexico_City");
        }
    }
}
