package cloud.bigfito.rag.model.conversacion.rastro;

import java.util.regex.Pattern;

/**
 * Quita del rastro los datos que el operador no debe ver completos (RF-10).
 * El folio queda como {@code WM-••16}. Los teléfonos no se muestran.
 * Se conserva un correo solo si termina exactamente en {@code @wellmart.example}.
 */
public final class OfuscadorRastro {

    private static final Pattern FOLIO = Pattern.compile("WM-(\\d+)(\\d{2})");
    private static final Pattern CORREO = Pattern.compile("[\\w.+-]+@[\\w.-]+\\.[A-Za-z]{2,}");
    private static final Pattern TELEFONO = Pattern.compile("\\+\\d[\\d\\s()-]{7,}\\d");
    private static final String DOMINIO_EQUIPO = "@wellmart.example";

    private OfuscadorRastro() {
    }

    public static String limpiar(String texto) {
        if (texto == null || texto.isBlank()) {
            return texto;
        }
        return FOLIO.matcher(sinContacto(texto)).replaceAll("WM-••$2");
    }

    /** Oculta teléfonos y correos, salvo los del dominio {@code @wellmart.example}; no toca folios. */
    public static String sinContacto(String texto) {
        if (texto == null || texto.isBlank()) {
            return texto;
        }
        String sinCorreo = CORREO.matcher(texto).replaceAll(coincidencia -> {
            String correo = coincidencia.group();
            return correo.endsWith(DOMINIO_EQUIPO) ? correo : "correo oculto";
        });
        return TELEFONO.matcher(sinCorreo).replaceAll("teléfono oculto");
    }
}
