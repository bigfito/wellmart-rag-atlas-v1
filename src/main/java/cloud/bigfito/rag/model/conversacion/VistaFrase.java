package cloud.bigfito.rag.model.conversacion;

import cloud.bigfito.rag.model.copiloto.FraseRespuesta;

/**
 * Proyección de presentación de una frase de la respuesta (RF-08). Una frase de fuente se
 * muestra con su cita; al abrirla, el panel enseña la frase copiada de la fuente.
 *
 * @param texto        la frase
 * @param esFuente     {@code true} si está respaldada por una fuente
 * @param claveDom     clave HTML de la fuente citada, o {@code null}
 * @param etiquetaCita etiqueta visible de la cita, o {@code null}
 * @param citaTextual  frase copiada de la fuente, o {@code null}
 */
public record VistaFrase(String texto, boolean esFuente, String claveDom, String etiquetaCita, String citaTextual) {

    public static VistaFrase desde(FraseRespuesta frase) {
        if (!frase.esFuente() || frase.fuente() == null) {
            return new VistaFrase(frase.texto(), false, null, null, null);
        }
        return new VistaFrase(
                frase.texto(),
                true,
                frase.fuente().claveDom(),
                frase.fuente().etiquetaCita(),
                frase.citaTextual()
        );
    }
}
