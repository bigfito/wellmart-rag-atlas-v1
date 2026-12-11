package cloud.bigfito.rag.service.copiloto;

import java.util.List;

import cloud.bigfito.rag.model.copiloto.TipoFrase;

/**
 * Esquema estructurado que el modelo devuelve en cada turno (RF-08).
 * <p>
 * La respuesta llega como listas de frases. Cada frase que habla de una política o de una
 * FAQ es de tipo {@code FUENTE} y trae el identificador de su fuente y la frase exacta que
 * copió de ella. Las demás son de tipo {@code ENLACE}.
 *
 * @param informacionSuficiente {@code false} si las fuentes no contienen la respuesta
 * @param respuestaDirecta      frases de la conclusión directa
 * @param detalles              frases de pasos o precisiones adicionales
 * @param condiciones           frases de plazos, requisitos o exclusiones
 * @param explicacion           solo si {@code informacionSuficiente} es {@code false}: qué dato no consta
 */
public record SalidaModelo(
        Boolean informacionSuficiente,
        List<FraseModelo> respuestaDirecta,
        List<FraseModelo> detalles,
        List<FraseModelo> condiciones,
        String explicacion
) {

    /**
     * Una frase tal como la escribe el modelo, antes de comprobarla.
     *
     * @param texto       la frase para el operador
     * @param tipo        {@code FUENTE}, {@code DATO} o {@code ENLACE}
     * @param fuenteId    ID documental o referencia {@code pedido:...}/{@code producto:...}
     * @param citaTextual frase copiada de una fuente; vacía en {@code DATO} y {@code ENLACE}
     */
    public record FraseModelo(String texto, TipoFrase tipo, String fuenteId, String citaTextual) {
    }
}
