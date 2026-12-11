package cloud.bigfito.rag.model.conversacion;

import java.time.ZoneId;
import java.util.List;

import cloud.bigfito.rag.model.copiloto.EstadoRespuestaCopiloto;
import cloud.bigfito.rag.model.copiloto.FraseRespuesta;
import cloud.bigfito.rag.model.copiloto.RespuestaCopiloto;

/**
 * Modelo de vista completo de un turno para {@code templates/home.html}.
 */
public record VistaTurno(
        EstadoRespuestaCopiloto estado,
        String consulta,
        String modalidadEtiqueta,
        String instanteIso,
        String instanteFormateado,
        List<VistaFrase> respuestaDirecta,
        List<VistaFrase> detalles,
        List<VistaFrase> condiciones,
        String mensaje,
        String avisoFalloModelo,
        String textoParaCopiar,
        List<VistaFuente> citas,
        List<VistaFuente> fuentesConsultadas,
        List<VistaFuente> politicasRecuperadas,
        List<VistaFuente> faqsRecuperadas
) {

    public boolean esConFuentes() {
        return estado == EstadoRespuestaCopiloto.CON_FUENTES;
    }

    public boolean esSinInformacion() {
        return estado == EstadoRespuestaCopiloto.SIN_INFORMACION;
    }

    public boolean esFalloModelo() {
        return estado == EstadoRespuestaCopiloto.FALLO_MODELO;
    }

    public boolean tieneResultadosBusqueda() {
        return !politicasRecuperadas.isEmpty() || !faqsRecuperadas.isEmpty();
    }

    public static VistaTurno desde(RespuestaCopiloto r, ZoneId zonaHoraria) {
        List<VistaFuente> citas = r.citasVerificadas().stream()
                .map(f -> VistaFuente.desde(f, r.tipoBusqueda()))
                .toList();
        List<VistaFuente> consultadas = r.fuentesEnviadas().stream()
                .map(f -> VistaFuente.desde(f, r.tipoBusqueda()))
                .toList();
        List<VistaFuente> politicas = r.resultadosBusqueda().politicas().stream()
                .map(f -> VistaFuente.desde(f, r.tipoBusqueda()))
                .toList();
        List<VistaFuente> faqs = r.resultadosBusqueda().faqs().stream()
                .map(f -> VistaFuente.desde(f, r.tipoBusqueda()))
                .toList();

        return new VistaTurno(
                r.estado(),
                r.consulta(),
                r.tipoBusqueda().etiqueta(),
                r.instante().toString(),
                FormateadorMarcaWellmart.formatearInstante(r.instante(), zonaHoraria),
                frases(r.respuestaDirecta()),
                frases(r.detalles()),
                frases(r.condiciones()),
                r.mensaje(),
                r.avisoFalloModelo(),
                r.textoParaCopiar(),
                citas,
                consultadas,
                politicas,
                faqs
        );
    }

    private static List<VistaFrase> frases(List<FraseRespuesta> frases) {
        return frases.stream().map(VistaFrase::desde).toList();
    }
}
