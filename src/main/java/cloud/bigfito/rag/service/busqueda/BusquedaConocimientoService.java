package cloud.bigfito.rag.service.busqueda;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import cloud.bigfito.rag.config.busqueda.BusquedaProperties;
import cloud.bigfito.rag.model.busqueda.ColeccionConocimiento;
import cloud.bigfito.rag.model.catalogo.CriteriosCatalogo;
import cloud.bigfito.rag.model.busqueda.FiltrosBusqueda;
import cloud.bigfito.rag.model.busqueda.ResultadoFuente;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.repository.busqueda.ConocimientoBusquedaRepository;
import cloud.bigfito.rag.service.embeddings.EmbeddingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Servicio de búsqueda de conocimiento sobre {@code faq} y {@code policy} (RF-05, RF-23 y RF-43).
 * <p>
 * Garantiza que:
 * <ul>
 *   <li>la búsqueda de texto nunca calcula vectores;</li>
 *   <li>solo se devuelven documentos con estado vigente;</li>
 *   <li>las secciones de política con {@code effective_date} o {@code expiration_date} fuera
 *       del día actual en la Ciudad de México quedan descartadas antes de llegar al modelo o a la pantalla.</li>
 * </ul>
 */
@Service
public class BusquedaConocimientoService {

    private static final int MARGEN_FILTRO_FECHAS = 5;
    private static final Logger log = LoggerFactory.getLogger(BusquedaConocimientoService.class);

    private final ConocimientoBusquedaRepository repository;
    private final EmbeddingsService embeddingsService;
    private final BusquedaProperties properties;
    private final Clock clock;

    public BusquedaConocimientoService(
            ConocimientoBusquedaRepository repository,
            EmbeddingsService embeddingsService,
            BusquedaProperties properties,
            Clock clock
    ) {
        this.repository = repository;
        this.embeddingsService = embeddingsService;
        this.properties = properties;
        this.clock = clock;
    }

    public ResultadosBusqueda buscar(String consulta, TipoBusqueda tipo) {
        return buscar(consulta, tipo, FiltrosBusqueda.VACIO, properties.limitePorOmision());
    }

    public ResultadosBusqueda buscar(String consulta, TipoBusqueda tipo, int limite) {
        return buscar(consulta, tipo, FiltrosBusqueda.VACIO, limite);
    }

    public ResultadosBusqueda buscar(
            String consulta,
            TipoBusqueda tipo,
            FiltrosBusqueda filtros,
            int limite
    ) {
        if (consulta == null || consulta.isBlank()) {
            throw new IllegalArgumentException("La consulta de búsqueda no puede estar vacía.");
        }

        TipoBusqueda modalidad = tipo != null ? tipo : TipoBusqueda.porOmision();
        FiltrosBusqueda filtrosSeguros = filtros != null ? filtros : FiltrosBusqueda.VACIO;
        int limiteEfectivo = normalizarLimite(limite);
        int limitePoliticasMongo = calcularLimitePoliticasConMargen(modalidad, limiteEfectivo);

        List<Double> vectorConsulta = modalidad.requiereVector()
                ? embeddingsService.vectorizarPregunta(consulta)
                : null;

        List<ResultadoFuente> faqsCrudas = ejecutarEnColeccion(
                ColeccionConocimiento.FAQ, modalidad, consulta, vectorConsulta, filtrosSeguros, limiteEfectivo
        );
        List<ResultadoFuente> politicasCrudas = ejecutarEnColeccion(
                ColeccionConocimiento.POLICY, modalidad, consulta, vectorConsulta, filtrosSeguros, limitePoliticasMongo
        );

        LocalDate hoyCiudadDeMexico = LocalDate.now(clock);
        List<ResultadoFuente> faqsVigentes = filtrarYRenumerar(faqsCrudas, hoyCiudadDeMexico, limiteEfectivo);
        List<ResultadoFuente> politicasVigentes = filtrarYRenumerar(politicasCrudas, hoyCiudadDeMexico, limiteEfectivo);

        log.info("Búsqueda {} completada: {} FAQs y {} secciones de política vigentes.",
                modalidad.codigo(), faqsVigentes.size(), politicasVigentes.size());

        return new ResultadosBusqueda(consulta, modalidad, faqsVigentes, politicasVigentes);
    }

    /**
     * Recupera solo FAQs vigentes para el catálogo (RF-59).
     * Reutiliza la misma recuperación y no consulta políticas ni el modelo de lenguaje.
     */
    public List<ResultadoFuente> buscarFaqs(String consulta, TipoBusqueda tipo, int limite) {
        String texto = CriteriosCatalogo.normalizarConsulta(consulta);
        if (texto.isEmpty()) {
            throw new IllegalArgumentException("La consulta de búsqueda no puede estar vacía.");
        }
        TipoBusqueda modalidad = tipo != null ? tipo : TipoBusqueda.porOmision();
        int limiteEfectivo = normalizarLimite(limite);
        List<Double> vectorConsulta = modalidad.requiereVector()
                ? embeddingsService.vectorizarPregunta(texto)
                : null;
        List<ResultadoFuente> faqsCrudas = ejecutarEnColeccion(
                ColeccionConocimiento.FAQ, modalidad, texto, vectorConsulta, FiltrosBusqueda.VACIO, limiteEfectivo
        );
        List<ResultadoFuente> faqsVigentes = filtrarYRenumerar(faqsCrudas, LocalDate.now(clock), limiteEfectivo);
        log.info("Búsqueda de FAQs {} completada: {} vigentes.", modalidad.codigo(), faqsVigentes.size());
        return faqsVigentes;
    }

    /** Lee una sección de política por su {@code _id} y la devuelve solo si está vigente hoy (RF-21). */
    public Optional<ResultadoFuente> politicaVigente(String id) {
        return repository.buscarPoliticaPorId(id)
                .filter(fuente -> esFuenteVigente(fuente, LocalDate.now(clock)));
    }

    /**
     * Comprueba si una fuente está vigente tanto por su estado documental como por sus fechas
     * opcionales {@code effective_date} y {@code expiration_date} frente al día en Ciudad de México (RF-43).
     */
    public boolean esFuenteVigente(ResultadoFuente fuente, LocalDate fechaReferencia) {
        if (fuente == null || fechaReferencia == null) {
            return false;
        }
        String estadoEsperado = fuente.coleccion().estadoVigente();
        if (!estadoEsperado.equals(fuente.estado())) {
            return false;
        }
        if (fuente.coleccion() == ColeccionConocimiento.POLICY) {
            return estaDentroDeVigenciaPorFechas(fuente.id(), fuente.vigenteDesde(), fuente.vigenteHasta(), fechaReferencia);
        }
        return true;
    }

    static boolean estaDentroDeVigenciaPorFechas(
            String idDocumento,
            String vigenteDesde,
            String vigenteHasta,
            LocalDate hoy
    ) {
        if (vigenteDesde != null && !vigenteDesde.isBlank()) {
            try {
                LocalDate desde = LocalDate.parse(vigenteDesde.trim());
                if (hoy.isBefore(desde)) {
                    return false;
                }
            } catch (DateTimeParseException ex) {
                log.warn("Fecha effective_date inválida ('{}') en {}: se descarta por seguridad.", vigenteDesde, idDocumento);
                return false;
            }
        }
        if (vigenteHasta != null && !vigenteHasta.isBlank()) {
            try {
                LocalDate hasta = LocalDate.parse(vigenteHasta.trim());
                if (hoy.isAfter(hasta)) {
                    return false;
                }
            } catch (DateTimeParseException ex) {
                log.warn("Fecha expiration_date inválida ('{}') en {}: se descarta por seguridad.", vigenteHasta, idDocumento);
                return false;
            }
        }
        return true;
    }

    private List<ResultadoFuente> ejecutarEnColeccion(
            ColeccionConocimiento coleccion,
            TipoBusqueda modalidad,
            String consulta,
            List<Double> vectorConsulta,
            FiltrosBusqueda filtros,
            int limite
    ) {
        return switch (modalidad) {
            case TEXTO -> repository.buscarPorTexto(coleccion, consulta, filtros, limite);
            case SEMANTICA -> repository.buscarSemantica(coleccion, vectorConsulta, filtros, limite);
            case HIBRIDA -> repository.buscarHibrida(coleccion, consulta, vectorConsulta, filtros, limite);
        };
    }

    private List<ResultadoFuente> filtrarYRenumerar(
            List<ResultadoFuente> crudos,
            LocalDate hoy,
            int limiteEfectivo
    ) {
        List<ResultadoFuente> vigentes = new ArrayList<>(Math.min(crudos.size(), limiteEfectivo));
        int posicion = 1;
        for (ResultadoFuente item : crudos) {
            if (esFuenteVigente(item, hoy)) {
                vigentes.add(item.conPosicion(posicion++));
                if (vigentes.size() >= limiteEfectivo) {
                    break;
                }
            } else {
                log.debug("Fuente {} descartada en comprobación de vigencia (estado={}, desde={}, hasta={}, hoy={}).",
                        item.id(), item.estado(), item.vigenteDesde(), item.vigenteHasta(), hoy);
            }
        }
        return List.copyOf(vigentes);
    }

    private int normalizarLimite(int limiteSolicitado) {
        int base = limiteSolicitado <= 0 ? properties.limitePorOmision() : limiteSolicitado;
        return Math.min(base, properties.limiteMaximo());
    }

    private int calcularLimitePoliticasConMargen(TipoBusqueda modalidad, int limiteEfectivo) {
        int conMargen = Math.min(properties.limiteMaximo(), limiteEfectivo + MARGEN_FILTRO_FECHAS);
        if (modalidad == TipoBusqueda.HIBRIDA) {
            return Math.max(limiteEfectivo, Math.min(conMargen, properties.porBusquedaHibrida()));
        }
        if (modalidad == TipoBusqueda.SEMANTICA) {
            return Math.max(limiteEfectivo, Math.min(conMargen, properties.candidatosVector()));
        }
        return conMargen;
    }
}
