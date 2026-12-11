package cloud.bigfito.rag.model.copiloto;

import cloud.bigfito.rag.model.busqueda.ResultadoFuente;

/**
 * Una frase de la respuesta que ya pasó la comprobación de RF-08.
 *
 * @param texto       la frase que ve el operador
 * @param tipo        {@link TipoFrase#FUENTE} o {@link TipoFrase#ENLACE}
 * @param fuente      la fuente que la respalda; {@code null} en una frase de enlace
 * @param citaTextual la frase exacta de la fuente; {@code null} en una frase de enlace
 */
public record FraseRespuesta(String texto, TipoFrase tipo, ResultadoFuente fuente, String citaTextual) {

    public static FraseRespuesta enlace(String texto) {
        return new FraseRespuesta(texto, TipoFrase.ENLACE, null, null);
    }

    /** En DATO, citaTextual contiene la referencia pedido:... o producto:.... */
    public static FraseRespuesta dato(String texto, String referencia) {
        return new FraseRespuesta(texto, TipoFrase.DATO, null, referencia);
    }

    public boolean esFuente() {
        return tipo == TipoFrase.FUENTE;
    }

    public boolean esDato() {
        return tipo == TipoFrase.DATO;
    }

    public String referenciaDato() {
        return esDato() ? citaTextual : null;
    }
}
