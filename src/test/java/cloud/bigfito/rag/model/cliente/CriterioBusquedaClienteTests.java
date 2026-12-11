package cloud.bigfito.rag.model.cliente;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CriterioBusquedaClienteTests {

    @Test
    void detectaFolioCorreoTelefonoNumeroYNombre() {
        assertThat(CriterioBusquedaCliente.detectar("wm-0010").tipo()).isEqualTo(TipoCriterioCliente.FOLIO);
        assertThat(CriterioBusquedaCliente.detectar("wm-0010").valor()).isEqualTo("WM-0010");
        assertThat(CriterioBusquedaCliente.detectar("ana@correo.demo").tipo()).isEqualTo(TipoCriterioCliente.CORREO);
        assertThat(CriterioBusquedaCliente.detectar("+52 55 0000 1001").tipo()).isEqualTo(TipoCriterioCliente.TELEFONO);
        assertThat(CriterioBusquedaCliente.detectar("5500010001").tipo()).isEqualTo(TipoCriterioCliente.TELEFONO);
        assertThat(CriterioBusquedaCliente.detectar("100010003").tipo()).isEqualTo(TipoCriterioCliente.TELEFONO);
        assertThat(CriterioBusquedaCliente.detectar("1").tipo()).isEqualTo(TipoCriterioCliente.NUMERO);
        assertThat(CriterioBusquedaCliente.detectar("Solís").tipo()).isEqualTo(TipoCriterioCliente.NOMBRE);
    }

    @Test
    void numeroDeClienteExigeQueSeaMayorQueCero() {
        assertThat(CriterioBusquedaCliente.detectar("1").numeroDeCliente()).isEqualTo(1L);
        assertThatThrownBy(() -> CriterioBusquedaCliente.detectar("0").numeroDeCliente())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mayor que cero");
        assertThatThrownBy(() -> CriterioBusquedaCliente.detectar("-2").numeroDeCliente())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mayor que cero");
    }

    @Test
    void telefonoSinCodigoPruebaLosSietePrefijosYConCodigoLoConserva() {
        List<String> candidatos = List.of(
                "+525500010001", "+575500010001", "+515500010001", "+565500010001",
                "+545500010001", "+345500010001", "+3515500010001"
        );
        assertThat(CriterioBusquedaCliente.detectar("5500010001").telefonosCandidatos())
                .isEqualTo(candidatos);
        assertThat(CriterioBusquedaCliente.detectar("550-001-0001").telefonosCandidatos())
                .isEqualTo(candidatos);
        assertThat(CriterioBusquedaCliente.detectar("+525500010001").telefonosCandidatos())
                .containsExactly("+525500010001");
    }
}
