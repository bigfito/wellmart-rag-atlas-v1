package cloud.bigfito.rag;

import java.util.List;

import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Resultados de /fuentes contra MongoDB, mongot y embeddings reales, sin Claude (RF-31 y RF-23).
 */
@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "prueba.it.fuentes")
@TestPropertySource(properties = "spring.ai.anthropic.api-key=clave-simulada-integracion")
class FuentesIntegracionIT {

    private static final List<String> NO_VIGENTES = List.of(
            "FAQ-DESC-016", "FAQ-FIDE-016", "POL-DEVO-011", "POL-ENVI-006", "POL-PROM-006"
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BusquedaConocimientoService busqueda;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    @DisplayName("los tres tipos devuelven resultados en la página")
    void losTresTiposDevuelvenResultadosEnLaPagina() throws Exception {
        for (TipoBusqueda tipo : TipoBusqueda.values()) {
            mockMvc.perform(get("/fuentes")
                            .param("consulta", "¿cuántos días tengo para regresar algo que ya no quiero?")
                            .param("tipo", tipo.codigo()))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("fuente-")))
                    .andExpect(content().string(containsString("Volver a la consulta")));
        }
    }

    @Test
    @DisplayName("la búsqueda de texto encuentra BIENVENIDA")
    void laBusquedaDeTextoEncuentraBienvenida() throws Exception {
        mockMvc.perform(get("/fuentes").param("consulta", "BIENVENIDA").param("tipo", "texto"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("FAQ-DESC-002")))
                .andExpect(content().string(containsString("POL-PROM-002")));
    }

    @Test
    @DisplayName("ningún documento no vigente aparece en ninguna página")
    void ningunDocumentoNoVigenteApareceEnNingunaPagina() throws Exception {
        for (TipoBusqueda tipo : TipoBusqueda.values()) {
            ResultadosBusqueda resultados = busqueda.buscar("devolución", tipo, 50);
            assertThat(identificadores(resultados)).doesNotContainAnyElementsOf(NO_VIGENTES);
            for (int pagina = 1; pagina <= 5; pagina++) {
                String html = mockMvc.perform(get("/fuentes")
                                .param("consulta", "devolución")
                                .param("tipo", tipo.codigo())
                                .param("paginaFaqs", String.valueOf(pagina))
                                .param("paginaPoliticas", String.valueOf(pagina)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
                for (String prohibido : NO_VIGENTES) {
                    assertThat(html).doesNotContain("fuente-" + prohibido);
                    assertThat(html).doesNotContain(prohibido + "#");
                    assertThat(html).doesNotContain(prohibido + ", sección");
                }
            }
        }
    }

    @Test
    @DisplayName("una consulta con más de 10 resultados se pagina")
    void unaConsultaConMasDeDiezResultadosSePagina() throws Exception {
        String html = mockMvc.perform(get("/fuentes").param("consulta", "pedido").param("tipo", "texto"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("paginaFaqs=2")))
                .andExpect(content().string(not(containsString("FAQ-DESC-016"))))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String paginaDos = mockMvc.perform(get("/fuentes")
                        .param("consulta", "pedido")
                        .param("tipo", "texto")
                        .param("paginaFaqs", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("consulta=pedido")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(paginaDos).isNotEqualTo(html);
    }

    private static List<String> identificadores(ResultadosBusqueda resultados) {
        return java.util.stream.Stream.concat(resultados.faqs().stream(), resultados.politicas().stream())
                .map(ResultadoFuente::id)
                .toList();
    }
}
