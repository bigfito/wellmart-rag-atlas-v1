package cloud.bigfito.rag.model.conversacion;

import cloud.bigfito.rag.model.copiloto.FraseRespuesta;

/** Proyección de presentación de una frase documental, transaccional o de enlace. */
public record VistaFrase(
        String texto,
        boolean esFuente,
        String claveDom,
        String etiquetaCita,
        String citaTextual,
        boolean esDato,
        String enlaceDato
) {

    public static VistaFrase desde(FraseRespuesta frase) {
        if (frase.esDato()) {
            String referencia = frase.referenciaDato();
            return new VistaFrase(
                    frase.texto(), false, null, referencia, null, true, enlace(referencia)
            );
        }
        if (!frase.esFuente() || frase.fuente() == null) {
            return new VistaFrase(frase.texto(), false, null, null, null, false, null);
        }
        return new VistaFrase(
                frase.texto(), true, frase.fuente().claveDom(), frase.fuente().etiquetaCita(),
                frase.citaTextual(), false, null
        );
    }

    private static String enlace(String referencia) {
        if (referencia != null && referencia.startsWith("pedido:")) {
            return "/pedidos/" + referencia.substring("pedido:".length());
        }
        return null;
    }
}
