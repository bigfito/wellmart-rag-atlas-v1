package cloud.bigfito.rag.service.cliente;

import java.util.List;

import cloud.bigfito.rag.model.cliente.ClientePerfil;
import cloud.bigfito.rag.model.cliente.ClientePorFolio;
import cloud.bigfito.rag.model.cliente.CriterioBusquedaCliente;
import cloud.bigfito.rag.model.cliente.EstadoIdentificacionCliente;
import cloud.bigfito.rag.model.cliente.ExcepcionDatosCliente;
import cloud.bigfito.rag.model.cliente.ResultadoIdentificacionCliente;
import cloud.bigfito.rag.repository.cliente.PantallaClienteRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ClienteServiceTests {

    @Mock
    private PantallaClienteRepository repository;

    @InjectMocks
    private ClienteService service;

    @Test
    void identificaPorCorreo() {
        when(repository.buscarPorCorreo("ana.solis@correo.demo")).thenReturn(List.of(cliente(1, "Ana", "Solís")));

        ResultadoIdentificacionCliente resultado = service.identificar(" ana.solis@correo.demo ");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.UNICO);
        assertThat(resultado.unico().clienteId()).isEqualTo(1L);
    }

    @Test
    void identificaPorTelefonoNormalizado() {
        List<String> candidatos = CriterioBusquedaCliente.detectar("55 0001-0001").telefonosCandidatos();
        when(repository.buscarPorTelefono(candidatos)).thenReturn(List.of(cliente(1, "Ana", "Solís")));

        ResultadoIdentificacionCliente resultado = service.identificar("55 0001-0001");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.UNICO);
        verify(repository).buscarPorTelefono(candidatos);
    }

    @Test
    void telefonoSinCodigoPuedeEncontrarClienteDeOtroPais() {
        List<String> candidatos = CriterioBusquedaCliente.detectar("100010003").telefonosCandidatos();
        when(repository.buscarPorTelefono(candidatos))
                .thenReturn(List.of(cliente(3, "Camila", "Restrepo")));

        ResultadoIdentificacionCliente resultado = service.identificar("100010003");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.UNICO);
        assertThat(resultado.unico().clienteId()).isEqualTo(3L);
        assertThat(candidatos).contains("+57100010003");
    }

    @Test
    void identificaPorNumeroDeCliente() {
        when(repository.buscarPorNumero(1)).thenReturn(List.of(cliente(1, "Ana", "Solís")));

        ResultadoIdentificacionCliente resultado = service.identificar("1");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.UNICO);
        verify(repository).buscarPorNumero(1);
    }

    @Test
    void identificaPorNombreParcial() {
        when(repository.buscarPorNombre("Solís")).thenReturn(List.of(cliente(1, "Ana", "Solís")));

        ResultadoIdentificacionCliente resultado = service.identificar("Solís");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.UNICO);
        verify(repository).buscarPorNombre("Solís");
    }

    @Test
    void identificaTitularPorFolio() {
        ClientePorFolio titular = new ClientePorFolio(
                1L, "Ana", "Solís", "ana.solis@correo.demo", "+525500010001", "WM-0010"
        );
        when(repository.buscarPorFolio("WM-0010")).thenReturn(List.of(titular));
        when(repository.buscarPorNumero(1)).thenReturn(List.of(cliente(1, "Ana", "Solís")));

        ResultadoIdentificacionCliente resultado = service.identificar("wm-0010");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.UNICO);
        assertThat(resultado.unico().nombreCompleto()).isEqualTo("Ana Solís");
    }

    @Test
    void devuelveVariasCoincidenciasParaSeleccionExplicita() {
        when(repository.buscarPorNombre("Camila")).thenReturn(List.of(
                cliente(4, "Camila", "Hernández"), cliente(7, "Camila", "Torres")
        ));

        ResultadoIdentificacionCliente resultado = service.identificar("Camila");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.VARIOS);
        assertThat(resultado.coincidencias()).hasSize(2);
        assertThat(resultado.mensaje()).contains("varias coincidencias");
    }

    @Test
    void informaCuandoNoHayCoincidencias() {
        when(repository.buscarPorCorreo("nadie@correo.demo")).thenReturn(List.of());

        ResultadoIdentificacionCliente resultado = service.identificar("nadie@correo.demo");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.NINGUNO);
        assertThat(resultado.coincidencias()).isEmpty();
    }

    @Test
    void rechazaVacioYNumerosCeroONegativosSinConsultar() {
        assertThat(service.identificar(" ").estado()).isEqualTo(EstadoIdentificacionCliente.INVALIDO);
        assertThat(service.identificar("0").estado()).isEqualTo(EstadoIdentificacionCliente.INVALIDO);
        assertThat(service.identificar("-2").estado()).isEqualTo(EstadoIdentificacionCliente.INVALIDO);
        assertThat(service.revalidar(0)).isEmpty();
        assertThat(service.revalidar(-2)).isEmpty();
    }

    @Test
    void convierteFalloDePostgresqlEnResultadoControlado() {
        when(repository.buscarPorNombre("Ana")).thenThrow(new DataAccessResourceFailureException("caída simulada"));

        ResultadoIdentificacionCliente resultado = service.identificar("Ana");

        assertThat(resultado.estado()).isEqualTo(EstadoIdentificacionCliente.ERROR);
        assertThat(resultado.mensaje()).doesNotContain("simulada");
        assertThat(service.revalidar(1)).isEmpty();
    }

    @Test
    void revalidarDistingueClienteInexistenteDeBaseCaida() {
        when(repository.buscarPorNumero(8L)).thenReturn(List.of());
        assertThat(service.revalidar(8L)).isEmpty();

        when(repository.buscarPorNumero(8L)).thenThrow(new DataAccessResourceFailureException("caída"));
        assertThatThrownBy(() -> service.revalidar(8L)).isInstanceOf(ExcepcionDatosCliente.class);
    }

    private static ClientePerfil cliente(long id, String nombre, String apellido) {
        return new ClientePerfil(id, nombre, apellido, "cliente@correo.demo", "+525500010001", 2);
    }
}
