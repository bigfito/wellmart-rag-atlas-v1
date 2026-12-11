package cloud.bigfito.rag.model.copiloto;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;

/**
 * Respuesta completa de un turno del copiloto lista para presentarse al operador (RF-08 y RF-46).
 *
 * @param estado             estado funcional del turno
 * @param consulta           pregunta original del operador
 * @param tipoBusqueda       modalidad ejecutada en MongoDB
 * @param instante           marca de tiempo UTC en que concluyó el turno
 * @param respuestaDirecta   frases de la conclusión directa, ya comprobadas
 * @param detalles           frases de precisiones adicionales, ya comprobadas
 * @param condiciones        frases de condiciones o límites, ya comprobadas
 * @param mensaje            explicación de información insuficiente cuando {@code estado == SIN_INFORMACION}
 * @param avisoFalloModelo   mensaje sin detalles técnicos cuando {@code estado == FALLO_MODELO}
 * @param citasVerificadas   fuentes que respaldan alguna frase mostrada, sin repetir
 * @param fuentesEnviadas    subconjunto de fuentes enviadas al contexto del modelo
 * @param resultadosBusqueda listas completas recuperadas de {@code faq} y {@code policy}
 */
public record RespuestaCopiloto(
        EstadoRespuestaCopiloto estado,
        String consulta,
        TipoBusqueda tipoBusqueda,
        Instant instante,
        List<FraseRespuesta> respuestaDirecta,
        List<FraseRespuesta> detalles,
        List<FraseRespuesta> condiciones,
        String mensaje,
        String avisoFalloModelo,
        List<ResultadoFuente> citasVerificadas,
        List<ResultadoFuente> fuentesEnviadas,
        ResultadosBusqueda resultadosBusqueda
) {

    public RespuestaCopiloto {
        respuestaDirecta = respuestaDirecta == null ? List.of() : List.copyOf(respuestaDirecta);
        detalles = detalles == null ? List.of() : List.copyOf(detalles);
        condiciones = condiciones == null ? List.of() : List.copyOf(condiciones);
        citasVerificadas = citasVerificadas == null ? List.of() : List.copyOf(citasVerificadas);
        fuentesEnviadas = fuentesEnviadas == null ? List.of() : List.copyOf(fuentesEnviadas);
    }

    /** Las frases de la conclusión directa, unidas en un párrafo. */
    public String textoRespuestaDirecta() {
        return unir(respuestaDirecta);
    }

    /** Texto plano completo para la acción «Copiar respuesta» de la interfaz. */
    public String textoParaCopiar() {
        StringBuilder sb = new StringBuilder();
        agregarSeccion(sb, null, unir(respuestaDirecta));
        agregarSeccion(sb, "Detalles: ", unir(detalles));
        agregarSeccion(sb, "Condiciones: ", unir(condiciones));
        if (!citasVerificadas.isEmpty()) {
            agregarSeccion(sb, "Fuentes: ",
                    String.join("; ", citasVerificadas.stream().map(ResultadoFuente::etiquetaCita).toList()));
        }
        return sb.toString();
    }

    private static String unir(List<FraseRespuesta> frases) {
        return frases.stream().map(FraseRespuesta::texto).map(String::trim).collect(Collectors.joining(" "));
    }

    private static void agregarSeccion(StringBuilder sb, String prefijo, String texto) {
        if (texto == null || texto.isBlank()) {
            return;
        }
        if (!sb.isEmpty()) {
            sb.append("\n\n");
        }
        if (prefijo != null) {
            sb.append(prefijo);
        }
        sb.append(texto.trim());
    }
}
