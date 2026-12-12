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
}
