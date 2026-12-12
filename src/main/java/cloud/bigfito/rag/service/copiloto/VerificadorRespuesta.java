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
import cloud.bigfito.rag.model.memoriacliente.MemoriaCliente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Comprueba en código, sin otra llamada al modelo, cada frase de una respuesta (RF-04 y RF-08).
 * <ul>
 *   <li>Una frase de fuente cita una fuente que se envió al modelo en este turno, que sigue
 *       vigente, y copia de ella una frase que de verdad está en su texto. Si no, se quita.</li>
 *   <li>Una frase de memoria cita una memoria del cliente entregada en este turno
 *       ({@code memoria:M1}), conserva solo palabras respaldadas por esa memoria (salvo
 *       conectores breves), no introduce negaciones ajenas, conserva la negación de la
 *       oración de la memoria que la respalda, toda cifra suya está en esa
 *       memoria y no afirma reglas, permisos, obligaciones, costos, plazos ni derechos.
 *       Si no, se quita.</li>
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
    private static final Pattern PALABRA = Pattern.compile("\\p{L}+",
            Pattern.UNICODE_CHARACTER_CLASS);
    /**
     * Una frase de memoria que nombra una política o una FAQ está afirmando una regla: eso es
     * una frase de fuente, con su cita.
     */
    private static final Pattern REGLA_DE_POLITICA = Pattern.compile(
            "\\b(?:pol-[a-z]{3,4}-\\d{3}|faq-[a-z]{3,4}-\\d{3}|pol[ií]ticas?|preguntas?\\s+frecuentes?)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS
    );
    /**
     * Permisos, obligaciones, costos, plazos o derechos que una frase {@code MEMORIA} no puede
     * afirmar aunque aparezcan en un resumen: la política pudo cambiar y eso se responde con
     * {@code FUENTE}.
     */
    private static final Pattern AFIRMACION_DE_REGLA_EN_MEMORIA = Pattern.compile(
            "\\b(?:reglas?|normas?|requisitos?|condici[oó]n|condiciones|excepci[oó]n|excepciones"
            + "|pued(?:e|en|es|o)|podr[aáeé][ns]?|podr[ií]a[ns]?|permite[ns]?|permitid[oa]s?"
            + "|admitid[oa]s?|autorizad[oa]s?|elegibles?|elegibilidad|prohibid[oa]s?|proh[ií]be[ns]?"
            + "|deb(?:e|en|es)|deber[aá][ns]?|deber[ií]a[ns]?|tien(?:e|en|es)\\s+que|hay\\s+que"
            + "|obligatori[oa]s?|obligaci[oó]n(?:es)?|exige[ns]?|requiere[ns]?"
            + "|sin\\s+costos?|sin\\s+cargos?|gratis|gratuit[oa]s?|costos?|cargos?|tarifas?|comisi[oó]n(?:es)?|recargos?"
            + "|plazos?|\\d+\\s+(?:d[ií]as?|horas?|semanas?|meses)|d[ií]as?\\s+(?:naturales|h[aá]biles|calendario)"
            + "|horas?\\s+h[aá]biles|inmediat[oa]s?|inmediatamente|vigencia|vencimiento|vence[ns]?"
            + "|derechos?|garant[ií]as?|reembolsables?|reembolso|reembolsos|reembolsar"
            + "|acepta|aceptan|aceptar|cubre|cubren|cubrir"
            + "|necesita|necesitan|necesitar|ticket|tickets)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS
    );
    private static final Set<String> NEGACIONES_MEMORIA = Set.of(
            "no", "ni", "nunca", "jamás", "jamas", "tampoco",
            "ningún", "ningun", "ninguno", "ninguna", "ningunos", "ningunas",
            "nada", "nadie", "sin"
    );
    private static final Set<String> FUNCIONALES_MEMORIA = Set.of(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "al", "del", "lo",
            "a", "con", "de", "en", "para", "por", "sobre",
            "y", "e", "o", "u", "que", "se", "le", "les", "su", "sus", "tu", "tus", "te", "es", "fue"
    );
    private static final Set<String> CONECTORES_MEMORIA = Set.of(
            "cliente", "clienta", "prefiere", "prefieres", "preferencia",
            "según", "memoria", "registrada", "guardada", "hacer", "realizar",
            "conversación", "conversacion", "anterior", "anteriormente",
            "indicó", "indico", "informó", "informo",
            "mencionó", "menciono", "comentó", "comento", "consultó", "consulto"
    );

    private static final Logger log = LoggerFactory.getLogger(VerificadorRespuesta.class);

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

        /** Hay al menos una frase documental, transaccional o de memoria del cliente en la conclusión. */
        public boolean tieneRespaldo() {
            return cifraSinRespaldo == null
                    && respuestaDirecta.stream().anyMatch(frase -> frase.esFuente() || frase.esDato() || frase.esMemoria());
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
        return verificar(salida, consulta, fuentesEnviadas, resultadosHerramientas, Map.of(), esVigente);
    }

    /**
     * Comprueba la respuesta con las fuentes, los resultados de herramientas y las memorias del
     * cliente entregadas en este turno.
     *
     * @param memoriasEntregadas memorias por su {@code fuenteId} ({@code memoria:M1})
     */
    public Resultado verificar(
            SalidaModelo salida,
            String consulta,
            List<ResultadoFuente> fuentesEnviadas,
            Map<String, String> resultadosHerramientas,
            Map<String, MemoriaCliente> memoriasEntregadas,
            Predicate<ResultadoFuente> esVigente
    ) {
        Map<String, ResultadoFuente> enviadas = new LinkedHashMap<>();
        for (ResultadoFuente fuente : fuentesEnviadas) {
            enviadas.put(fuente.id(), fuente);
        }

        List<String> descartes = new ArrayList<>();
        Map<String, ResultadoFuente> citas = new LinkedHashMap<>();
        Map<String, String> datosCitados = new LinkedHashMap<>();
        Set<String> memoriasMostradas = new HashSet<>();
        Entregas entregas = new Entregas(enviadas, resultadosHerramientas, memoriasEntregadas, esVigente);
        List<FraseRespuesta> directa = revisarSeccion(salida.respuestaDirecta(), "respuesta", entregas,
                citas, datosCitados, descartes, memoriasMostradas);
        List<FraseRespuesta> detalles = revisarSeccion(salida.detalles(), "detalles", entregas,
                citas, datosCitados, descartes, memoriasMostradas);
        List<FraseRespuesta> condiciones = revisarSeccion(salida.condiciones(), "condiciones", entregas,
                citas, datosCitados, descartes, memoriasMostradas);

        String cifraSinRespaldo = buscarCifraSinRespaldo(
                consulta, citas.values(), datosCitados.values(), directa, detalles, condiciones
        );
        if (cifraSinRespaldo != null) {
            descartes.add("cifra sin respaldo en la pregunta, las fuentes, las herramientas o las memorias citadas");
        }

        return new Resultado(directa, detalles, condiciones, List.copyOf(citas.values()), List.copyOf(descartes), cifraSinRespaldo);
    }

    /** Lo que se entregó al modelo en este turno y que una frase puede citar. */
    private record Entregas(
            Map<String, ResultadoFuente> fuentes,
            Map<String, String> resultadosHerramientas,
            Map<String, MemoriaCliente> memorias,
            Predicate<ResultadoFuente> esVigente
    ) {
    }

    private List<FraseRespuesta> revisarSeccion(
            List<SalidaModelo.FraseModelo> frases,
            String seccion,
            Entregas entregas,
            Map<String, ResultadoFuente> citas,
            Map<String, String> datosCitados,
            List<String> descartes,
            Set<String> memoriasMostradas
    ) {
        Map<String, ResultadoFuente> enviadas = entregas.fuentes();
        Map<String, String> resultadosHerramientas = entregas.resultadosHerramientas();
        Predicate<ResultadoFuente> esVigente = entregas.esVigente();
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
            if (tipo == TipoFrase.MEMORIA) {
                MemoriaCliente memoria = entregas.memorias().get(fuenteId);
                if (memoria == null) {
                    descartes.add(donde + ": referencia de memoria " + (fuenteId.isEmpty() ? "ausente" : fuenteId)
                            + " no se entregó en este turno");
                    continue;
                }
                String motivoDescarte = null;
                if (REGLA_DE_POLITICA.matcher(texto).find()) {
                    motivoDescarte = donde + ": frase de memoria que afirma reglas de una política";
                } else if (!cifras(memoria.contenido()).containsAll(cifras(texto))) {
                    motivoDescarte = donde + ": cifra ausente en la memoria " + fuenteId;
                } else if (AFIRMACION_DE_REGLA_EN_MEMORIA.matcher(texto).find()) {
                    motivoDescarte = donde + ": frase de memoria que afirma reglas de una política";
                } else if (tieneNegacionAjena(texto, memoria.contenido())) {
                    motivoDescarte = donde + ": negación ausente en la memoria " + fuenteId;
                } else if (pierdeNegacionDeLaOracionQueLaRespalda(texto, memoria.contenido())) {
                    motivoDescarte = donde + ": la frase no conserva la negación de la memoria " + fuenteId;
                } else if (!palabrasRespaldadasEnMemoria(texto, memoria.contenido())) {
                    motivoDescarte = donde + ": palabras sin respaldo en la memoria " + fuenteId;
                }
                if (motivoDescarte != null) {
                    if (REGLA_DE_POLITICA.matcher(memoria.contenido()).find()
                            || AFIRMACION_DE_REGLA_EN_MEMORIA.matcher(memoria.contenido()).find()) {
                        descartes.add(motivoDescarte);
                        continue;
                    }
                    log.info("Frase de memoria sustituida por el contenido aprobado en {}.", donde);
                    texto = memoria.contenido();
                }
                if (!memoriasMostradas.add(memoria.id() + "\n" + normalizar(texto))) {
                    continue;
                }
                // La memoria cuenta como respaldo de sus cifras: se agrega a los datos citados.
                datosCitados.put(fuenteId, memoria.contenido());
                aprobadas.add(FraseRespuesta.memoria(texto, memoria.id()));
                continue;
            }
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
     * La frase se compara con la oración de la memoria que comparte más palabras de contenido.
     * Si esa oración niega algo, la frase tiene que conservar una negación. Si hay empate o
     * ninguna oración la respalda, se rechaza.
     */
    private static boolean pierdeNegacionDeLaOracionQueLaRespalda(String textoFrase, String textoMemoria) {
        if (textoMemoria == null || textoMemoria.isBlank()) {
            return true;
        }
        Set<String> contenidoFrase = palabrasDeContenido(textoFrase);
        int mejor = 0;
        boolean algunaEmpatadaNiega = false;
        for (String oracion : textoMemoria.split("(?<=[.!?])\\s+")) {
            if (oracion.isBlank()) {
                continue;
            }
            int puntaje = 0;
            Set<String> contenidoOracion = palabrasDeContenido(oracion);
            for (String palabra : contenidoFrase) {
                if (estaEnMemoria(palabra, contenidoOracion)) {
                    puntaje++;
                }
            }
            if (puntaje > mejor) {
                mejor = puntaje;
                algunaEmpatadaNiega = tieneNegacion(oracion);
            } else if (puntaje == mejor && puntaje > 0 && tieneNegacion(oracion)) {
                algunaEmpatadaNiega = true;
            }
        }
        if (mejor == 0) {
            return true;
        }
        return algunaEmpatadaNiega && !tieneNegacion(textoFrase);
    }

    private static boolean tieneNegacion(String texto) {
        for (String palabra : palabras(texto)) {
            if (NEGACIONES_MEMORIA.contains(palabra)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> palabrasDeContenido(String texto) {
        Set<String> resultado = new HashSet<>();
        for (String palabra : palabras(texto)) {
            if (!FUNCIONALES_MEMORIA.contains(palabra)
                    && !CONECTORES_MEMORIA.contains(palabra)
                    && !NEGACIONES_MEMORIA.contains(palabra)) {
                resultado.add(palabra);
            }
        }
        return resultado;
    }

    private static boolean tieneNegacionAjena(String textoFrase, String textoMemoria) {
        Set<String> enMemoria = palabras(textoMemoria);
        for (String palabra : palabras(textoFrase)) {
            if (NEGACIONES_MEMORIA.contains(palabra) && !enMemoria.contains(palabra)) {
                return true;
            }
        }
        return false;
    }

    private static boolean palabrasRespaldadasEnMemoria(String textoFrase, String textoMemoria) {
        Set<String> enMemoria = palabras(textoMemoria);
        boolean tieneContenidoDeMemoria = false;
        for (String palabra : palabras(textoFrase)) {
            boolean esConectorOFuncional = FUNCIONALES_MEMORIA.contains(palabra)
                    || CONECTORES_MEMORIA.contains(palabra);
            boolean respaldada = estaEnMemoria(palabra, enMemoria);
            if (!respaldada && !esConectorOFuncional) {
                return false;
            }
            if (respaldada && !esConectorOFuncional) {
                tieneContenidoDeMemoria = true;
            }
        }
        return tieneContenidoDeMemoria;
    }

    private static boolean estaEnMemoria(String palabra, Set<String> enMemoria) {
        return enMemoria.stream().anyMatch(candidate -> compartenRaiz(palabra, candidate));
    }

    private static boolean compartenRaiz(String primera, String segunda) {
        if (primera.length() < 5 || segunda.length() < 5) {
            return primera.equals(segunda);
        }
        return primera.regionMatches(0, segunda, 0, 5);
    }

    private static Set<String> palabras(String texto) {
        Set<String> resultado = new HashSet<>();
        if (texto == null) {
            return resultado;
        }
        String limpio = Normalizer.normalize(texto, Normalizer.Form.NFC).toLowerCase(ESPANOL);
        Matcher m = PALABRA.matcher(limpio);
        while (m.find()) {
            resultado.add(m.group());
        }
        return resultado;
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
