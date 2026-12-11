package cloud.bigfito.rag.service.copiloto;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import cloud.bigfito.rag.config.copiloto.CopilotoProperties;
import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.copiloto.EstadoRespuestaCopiloto;
import cloud.bigfito.rag.model.copiloto.RespuestaCopiloto;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import org.springframework.ai.model.tool.ToolCallLimitExceededException;
import cloud.bigfito.rag.service.copiloto.herramientas.EjecutorHerramientas;
import cloud.bigfito.rag.service.copiloto.herramientas.PedidoHerramientas;
import cloud.bigfito.rag.service.copiloto.herramientas.ProductoHerramientas;
import cloud.bigfito.rag.service.copiloto.herramientas.RegistroHerramientas;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Orquesta un turno de consulta en la fase 1: recupera fuentes vigentes, decide si son lo
 * bastante relevantes para llamar al modelo, construye el contexto para Claude, comprueba cada
 * frase devuelta y degrada con limpieza si el modelo falla (RF-08, RF-20 parcial y RF-46).
 * <p>
 * Cumple RF-46: no accede a {@code MongoTemplate} ni a bases de datos directamente; recibe las
 * fuentes ya recuperadas de {@link BusquedaConocimientoService}.
 */
@Service
public class CopilotoService {

    static final String RUTA_INSTRUCCIONES = "prompts/instrucciones-sistema.txt";

    static final String MENSAJE_SIN_INFORMACION_POR_OMISION =
            "No tengo información suficiente para confirmar esta condición. "
            + "Las fuentes vigentes consultadas no documentan el dato solicitado.";

    static final String AVISO_FALLO_MODELO =
            "No pudimos generar la respuesta del copiloto en este momento. "
            + "Tu consulta se conservó y puedes revisar las fuentes vigentes encontradas o intentarlo de nuevo.";

    static final String MENSAJE_LIMITE_HERRAMIENTAS =
            "Se alcanzó el límite de consultas transaccionales para este turno. "
            + "No se generó una respuesta con información incompleta; reformula la consulta en pasos más pequeños.";

    private static final Pattern DIGITO = Pattern.compile("\\d");
    private static final Logger log = LoggerFactory.getLogger(CopilotoService.class);

    private final BusquedaConocimientoService busquedaService;
    private final ChatClient chatClient;
    private final CopilotoProperties properties;
    private final Clock clock;
    private final Supplier<Boolean> proveedorClaveConfigurada;
    private final String instruccionesSistema;
    private final VerificadorRespuesta verificador;
    private final PedidoHerramientas pedidoHerramientas;
    private final ProductoHerramientas productoHerramientas;
    private final EjecutorHerramientas ejecutorHerramientas;
    private final BeanOutputConverter<SalidaModelo> convertidor = new BeanOutputConverter<>(SalidaModelo.class);

    @Autowired
    public CopilotoService(
            BusquedaConocimientoService busquedaService,
            ChatClient chatClient,
            CopilotoProperties properties,
            Clock clock,
            @Value("${spring.ai.anthropic.api-key:}") String anthropicApiKey,
            PedidoHerramientas pedidoHerramientas,
            ProductoHerramientas productoHerramientas,
            EjecutorHerramientas ejecutorHerramientas
    ) {
        this(
                busquedaService,
                chatClient,
                properties,
                clock,
                () -> anthropicApiKey != null && !anthropicApiKey.isBlank(),
                new ClassPathResource(RUTA_INSTRUCCIONES),
                pedidoHerramientas,
                productoHerramientas,
                ejecutorHerramientas
        );
    }

    public CopilotoService(
            BusquedaConocimientoService busquedaService,
            ChatClient chatClient,
            CopilotoProperties properties,
            Clock clock,
            Supplier<Boolean> proveedorClaveConfigurada,
            Resource recursoInstrucciones
    ) {
        this(busquedaService, chatClient, properties, clock, proveedorClaveConfigurada,
                recursoInstrucciones, null, null, null);
    }

    public CopilotoService(
            BusquedaConocimientoService busquedaService,
            ChatClient chatClient,
            CopilotoProperties properties,
            Clock clock,
            Supplier<Boolean> proveedorClaveConfigurada,
            Resource recursoInstrucciones,
            PedidoHerramientas pedidoHerramientas,
            ProductoHerramientas productoHerramientas,
            EjecutorHerramientas ejecutorHerramientas
    ) {
        this.busquedaService = busquedaService;
        this.chatClient = chatClient;
        this.properties = properties;
        this.clock = clock;
        this.proveedorClaveConfigurada = proveedorClaveConfigurada;
        this.instruccionesSistema = leerRecursoUtf8(recursoInstrucciones);
        this.verificador = new VerificadorRespuesta(properties.palabrasMinimasCita());
        this.pedidoHerramientas = pedidoHerramientas;
        this.productoHerramientas = productoHerramientas;
        this.ejecutorHerramientas = ejecutorHerramientas;
    }

    public RespuestaCopiloto responder(String consulta, TipoBusqueda tipoSolicitado) {
        return responder(consulta, tipoSolicitado, null);
    }

    public RespuestaCopiloto responder(String consulta, TipoBusqueda tipoSolicitado, Long clienteId) {
        if (consulta == null || consulta.isBlank()) {
            throw new IllegalArgumentException("La consulta del operador no puede estar vacía.");
        }

        TipoBusqueda modalidad = tipoSolicitado != null ? tipoSolicitado : TipoBusqueda.porOmision();
        int limiteBusqueda = Math.max(properties.fuentesPorLista(), 10);
        ResultadosBusqueda resultados = busquedaService.buscar(consulta, modalidad, limiteBusqueda);

        List<ResultadoFuente> politicasSeleccionadas = recortarLista(resultados.politicas(), properties.fuentesPorLista());
        List<ResultadoFuente> faqsSeleccionadas = recortarLista(resultados.faqs(), properties.fuentesPorLista());

        List<ResultadoFuente> fuentesEnviadas = new ArrayList<>(
                politicasSeleccionadas.size() + faqsSeleccionadas.size()
        );
        fuentesEnviadas.addAll(politicasSeleccionadas);
        fuentesEnviadas.addAll(faqsSeleccionadas);

        if (fuentesEnviadas.isEmpty() && !herramientasDisponibles()) {
            log.info("Turno sin fuentes vigentes recuperadas (modalidad={}). Se devuelve aviso de información insuficiente.",
                    modalidad.codigo());
            return sinInformacion(consulta, modalidad, MENSAJE_SIN_INFORMACION_POR_OMISION, fuentesEnviadas, resultados);
        }

        // RF-08: si ningún resultado alcanza el puntaje mínimo, no se llama al modelo.
        double umbral = properties.umbralRelevancia().para(modalidad);
        double mejorPuntaje = mejorPuntaje(modalidad, fuentesEnviadas);
        if (!fuentesEnviadas.isEmpty() && umbral > 0 && mejorPuntaje < umbral) {
            log.info("Turno sin fuentes relevantes: el mejor puntaje {} no alcanza el umbral {} (modalidad={}). No se llama al modelo.",
                    String.format(Locale.ROOT, "%.4f", mejorPuntaje), umbral, modalidad.codigo());
            return sinInformacion(consulta, modalidad, MENSAJE_SIN_INFORMACION_POR_OMISION, fuentesEnviadas, resultados);
        }

        if (!Boolean.TRUE.equals(proveedorClaveConfigurada.get())) {
            log.warn("Clave del modelo no configurada: se entregan las {} fuentes vigentes sin llamar a Claude.",
                    fuentesEnviadas.size());
            return falloModelo(consulta, modalidad, fuentesEnviadas, resultados);
        }

        String mensajeUsuario = armarMensajeConFuentes(consulta, politicasSeleccionadas, faqsSeleccionadas)
                + instruccionesHerramientas(clienteId)
                + "\n" + convertidor.getFormat();
        RegistroHerramientas registroHerramientas = new RegistroHerramientas();
        SalidaModelo salida;
        try {
            ChatClient.ChatClientRequestSpec solicitud = chatClient.prompt()
                    .system(instruccionesSistema)
                    .user(mensajeUsuario);
            if (herramientasDisponibles()) {
                solicitud.tools(pedidoHerramientas, productoHerramientas)
                        .toolContext(ejecutorHerramientas.nuevoContexto(clienteId, registroHerramientas).getContext());
            }
            ChatResponse chatResponse = solicitud.call().chatResponse();

            if (esTopeHerramientas(chatResponse)) {
                return sinInformacion(consulta, modalidad, MENSAJE_LIMITE_HERRAMIENTAS, fuentesEnviadas, resultados);
            }
            String motivo = motivoDeFallo(chatResponse);
            if (motivo != null) {
                log.warn("Respuesta del modelo no utilizable: {}. Se trata como fallo del modelo.", motivo);
                return falloModelo(consulta, modalidad, fuentesEnviadas, resultados);
            }
            salida = convertidor.convert(chatResponse.getResult().getOutput().getText());
        } catch (ToolCallLimitExceededException ex) {
            log.info("Tope del ciclo de herramientas alcanzado; se cierra el turno sin inventar una respuesta.");
            return sinInformacion(consulta, modalidad, MENSAJE_LIMITE_HERRAMIENTAS, fuentesEnviadas, resultados);
        } catch (RuntimeException ex) {
            log.error("Fallo al invocar al modelo de lenguaje o al leer su respuesta: {}", ex.getMessage());
            return falloModelo(consulta, modalidad, fuentesEnviadas, resultados);
        } finally {
            registrarUsoHerramientas(registroHerramientas);
        }

        if (salida == null || salida.informacionSuficiente() == null) {
            log.warn("El modelo devolvió una estructura vacía o incompleta.");
            return falloModelo(consulta, modalidad, fuentesEnviadas, resultados);
        }

        if (!salida.informacionSuficiente()) {
            return sinInformacion(consulta, modalidad, explicacionSegura(salida.explicacion()), fuentesEnviadas, resultados);
        }

        LocalDate hoyCiudadDeMexico = LocalDate.now(clock);
        VerificadorRespuesta.Resultado verificacion = verificador.verificar(
                salida, consulta, fuentesEnviadas, registroHerramientas.resultados(),
                fuente -> busquedaService.esFuenteVigente(fuente, hoyCiudadDeMexico)
        );
        verificacion.descartes().forEach(motivo -> log.warn("Comprobación de la respuesta (RF-08): {}.", motivo));

        if (!verificacion.tieneRespaldo()) {
            log.warn("Respuesta descartada: {} (modalidad={}).",
                    verificacion.cifraSinRespaldo() != null
                            ? "tiene una cifra que no está en la pregunta ni en las fuentes citadas"
                            : "no quedó ninguna frase respaldada por una fuente en la respuesta directa",
                    modalidad.codigo());
            return sinInformacion(consulta, modalidad, MENSAJE_SIN_INFORMACION_POR_OMISION, fuentesEnviadas, resultados);
        }

        log.info("Turno respondido con {} citas verificadas de {} fuentes enviadas y {} descartes (modalidad={}).",
                verificacion.citas().size(), fuentesEnviadas.size(), verificacion.descartes().size(), modalidad.codigo());

        return new RespuestaCopiloto(
                EstadoRespuestaCopiloto.CON_FUENTES,
                consulta,
                modalidad,
                Instant.now(clock),
                verificacion.respuestaDirecta(),
                verificacion.detalles(),
                verificacion.condiciones(),
                null,
                null,
                verificacion.citas(),
                fuentesEnviadas,
                resultados
        );
    }

    private void registrarUsoHerramientas(RegistroHerramientas registro) {
        int maximo = ejecutorHerramientas != null ? ejecutorHerramientas.maximo() : 0;
        if (registro.llamadas().isEmpty()) {
            log.info("Herramientas usadas en el turno: ninguna (0 de {}).", maximo);
            return;
        }
        log.info("Herramientas usadas en el turno: {}: {} de {}.",
                String.join(", ", registro.llamadas()), registro.llamadas().size(), maximo);
    }

    private boolean herramientasDisponibles() {
        return pedidoHerramientas != null && productoHerramientas != null && ejecutorHerramientas != null;
    }

    private String instruccionesHerramientas(Long clienteId) {
        if (!herramientasDisponibles()) {
            return "";
        }
        return "\nHERRAMIENTAS TRANSACCIONALES DISPONIBLES\n"
                + (clienteId == null
                ? "No hay cliente identificado: no uses herramientas de pedidos.\n"
                : "Hay un cliente identificado y validado por el servidor; puedes usar herramientas de sus pedidos.\n")
                + "Para cada dato obtenido con una herramienta usa tipo DATO y en fuenteId la referencia "
                + "pedido:WM-número o producto:SKU devuelta por ella. No incluyas datos personales.\n";
    }

    /**
     * El mejor puntaje de las fuentes que se enviarían al modelo. En la híbrida se usa el
     * puntaje de su parte semántica, porque el de la fusión solo depende de la posición.
     */
    public static double mejorPuntaje(TipoBusqueda modalidad, List<ResultadoFuente> fuentes) {
        double mejor = 0.0d;
        for (ResultadoFuente fuente : fuentes) {
            double puntaje = modalidad == TipoBusqueda.HIBRIDA
                    ? (fuente.origen() != null ? fuente.origen().puntajeSemantico() : 0.0d)
                    : fuente.puntaje();
            mejor = Math.max(mejor, puntaje);
        }
        return mejor;
    }

    String armarMensajeConFuentes(
            String consulta,
            List<ResultadoFuente> politicas,
            List<ResultadoFuente> faqs
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("FUENTES VIGENTES RECUPERADAS PARA ESTA CONSULTA\n");
        sb.append("(Usa únicamente estas fuentes. En cada frase de tipo FUENTE pon su ID exacto en fuenteId ")
                .append("y copia en citaTextual una frase tal cual aparece en su contenido).\n\n");

        sb.append("=== POLÍTICAS OFICIALES (mayor autoridad) ===\n");
        if (politicas.isEmpty()) {
            sb.append("Ninguna sección de política recuperada.\n\n");
        } else {
            for (ResultadoFuente p : politicas) {
                sb.append("[ID: ").append(p.id()).append("]\n");
                sb.append("Política: ").append(p.titulo()).append(" (").append(p.etiquetaCita()).append(")\n");
                if (p.tituloSeccion() != null && !p.tituloSeccion().isBlank()) {
                    sb.append("Título de sección: ").append(p.tituloSeccion()).append('\n');
                }
                sb.append("Nivel de autoridad: ").append(p.nivelAutoridad())
                        .append(" | Tipo: ").append(valorONoRegistrado(p.tipoDocumento()))
                        .append(" | Última verificación: ").append(valorONoRegistrado(p.ultimaVerificacion()));
                if (p.vigenteDesde() != null) {
                    sb.append(" | Vigente desde: ").append(p.vigenteDesde());
                }
                if (p.vigenteHasta() != null) {
                    sb.append(" | Vigente hasta: ").append(p.vigenteHasta());
                }
                sb.append('\n');
                sb.append("Contenido:\n").append(p.fragmento()).append("\n\n");
            }
        }

        sb.append("=== PREGUNTAS FRECUENTES (nivel de autoridad 5) ===\n");
        if (faqs.isEmpty()) {
            sb.append("Ninguna pregunta frecuente recuperada.\n\n");
        } else {
            for (ResultadoFuente f : faqs) {
                sb.append("[ID: ").append(f.id()).append("]\n");
                sb.append("Pregunta: ").append(f.titulo()).append('\n');
                sb.append("Última verificación: ").append(valorONoRegistrado(f.ultimaVerificacion())).append('\n');
                sb.append("Respuesta:\n").append(f.fragmento()).append('\n');
                if (f.condiciones() != null && !f.condiciones().isBlank()) {
                    sb.append("Condiciones: ").append(f.condiciones()).append('\n');
                }
                sb.append('\n');
            }
        }

        sb.append("=== CONSULTA DEL OPERADOR ===\n");
        sb.append("<consulta_operador>\n").append(consulta.trim()).append("\n</consulta_operador>\n");
        return sb.toString();
    }

    /** La explicación del modelo solo se muestra si no trae cifras; si no, el mensaje fijo. */
    private static String explicacionSegura(String explicacion) {
        if (explicacion == null || explicacion.isBlank() || DIGITO.matcher(explicacion).find()) {
            return MENSAJE_SIN_INFORMACION_POR_OMISION;
        }
        return explicacion.trim();
    }

    private RespuestaCopiloto sinInformacion(
            String consulta,
            TipoBusqueda modalidad,
            String explicacion,
            List<ResultadoFuente> fuentesEnviadas,
            ResultadosBusqueda resultados
    ) {
        return new RespuestaCopiloto(
                EstadoRespuestaCopiloto.SIN_INFORMACION,
                consulta,
                modalidad,
                Instant.now(clock),
                List.of(),
                List.of(),
                List.of(),
                explicacion,
                null,
                List.of(),
                fuentesEnviadas,
                resultados
        );
    }

    private RespuestaCopiloto falloModelo(
            String consulta,
            TipoBusqueda modalidad,
            List<ResultadoFuente> fuentesEnviadas,
            ResultadosBusqueda resultados
    ) {
        return new RespuestaCopiloto(
                EstadoRespuestaCopiloto.FALLO_MODELO,
                consulta,
                modalidad,
                Instant.now(clock),
                List.of(),
                List.of(),
                List.of(),
                null,
                AVISO_FALLO_MODELO,
                List.of(),
                fuentesEnviadas,
                resultados
        );
    }

    private static boolean esTopeHerramientas(ChatResponse chatResponse) {
        if (chatResponse == null || chatResponse.getResults() == null) {
            return false;
        }
        return chatResponse.getResults().stream()
                .map(Generation::getMetadata)
                .filter(java.util.Objects::nonNull)
                .map(ChatGenerationMetadata::getFinishReason)
                .filter(java.util.Objects::nonNull)
                .anyMatch(ToolCallLimitExceededException.FINISH_REASON::equalsIgnoreCase);
    }

    /**
     * Motivo por el que la respuesta no se puede usar, o {@code null} si se puede: sin
     * resultado, rechazo del modelo ({@code refusal}) o respuesta cortada por el límite de tokens.
     */
    private static String motivoDeFallo(ChatResponse chatResponse) {
        if (chatResponse == null || chatResponse.getResults() == null || chatResponse.getResults().isEmpty()
                || chatResponse.getResult() == null || chatResponse.getResult().getOutput() == null) {
            return "sin resultado";
        }
        for (Generation gen : chatResponse.getResults()) {
            ChatGenerationMetadata meta = gen.getMetadata();
            if (meta == null) {
                continue;
            }
            String finishReason = meta.getFinishReason() == null ? "" : meta.getFinishReason().trim();
            if ("refusal".equalsIgnoreCase(finishReason) || meta.getFinishReasonCategory() == FinishReasonCategory.FILTERED) {
                return "el modelo rechazó responder (refusal)";
            }
            if ("max_tokens".equalsIgnoreCase(finishReason) || meta.getFinishReasonCategory() == FinishReasonCategory.TRUNCATED) {
                return "respuesta cortada por el límite de tokens (spring.ai.anthropic.chat.max-tokens)";
            }
        }
        return null;
    }

    private static List<ResultadoFuente> recortarLista(List<ResultadoFuente> lista, int maximo) {
        if (lista == null || lista.isEmpty() || maximo <= 0) {
            return List.of();
        }
        return lista.size() <= maximo ? lista : lista.subList(0, maximo);
    }

    private static String valorONoRegistrado(String valor) {
        return (valor == null || valor.isBlank()) ? "No registrado" : valor;
    }

    private static String leerRecursoUtf8(Resource recurso) {
        try {
            String contenido = recurso.getContentAsString(StandardCharsets.UTF_8);
            if (contenido.isBlank()) {
                throw new IllegalStateException("El archivo de instrucciones del sistema está vacío: " + recurso);
            }
            return contenido;
        } catch (IOException ex) {
            throw new UncheckedIOException("No se pudo leer el archivo de instrucciones del sistema: " + recurso, ex);
        }
    }
}
