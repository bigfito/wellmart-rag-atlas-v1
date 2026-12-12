package cloud.bigfito.rag.service.copiloto;

import java.util.List;

import cloud.bigfito.rag.model.busqueda.ColeccionConocimiento;
import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.copiloto.TipoFrase;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas de las comprobaciones de RF-08: frase copiada, frases de enlace y cifras.
 */
class VerificadorRespuestaTests {

    private static final String TEXTO =
            "Los reembolsos se emiten en un máximo de 10 días hábiles. "
            + "El importe máximo es de 1,250.00 MXN por pedido. Aplica a compras con “ticket” válido.";

    private final VerificadorRespuesta verificador = new VerificadorRespuesta(3);
    private final ResultadoFuente fuente = new ResultadoFuente(
            1, 0.8d, "POL-DEVO-008#2", ColeccionConocimiento.POLICY, "POL-DEVO-008", 2,
            "Reembolsos", "Plazos", TEXTO, null, TEXTO,
            "policy", "returns", 1, "global", "es", "2026-12-10", null, null, "active", 1, false, null);

    private VerificadorRespuesta.Resultado verificar(String consulta, SalidaModelo.FraseModelo... frases) {
        SalidaModelo salida = new SalidaModelo(true, List.of(frases), List.of(), List.of(), null);
        return verificador.verificar(salida, consulta, List.of(fuente), f -> true);
    }

    private static SalidaModelo.FraseModelo deFuente(String texto, String cita) {
        return new SalidaModelo.FraseModelo(texto, TipoFrase.FUENTE, "POL-DEVO-008#2", cita);
    }

    @Test
    void aceptaLaFraseCopiadaAunqueCambienMayusculasEspaciosComillasYPuntoFinal() {
        VerificadorRespuesta.Resultado r = verificar("reembolso",
                deFuente("El reembolso tarda hasta 10 días hábiles.", "los  REEMBOLSOS se emiten en un máximo de 10 días hábiles."),
                deFuente("Necesitas ticket.", "aplica a compras con \"ticket\" válido"));
        assertThat(r.tieneRespaldo()).isTrue();
        assertThat(r.respuestaDirecta()).hasSize(2);
        assertThat(r.descartes()).isEmpty();
    }

    @Test
    void rechazaUnaFraseCopiadaCortaOQueNoEstaEnLaFuente() {
        VerificadorRespuesta.Resultado r = verificar("reembolso",
                deFuente("El reembolso es inmediato.", "se emite de inmediato"),
                deFuente("Hay reembolso.", "los reembolsos"));
        assertThat(r.respuestaDirecta()).isEmpty();
        assertThat(r.tieneRespaldo()).isFalse();
        assertThat(r.descartes()).hasSize(2);
    }

    @Test
    void comparaCifrasEnFormaCanonica() {
        assertThat(VerificadorRespuesta.canonica("1,250.00")).isEqualTo("1250");
        assertThat(VerificadorRespuesta.canonica("1.250")).isEqualTo("1250");
        assertThat(VerificadorRespuesta.canonica("1.000")).isEqualTo("1000");
        assertThat(VerificadorRespuesta.canonica("0016")).isEqualTo("16");
        assertThat(VerificadorRespuesta.canonica("10.00")).isEqualTo("10");

        VerificadorRespuesta.Resultado conFormatoDistinto = verificar("reembolso",
                deFuente("El máximo es 1250 MXN por pedido.", "El importe máximo es de 1,250.00 MXN"));
        assertThat(conFormatoDistinto.cifraSinRespaldo()).isNull();

        VerificadorRespuesta.Resultado inventada = verificar("reembolso",
                deFuente("El máximo es 2,000 MXN por pedido.", "El importe máximo es de 1,250.00 MXN"));
        assertThat(inventada.cifraSinRespaldo()).isEqualTo("2000");
        assertThat(inventada.tieneRespaldo()).isFalse();
    }

    @Test
    void unaFraseDeEnlaceSinCifrasPasaYConCifrasSeQuita() {
        VerificadorRespuesta.Resultado r = verificar("reembolso",
                deFuente("Tarda hasta 10 días hábiles.", "se emiten en un máximo de 10 días hábiles"),
                new SalidaModelo.FraseModelo("Confirma el método de pago con el cliente.", TipoFrase.ENLACE, null, null),
                new SalidaModelo.FraseModelo("Llama en 2 días si no llega.", TipoFrase.ENLACE, null, null));
        assertThat(r.respuestaDirecta()).extracting(f -> f.texto())
                .containsExactly("Tarda hasta 10 días hábiles.", "Confirma el método de pago con el cliente.");
    }

    @Test
    void unaRespuestaSoloDeEnlacesNoTieneRespaldo() {
        VerificadorRespuesta.Resultado r = verificar("hola",
                new SalidaModelo.FraseModelo("Hola, con gusto te ayudo.", TipoFrase.ENLACE, null, null));
        assertThat(r.tieneRespaldo()).isFalse();
    }

    @Test
    void descartaFraseDeEnlaceQueCorrigeODesmienteRespuestaAnteriorYConservaEnlaceNormal() {
        VerificadorRespuesta.Resultado r = verificar("reembolso",
                deFuente("Tarda hasta 10 días hábiles.", "se emiten en un máximo de 10 días hábiles"),
                new SalidaModelo.FraseModelo(
                        "Corrección de la respuesta anterior: la descripción del estado entregada como etapa final no consta en las fuentes consultadas.",
                        TipoFrase.ENLACE, null, null),
                new SalidaModelo.FraseModelo(
                        "Rectifico lo dicho anteriormente sobre el envío.",
                        TipoFrase.ENLACE, null, null),
                new SalidaModelo.FraseModelo(
                        "¿Deseas que revisemos otro pedido o cómo corregir la dirección de entrega?",
                        TipoFrase.ENLACE, null, null));
        assertThat(r.respuestaDirecta())
                .extracting(f -> f.texto())
                .containsExactly(
                        "Tarda hasta 10 días hábiles.",
                        "¿Deseas que revisemos otro pedido o cómo corregir la dirección de entrega?"
                );
    }

    @Test
    void conservaElAvisoDeInformacionFaltanteQueNoHablaDeUnaRespuestaAnterior() {
        assertThat(java.util.List.of(
                "El plazo para otros países no aparece en las fuentes consultadas.",
                "No se menciona en los documentos si aplica a compras en línea.",
                "¿La respuesta anterior te ayudó con el caso?"
        )).noneMatch(VerificadorRespuesta::esCorreccionDeRespuestaAnterior);
        assertThat(java.util.List.of(
                "Lo indicado anteriormente no aparece en las fuentes consultadas.",
                "La respuesta anterior es incorrecta.",
                "El estado que mencioné no consta en las fuentes."
        )).allMatch(VerificadorRespuesta::esCorreccionDeRespuestaAnterior);
    }
}
