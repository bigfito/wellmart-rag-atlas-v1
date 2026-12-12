package cloud.bigfito.rag.service.copiloto;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.copiloto.FraseRespuesta;
import cloud.bigfito.rag.model.copiloto.TipoFrase;

/**
 * Comprueba en código, sin otra llamada al modelo, cada frase de una respuesta (RF-08).
 * <ul>
 *   <li>Una frase de fuente cita una fuente que se envió al modelo en este turno, que sigue
 *       vigente, y copia de ella una frase que de verdad está en su texto. Si no, se quita.</li>
 *   <li>Una frase de enlace no puede llevar cifras. Si las lleva, se quita.</li>
 *   <li>Cada cifra que queda en la respuesta aparece en la pregunta o en una fuente citada.
 *       Si una no aparece, la respuesta completa no se muestra.</li>
 * </ul>
 * No comprueba que la frase diga lo mismo que su cita: eso lo mide el juez de RF-41.
 */
public class VerificadorRespuesta {

    /** Números escritos con dígitos, con separadores de miles o decimales: 30, 1,250.00, 2.5. */
    private static final Pattern NUMERO = Pattern.compile("\\d+(?:[.,]\\d+)*");
    private static final Pattern DIGITO = Pattern.compile("\\d");
    /**
     * Fórmulas con las que una frase ENLACE corrige o rectifica una respuesta anterior. Una
     * corrección es un dato y requiere cita.
     */
    private static final Pattern CORRECCION_EXPLICITA = Pattern.compile(
            "^(?:correcci[oó]n|rectificaci[oó]n|fe\\s+de\\s+erratas)\\s*[:\\-]"
            + "|\\b(?:correcci[oó]n|rectificaci[oó]n|fe\\s+de\\s+erratas)\\b.*?"
            + "\\b(?:respuesta|turno|anterior|previa|dicho|indicado)\\b"
            + "|\\b(?:corrijo|rectifico|desmiento|cabe\\s+corregir|debo\\s+corregir)\\b"
            + "|\\b(?:contrario|opuesto)\\s+a\\s+lo\\s+(?:dicho|indicado|mencionado|afirmado)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS
    );

    /** La frase habla de algo que el copiloto dijo en un turno anterior. */
    private static final Pattern REFERENCIA_A_RESPUESTA_ANTERIOR = Pattern.compile(
            "\\b(?:respuesta|afirmaci[oó]n|turno|mensaje)\\s+(?:anterior|previ[oa])\\b"
            + "|\\blo\\s+(?:dicho|indicado|afirmado|mencionado)\\s+(?:antes|anteriormente)\\b"
            + "|\\b(?:dije|indiqu[eé]|mencion[eé]|afirm[eé])\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS
    );

    /**
     * La frase niega un dato. Sola es legítima: «El plazo para otros países no aparece en las
     * fuentes» le avisa al operador que falta información. Solo se descarta junto con
     * {@link #REFERENCIA_A_RESPUESTA_ANTERIOR}.
     */
    private static final Pattern DESMENTIDO = Pattern.compile(
            "\\bno\\s+(?:consta|aparece|figura|se\\s+menciona|est[aá]\\s+respaldad[oa]|es\\s+correct[oa]|era\\s+correct[oa])\\b"
            + "|\\b(?:incorrect[oa]|equivocad[oa]|err[oó]ne[oa]|error)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS
    );
    private static final Locale ESPANOL = Locale.forLanguageTag("es");

    private final int palabrasMinimasCita;

    public VerificadorRespuesta(int palabrasMinimasCita) {
        this.palabrasMinimasCita = palabrasMinimasCita;
    }

    /**
     * Resultado de la comprobación.
     *
     * @param respuestaDirecta frases de la conclusión que pasaron
     * @param detalles         frases de detalles que pasaron
     * @param condiciones      frases de condiciones que pasaron
     * @param citas            fuentes que respaldan alguna frase que pasó, en orden y sin repetir
     * @param descartes        motivo de cada frase quitada, sin el texto de la frase
     * @param cifraSinRespaldo la primera cifra que no aparece en la pregunta ni en las fuentes
     *                         citadas, o {@code null} si todas aparecen
     */
    public record Resultado(
            List<FraseRespuesta> respuestaDirecta,
            List<FraseRespuesta> detalles,
            List<FraseRespuesta> condiciones,
            List<ResultadoFuente> citas,
            List<String> descartes,
            String cifraSinRespaldo
    ) {

        /** Hay al menos una frase documental o transaccional en la conclusión. */
        public boolean tieneRespaldo() {
            return cifraSinRespaldo == null
                    && respuestaDirecta.stream().anyMatch(frase -> frase.esFuente() || frase.esDato());
        }
    }

    public Resultado verificar(
            SalidaModelo salida,
            String consulta,
            List<ResultadoFuente> fuentesEnviadas,
            Predicate<ResultadoFuente> esVigente
    ) {
        return verificar(salida, consulta, fuentesEnviadas, Map.of(), esVigente);
    }

    public Resultado verificar(
            SalidaModelo salida,
            String consulta,
            List<ResultadoFuente> fuentesEnviadas,
            Map<String, String> resultadosHerramientas,
            Predicate<ResultadoFuente> esVigente
    ) {
        Map<String, ResultadoFuente> enviadas = new LinkedHashMap<>();
        for (ResultadoFuente fuente : fuentesEnviadas) {
            enviadas.put(fuente.id(), fuente);
        }

        List<String> descartes = new ArrayList<>();
        Map<String, ResultadoFuente> citas = new LinkedHashMap<>();
        Map<String, String> datosCitados = new LinkedHashMap<>();
        List<FraseRespuesta> directa = revisarSeccion(salida.respuestaDirecta(), "respuesta", enviadas,
                resultadosHerramientas, esVigente, citas, datosCitados, descartes);
        List<FraseRespuesta> detalles = revisarSeccion(salida.detalles(), "detalles", enviadas,
                resultadosHerramientas, esVigente, citas, datosCitados, descartes);
        List<FraseRespuesta> condiciones = revisarSeccion(salida.condiciones(), "condiciones", enviadas,
                resultadosHerramientas, esVigente, citas, datosCitados, descartes);

        String cifraSinRespaldo = buscarCifraSinRespaldo(
                consulta, citas.values(), datosCitados.values(), directa, detalles, condiciones
        );
        if (cifraSinRespaldo != null) {
            descartes.add("cifra sin respaldo en la pregunta, las fuentes o las herramientas citadas");
        }

        return new Resultado(directa, detalles, condiciones, List.copyOf(citas.values()), List.copyOf(descartes), cifraSinRespaldo);
    }

    private List<FraseRespuesta> revisarSeccion(
            List<SalidaModelo.FraseModelo> frases,
            String seccion,
            Map<String, ResultadoFuente> enviadas,
            Map<String, String> resultadosHerramientas,
            Predicate<ResultadoFuente> esVigente,
            Map<String, ResultadoFuente> citas,
            Map<String, String> datosCitados,
            List<String> descartes
    ) {
        if (frases == null || frases.isEmpty()) {
            return List.of();
        }
        List<FraseRespuesta> aprobadas = new ArrayList<>();
        int numero = 0;
        for (SalidaModelo.FraseModelo frase : frases) {
            numero++;
            if (frase == null || frase.texto() == null || frase.texto().isBlank()) {
                continue;
            }
            String texto = frase.texto().trim();
            String donde = seccion + " #" + numero;
            TipoFrase tipo = frase.tipo() != null
                    ? frase.tipo()
                    : (frase.fuenteId() != null && !frase.fuenteId().isBlank() ? TipoFrase.FUENTE : TipoFrase.ENLACE);

            if (tipo == TipoFrase.ENLACE) {
                if (DIGITO.matcher(texto).find()) {
                    descartes.add(donde + ": frase de enlace con cifras");
                    continue;
                }
                if (esCorreccionDeRespuestaAnterior(texto)) {
                    descartes.add(donde + ": frase de enlace que corrige o desmiente sin cita");
                    continue;
                }
                aprobadas.add(FraseRespuesta.enlace(texto));
                continue;
            }

            String fuenteId = frase.fuenteId() == null ? "" : frase.fuenteId().trim();
            if (tipo == TipoFrase.DATO) {
                String resultado = resultadosHerramientas.get(fuenteId);
                if (resultado == null) {
                    descartes.add(donde + ": referencia DATO " + (fuenteId.isEmpty() ? "ausente" : fuenteId)
                            + " no salió de una herramienta en este turno");
                    continue;
                }
                Set<String> cifrasHerramienta = cifras(resultado);
                if (!cifrasHerramienta.containsAll(cifras(texto))) {
                    descartes.add(donde + ": cifra ausente en el resultado de " + fuenteId);
                    continue;
                }
                datosCitados.put(fuenteId, resultado);
                aprobadas.add(FraseRespuesta.dato(texto, fuenteId));
                continue;
            }

            if (tipo != TipoFrase.FUENTE) {
                descartes.add(donde + ": tipo de frase no admitido");
                continue;
            }
            ResultadoFuente fuente = enviadas.get(fuenteId);
            if (fuente == null) {
                descartes.add(donde + ": cita " + (fuenteId.isEmpty() ? "ausente" : fuenteId) + " no se envió en este turno");
                continue;
            }
            if (!esVigente.test(fuente)) {
                descartes.add(donde + ": cita " + fuenteId + " no está vigente");
                continue;
            }
            String cita = frase.citaTextual() == null ? "" : frase.citaTextual().trim();
            String citaNormalizada = normalizar(cita);
            if (contarPalabras(citaNormalizada) < palabrasMinimasCita) {
                descartes.add(donde + ": la frase copiada de " + fuenteId + " es demasiado corta");
                continue;
            }
            if (!normalizar(textoDeFuente(fuente)).contains(citaNormalizada)) {
                descartes.add(donde + ": la frase copiada no está en " + fuenteId);
                continue;
            }
            citas.putIfAbsent(fuente.id(), fuente);
            aprobadas.add(new FraseRespuesta(texto, TipoFrase.FUENTE, fuente, cita));
        }
        return List.copyOf(aprobadas);
    }

    @SafeVarargs
    private String buscarCifraSinRespaldo(
            String consulta,
            Iterable<ResultadoFuente> fuentesCitadas,
            Iterable<String> datosCitados,
            List<FraseRespuesta>... secciones
    ) {
        Set<String> permitidas = new HashSet<>(cifras(consulta));
        for (ResultadoFuente fuente : fuentesCitadas) {
            permitidas.addAll(cifras(textoDeFuente(fuente)));
        }
        for (String dato : datosCitados) {
            permitidas.addAll(cifras(dato));
        }
        for (List<FraseRespuesta> seccion : secciones) {
            for (FraseRespuesta frase : seccion) {
                for (String cifra : cifras(frase.texto())) {
                    if (!permitidas.contains(cifra)) {
                        return cifra;
                    }
                }
            }
        }
        return null;
    }

    /** Todo el texto de una fuente en que puede estar una frase copiada o una cifra. */
    static String textoDeFuente(ResultadoFuente fuente) {
        StringBuilder sb = new StringBuilder();
        for (String parte : new String[] {
                fuente.etiquetaCita(), fuente.titulo(), fuente.tituloSeccion(),
                fuente.fragmento(), fuente.condiciones(), fuente.contenidoCompleto()}) {
            if (parte != null && !parte.isBlank()) {
                sb.append(parte).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Normaliza para comparar una frase copiada con su fuente: Unicode NFC, minúsculas,
     * comillas y guiones simples, espacios unificados y sin puntuación en los extremos.
     */
    static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String t = Normalizer.normalize(texto, Normalizer.Form.NFC).toLowerCase(ESPANOL)
                .replaceAll("[“”«»„]", "\"")
                .replaceAll("[‘’]", "'")
                .replaceAll("[–—]", "-")
                .replaceAll("\\s+", " ")
                .trim();
        return t.replaceAll("^[\\s.,;:\"'¡!¿?()]+|[\\s.,;:\"'¡!¿?()]+$", "");
    }

    static boolean esCorreccionDeRespuestaAnterior(String texto) {
        String limpio = normalizar(texto);
        return CORRECCION_EXPLICITA.matcher(limpio).find()
                || (REFERENCIA_A_RESPUESTA_ANTERIOR.matcher(limpio).find() && DESMENTIDO.matcher(limpio).find());
    }

    private static int contarPalabras(String textoNormalizado) {
        return textoNormalizado.isBlank() ? 0 : textoNormalizado.split(" ").length;
    }

    /**
     * Cifras de un texto en forma canónica: sin decimales en cero, sin separadores y sin
     * ceros a la izquierda. «1,250.00», «1.250» y «1250» dan «1250»; «WM-0016» da «16».
     */
    static Set<String> cifras(String texto) {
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

    static String canonica(String numero) {
        String sinDecimalesCero = numero.replaceAll("[.,]0{1,2}$", "");
        String soloDigitos = sinDecimalesCero.replaceAll("[.,]", "");
        String sinCeros = soloDigitos.replaceFirst("^0+(?=\\d)", "");
        return sinCeros;
    }
}
