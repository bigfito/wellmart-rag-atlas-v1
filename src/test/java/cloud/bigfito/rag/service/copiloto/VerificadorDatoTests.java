package cloud.bigfito.rag.service.copiloto;

import java.util.List;
import java.util.Map;

import cloud.bigfito.rag.model.copiloto.TipoFrase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class VerificadorDatoTests {

    private final VerificadorRespuesta verificador = new VerificadorRespuesta(3);

    @Test
    void aceptaDatoConReferenciaYCifrasDelResultadoDelTurno() {
        SalidaModelo salida = salida("El pedido WM-0010 está enviado y totaliza 1,250.00 MXN.", "pedido:WM-0010");

        VerificadorRespuesta.Resultado resultado = verificador.verificar(
                salida, "pedido", List.of(),
                Map.of("pedido:WM-0010", "PedidoDetalle[numeroOrden=WM-0010, estado=enviado, total=1250.00]"),
                fuente -> true
        );

        assertThat(resultado.tieneRespaldo()).isTrue();
        assertThat(resultado.respuestaDirecta()).singleElement().satisfies(frase -> {
            assertThat(frase.esDato()).isTrue();
            assertThat(frase.referenciaDato()).isEqualTo("pedido:WM-0010");
        });
        assertThat(resultado.citas()).isEmpty();
    }

    @Test
    void descartaReferenciaQueNoSalioDeUnaHerramienta() {
        SalidaModelo salida = salida("El pedido WM-0010 está enviado.", "pedido:WM-0010");

        VerificadorRespuesta.Resultado resultado = verificador.verificar(
                salida, "pedido", List.of(), Map.of(), fuente -> true
        );

        assertThat(resultado.tieneRespaldo()).isFalse();
        assertThat(resultado.respuestaDirecta()).isEmpty();
        assertThat(resultado.descartes()).anyMatch(motivo -> motivo.contains("no salió de una herramienta"));
    }

    @Test
    void descartaCifraAunqueExistaEnOtroResultado() {
        SalidaModelo salida = salida("El pedido WM-0010 totaliza 99.00 MXN.", "pedido:WM-0010");

        VerificadorRespuesta.Resultado resultado = verificador.verificar(
                salida, "pedido", List.of(),
                Map.of(
                        "pedido:WM-0010", "PedidoDetalle[numeroOrden=WM-0010, total=1250.00]",
                        "producto:SKU-001", "ProductoPrecio[sku=SKU-001, precioLista=99.00]"
                ),
                fuente -> true
        );

        assertThat(resultado.tieneRespaldo()).isFalse();
        assertThat(resultado.descartes()).anyMatch(motivo -> motivo.contains("cifra ausente"));
    }

    // ARQ-02: una frase DATO sin cifras también exige ancla de contenido en el resultado.

    @Test
    void descartaDatoSinCifrasCuyoEstadoNoConstaEnElResultado() {
        VerificadorRespuesta.Resultado resultado = verificarDato(
                "El pedido WM-0010 ya fue entregado.", "pedido:WM-0010",
                "PedidoDetalle[numeroOrden=WM-0010, estado=en_transito, total=1250.00]");

        assertThat(resultado.tieneRespaldo()).isFalse();
        assertThat(resultado.respuestaDirecta()).isEmpty();
        assertThat(resultado.descartes()).anyMatch(motivo -> motivo.contains("palabras sin respaldo"));
    }

    @Test
    void aceptaDatoLegitimoSinCifrasDeEstado() {
        VerificadorRespuesta.Resultado resultado = verificarDato(
                "El pedido WM-0010 está enviado.", "pedido:WM-0010",
                "PedidoDetalle[numeroOrden=WM-0010, estado=enviado, total=1250.00]");

        assertThat(resultado.tieneRespaldo()).isTrue();
        assertThat(resultado.respuestaDirecta()).singleElement().satisfies(frase ->
                assertThat(frase.esDato()).isTrue());
        assertThat(resultado.descartes()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "El pedido WM-0010 ya fue entregado.",
            "El pedido WM-0010 está cancelado.",
            "El pedido WM-0010 fue devuelto.",
            "El pedido WM-0010 está listo para recoger."
    })
    void descartaEstadosFabricadosAunqueElFolioSeaCorrecto(String texto) {
        VerificadorRespuesta.Resultado resultado = verificarDato(texto, "pedido:WM-0010",
                "PedidoDetalle[numeroOrden=WM-0010, estado=en_transito, total=1250.00]");

        assertThat(resultado.respuestaDirecta()).isEmpty();
        assertThat(resultado.descartes()).anyMatch(motivo -> motivo.contains("palabras sin respaldo"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "El pedido WM-0010 está enviado.        | enviado",
            "El pedido WM-0010 está en tránsito.    | en_transito",
            "El pedido WM-0010 figura entregado.    | entregado",
            "El pedido WM-0010 está cancelado.      | cancelado"
    })
    void aceptaElEstadoQueDeVerdadDevolvioLaHerramienta(String texto, String estado) {
        VerificadorRespuesta.Resultado resultado = verificarDato(texto, "pedido:WM-0010",
                "PedidoDetalle[numeroOrden=WM-0010, estado=" + estado + ", total=1250.00]");

        assertThat(resultado.descartes()).isEmpty();
        assertThat(resultado.respuestaDirecta()).hasSize(1);
    }

    @Test
    void noSobreRechazaUnPrecioConVerboDeReporteYMoneda() {
        VerificadorRespuesta.Resultado resultado = verificarDato(
                "El producto SKU-001 cuesta 1,250.00 MXN.", "producto:SKU-001",
                "ProductoPrecio[sku=SKU-001, precioLista=1250.00, moneda=MXN]");

        assertThat(resultado.descartes()).isEmpty();
        assertThat(resultado.respuestaDirecta()).hasSize(1);
    }

    @Test
    void respaldaLaGuiaAunqueElCampoVengaEnCamelCase() {
        VerificadorRespuesta.Resultado resultado = verificarDato(
                "La guía es CE-00042.", "pedido:WM-0010",
                "{numeroOrden=WM-0010, numeroGuia=CE-00042}");

        assertThat(resultado.descartes()).isEmpty();
        assertThat(resultado.respuestaDirecta()).hasSize(1);
    }

    // ARQ-01 en el guardián RF-08: un decimal no pasa por la cifra en miles de la herramienta.

    @Test
    void descartaCifraDecimalQueLaHerramientaTieneComoMiles() {
        VerificadorRespuesta.Resultado resultado = verificarDato(
                "El pedido WM-0010 tiene 2.5 días.", "pedido:WM-0010",
                "PedidoDetalle[numeroOrden=WM-0010, diasEntrega=25]");

        assertThat(resultado.tieneRespaldo()).isFalse();
        assertThat(resultado.descartes()).anyMatch(motivo -> motivo.contains("cifra ausente"));
    }

    @Test
    void aceptaCifraDecimalLegitimaDeLaHerramienta() {
        VerificadorRespuesta.Resultado resultado = verificarDato(
                "El pedido WM-0010 tiene 2.5 días.", "pedido:WM-0010",
                "PedidoDetalle[numeroOrden=WM-0010, diasEntrega=2.5]");

        assertThat(resultado.descartes()).isEmpty();
        assertThat(resultado.respuestaDirecta()).hasSize(1);
    }

    private VerificadorRespuesta.Resultado verificarDato(String texto, String referencia, String resultado) {
        return verificador.verificar(salida(texto, referencia), "pedido", List.of(),
                Map.of(referencia, resultado), fuente -> true);
    }

    private static SalidaModelo salida(String texto, String referencia) {
        return new SalidaModelo(
                true,
                List.of(new SalidaModelo.FraseModelo(texto, TipoFrase.DATO, referencia, "")),
                List.of(), List.of(), ""
        );
    }
}
