package cloud.bigfito.rag.model.conversacion.rastro;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OfuscadorRastroTests {

    @Test
    void conservaElCorreoDelEquipoYOcultaElQueSoloLoImita() {
        assertThat(OfuscadorRastro.limpiar("Escalar a soporte@wellmart.example"))
                .isEqualTo("Escalar a soporte@wellmart.example");
        assertThat(OfuscadorRastro.limpiar("ana@wellmart.example.correo.demo"))
                .isEqualTo("correo oculto");
        assertThat(OfuscadorRastro.limpiar("ana.solis@correo.demo"))
                .isEqualTo("correo oculto");
    }

    @Test
    void elFolioYElTelefonoSiguenOcultos() {
        assertThat(OfuscadorRastro.limpiar("Pedido WM-0016"))
                .isEqualTo("Pedido WM-••16");
        assertThat(OfuscadorRastro.limpiar("Llama al +525500010001"))
                .isEqualTo("Llama al teléfono oculto");
    }

    @Test
    void ocultaElTelefonoConEspaciosSinMas() {
        assertThat(OfuscadorRastro.sinContacto("mi teléfono es 55 1234 5678"))
                .isEqualTo("mi teléfono es teléfono oculto");
    }

    @Test
    void ocultaElTelefonoCorridoSinMas() {
        assertThat(OfuscadorRastro.sinContacto("mi teléfono es 5512345678"))
                .isEqualTo("mi teléfono es teléfono oculto");
    }

    @Test
    void ocultaElTelefonoConGuionesSinMas() {
        assertThat(OfuscadorRastro.sinContacto("mi teléfono es 55-1234-5678"))
                .isEqualTo("mi teléfono es teléfono oculto");
    }

    @Test
    void noTocaElFolioWM() {
        assertThat(OfuscadorRastro.sinContacto("WM-0016")).isEqualTo("WM-0016");
    }

    @Test
    void noTocaElPrecioConPunto() {
        assertThat(OfuscadorRastro.sinContacto("602.10 MXN")).isEqualTo("602.10 MXN");
    }

    @Test
    void noTocaElPrecioConComa() {
        assertThat(OfuscadorRastro.sinContacto("1,250.00 MXN")).isEqualTo("1,250.00 MXN");
    }

    @Test
    void noTocaElPlazoEnDias() {
        assertThat(OfuscadorRastro.sinContacto("30 días")).isEqualTo("30 días");
    }

    @Test
    void noTocaLaMarcaDeTiempo() {
        assertThat(OfuscadorRastro.sinContacto("12 dic 2026, 13:16:44"))
                .isEqualTo("12 dic 2026, 13:16:44");
    }

    @Test
    void noTocaElCodigoCE() {
        assertThat(OfuscadorRastro.sinContacto("CE-20261234")).isEqualTo("CE-20261234");
    }

    @Test
    void noTocaLaEtiquetaDePolitica() {
        assertThat(OfuscadorRastro.sinContacto("POL-DEVO-001, sección 2"))
                .isEqualTo("POL-DEVO-001, sección 2");
    }
}
