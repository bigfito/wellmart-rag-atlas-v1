package cloud.bigfito.rag.service.copiloto;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Forma canónica de las cifras, compartida por el verificador de respuestas (RF-08) y el
 * resumen de conversación (RF-28). Una cifra canónica tiene un solo separador decimal
 * («.»), sin separadores de miles y sin ceros a la izquierda innecesarios.
 * <p>
 * Distingue decimales de miles: «1,250.00», «1.250» y «1250» dan «1250», pero «2.5» y
 * «2,5» dan «2.5» (nunca «25»), y «0.5» se conserva como «0.5». «WM-0016» aporta «16».
 */
public final class CanonNumeros {

    /** Números escritos con dígitos, con separadores de miles o decimales: 30, 1,250.00, 2.5. */
    public static final Pattern NUMERO = Pattern.compile("\\d+(?:[.,]\\d+)*");

    private CanonNumeros() {
    }

    /** Cifras de un texto en forma canónica, sin repetir. */
    public static Set<String> cifras(String texto) {
        Set<String> resultado = new HashSet<>();
        if (texto == null) {
            return resultado;
        }
        Matcher m = NUMERO.matcher(texto);
        while (m.find()) {
            resultado.add(canonica(m.group()));
        }
        return resultado;
    }

    /**
     * Canoniza un número que casa con {@link #NUMERO}: quita los separadores de miles,
     * deja un único decimal «.» sin ceros finales y elimina los ceros a la izquierda.
     */
    public static String canonica(String numero) {
        int corte = posicionDecimal(numero);
        String entera = (corte < 0 ? numero : numero.substring(0, corte)).replaceAll("[.,]", "");
        entera = entera.replaceFirst("^0+(?=\\d)", "");
        if (corte < 0) {
            return entera;
        }
        String decimales = numero.substring(corte + 1).replaceAll("0+$", "");
        return decimales.isEmpty() ? entera : entera + "." + decimales;
    }

    /**
     * Posición del separador decimal, o {@code -1} si todos los separadores son de miles.
     * <ul>
     *   <li>Con «.» y «,» a la vez, el último separador es el decimal («1,250.00»).</li>
     *   <li>Con un solo tipo de separador, un grupo final de 1 o 2 dígitos (o más de 3) es
     *       decimal («2.5», «10.00», «3.14159»); un grupo de 3 es miles («1.250»), salvo
     *       «0.xxx» («0.500» es 0.5) o que el último grupo sea decimal («1.250.00»).</li>
     * </ul>
     */
    private static int posicionDecimal(String numero) {
        int punto = numero.lastIndexOf('.');
        int coma = numero.lastIndexOf(',');
        if (punto >= 0 && coma >= 0) {
            return Math.max(punto, coma);
        }
        int ultimo = Math.max(punto, coma);
        if (ultimo < 0) {
            return -1;
        }
        String cola = numero.substring(ultimo + 1);
        if (cola.length() != 3) {
            return ultimo;
        }
        char separador = numero.charAt(ultimo);
        if (numero.indexOf(separador) != ultimo) {
            return -1;
        }
        String cabeza = numero.substring(0, ultimo).replaceFirst("^0+(?=\\d)", "");
        return cabeza.equals("0") ? ultimo : -1;
    }
}
