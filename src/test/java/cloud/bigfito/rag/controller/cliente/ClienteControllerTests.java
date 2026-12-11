package cloud.bigfito.rag.controller.cliente;

import org.springframework.security.test.context.support.WithMockUser;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import cloud.bigfito.rag.controller.conversacion.ConversacionController;
import cloud.bigfito.rag.model.cliente.ClientePerfil;
import cloud.bigfito.rag.model.cliente.EstadoIdentificacionCliente;
import cloud.bigfito.rag.model.cliente.ResultadoIdentificacionCliente;
import cloud.bigfito.rag.service.cliente.ClienteService;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import cloud.bigfito.rag.service.pedido.PresentadorEstados;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUser(username = "maria.lopez")
@WebMvcTest({ClienteController.class, ConversacionController.class})
@Import(PresentadorEstados.class)
class ClienteControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ClienteService clienteService;

    @MockitoBean
    private CopilotoService copilotoService;

    @TestConfiguration
    static class ZonaTestConfig {
        @Bean
        ZoneId wellmartZoneId() {
            return ZoneId.of("America/Mexico_City");
        }
    }

    @Test
    void coincidenciaUnicaGuardaSoloElNumeroLongEnSesion() throws Exception {
        ClientePerfil ana = cliente(1, "Ana", "Solís");
        when(clienteService.identificar("ana.solis@correo.demo")).thenReturn(unico(ana));
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(post("/clientes/identificar").with(csrf()).session(session).param("criterio", "ana.solis@correo.demo"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/home"));

        assertThat(session.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(1L);
        assertThat(session.getAttribute(ClienteController.CLIENTE_SESION)).isInstanceOf(Long.class);
    }

    @Test
    void variasCoincidenciasNoSeleccionanYLaSeleccionSeRevalida() throws Exception {
        List<ClientePerfil> camilas = List.of(cliente(4, "Camila", "Hernández"), cliente(7, "Camila", "Torres"));
        ResultadoIdentificacionCliente varios = ResultadoIdentificacionCliente.de(
                EstadoIdentificacionCliente.VARIOS, camilas, ClienteService.MENSAJE_VARIOS
        );
        when(clienteService.identificar("Camila")).thenReturn(varios);
        when(clienteService.revalidar(7)).thenReturn(Optional.of(camilas.get(1)));
        MockHttpSession session = new MockHttpSession();

        mockMvc.perform(post("/clientes/identificar").with(csrf()).session(session).param("criterio", "Camila"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("resultadoIdentificacion", varios));
        assertThat(session.getAttribute(ClienteController.CLIENTE_SESION)).isNull();

        mockMvc.perform(get("/home").session(session)
                        .flashAttr("resultadoIdentificacion", varios)
                        .flashAttr("criterioCliente", "Camila"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Camila Hernández")))
                .andExpect(content().string(containsString("Camila Torres")))
                .andExpect(content().string(containsString("Seleccionar a Camila Torres, cliente 7")))
                .andExpect(content().string(containsString("action=\"/clientes/seleccionar\"")));

        mockMvc.perform(post("/clientes/seleccionar").with(csrf()).session(session).param("clienteId", "7"))
                .andExpect(status().is3xxRedirection());
        verify(clienteService).revalidar(7);
        assertThat(session.getAttribute(ClienteController.CLIENTE_SESION)).isEqualTo(7L);
    }

    @Test
    void seleccionManipuladaCeroONegativaNoQuedaEnSesion() throws Exception {
        for (String valor : new String[]{"999", "0", "-1", "texto"}) {
            if ("999".equals(valor)) {
                when(clienteService.revalidar(999)).thenReturn(Optional.empty());
            }
            MockHttpSession session = new MockHttpSession();
            session.setAttribute(ClienteController.CLIENTE_SESION, 1L);

            mockMvc.perform(post("/clientes/seleccionar").with(csrf()).session(session).param("clienteId", valor))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(flash().attribute("errorIdentificacion", ClienteController.ERROR_SELECCION));

            assertThat(session.getAttribute(ClienteController.CLIENTE_SESION)).isNull();
        }
    }

    @Test
    void cambiarYQuitarClienteLimpianLaSesion() throws Exception {
        for (String accion : new String[]{"cambiar", "quitar"}) {
            MockHttpSession session = new MockHttpSession();
            session.setAttribute(ClienteController.CLIENTE_SESION, 1L);

            mockMvc.perform(post("/clientes/" + accion).with(csrf()).session(session))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/home"));

            assertThat(session.getAttribute(ClienteController.CLIENTE_SESION)).isNull();
        }
    }

    @Test
    void homeMuestraFichaRevalidadaOConsultaGeneralSinCliente() throws Exception {
        ClientePerfil ana = cliente(1, "Ana", "Solís");
        when(clienteService.revalidar(1)).thenReturn(Optional.of(ana));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(ClienteController.CLIENTE_SESION, 1L);

        mockMvc.perform(get("/home").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Cliente identificado")))
                .andExpect(content().string(containsString("Ana Solís")))
                .andExpect(content().string(containsString("action=\"/clientes/quitar\"")))
                .andExpect(content().string(not(containsString("Consulta general"))));

        mockMvc.perform(get("/home"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sin cliente identificado, la consulta será general.")))
                .andExpect(content().string(containsString("method=\"post\"")))
                .andExpect(content().string(containsString("action=\"/clientes/identificar\"")));
    }

    @Test
    void clienteInvalidoEnSesionSeRetiraAntesDeConsultar() throws Exception {
        when(clienteService.revalidar(99)).thenReturn(Optional.empty());
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(ClienteController.CLIENTE_SESION, 99L);

        mockMvc.perform(get("/home").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Identifica al cliente")));

        assertThat(session.getAttribute(ClienteController.CLIENTE_SESION)).isNull();
    }

    private static ResultadoIdentificacionCliente unico(ClientePerfil cliente) {
        return ResultadoIdentificacionCliente.de(EstadoIdentificacionCliente.UNICO, List.of(cliente), null);
    }

    private static ClientePerfil cliente(long id, String nombre, String apellido) {
        return new ClientePerfil(id, nombre, apellido, "cliente@correo.demo", "+525500010001", 2);
    }
}
