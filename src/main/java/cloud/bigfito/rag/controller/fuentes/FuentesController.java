package cloud.bigfito.rag.controller.fuentes;

import cloud.bigfito.rag.config.busqueda.BusquedaProperties;
import cloud.bigfito.rag.model.busqueda.ResultadosBusqueda;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings;
import cloud.bigfito.rag.model.fuentes.CriterioOrden;
import cloud.bigfito.rag.model.fuentes.PresentadorFuentes;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Página propia de resultados de la base de conocimiento (RF-31 y RF-23).
 * No llama al modelo de lenguaje.
 */
@Controller
public class FuentesController {

    public static final String AVISO_VECTORES =
            "No pude usar la búsqueda de vectores. La búsqueda de texto sigue disponible. No cambié el tipo que elegiste.";
    public static final String ERROR_BUSQUEDA =
            "No pudimos consultar las fuentes en este momento. Inténtalo de nuevo.";
    public static final String ERROR_TIPO = "Ese tipo de búsqueda no existe.";
    public static final String ERROR_ORDEN = "Ese orden no existe.";

    private static final Logger log = LoggerFactory.getLogger(FuentesController.class);

    private final BusquedaConocimientoService busqueda;
    private final BusquedaProperties propiedades;

    public FuentesController(BusquedaConocimientoService busqueda, BusquedaProperties propiedades) {
        this.busqueda = busqueda;
        this.propiedades = propiedades;
    }

    @GetMapping("/fuentes")
    public String mostrar(
            @RequestParam(name = "consulta", required = false) String consulta,
            @RequestParam(name = "tipo", required = false) String tipo,
            @RequestParam(name = "paginaFaqs", defaultValue = "1") int paginaFaqs,
            @RequestParam(name = "paginaPoliticas", defaultValue = "1") int paginaPoliticas,
            @RequestParam(name = "ordenFaqs", required = false) String ordenFaqs,
            @RequestParam(name = "ordenPoliticas", required = false) String ordenPoliticas,
            Model model
    ) {
        model.addAttribute("modalidades", TipoBusqueda.values());
        String texto = consulta == null ? "" : consulta.trim();
        model.addAttribute("consulta", texto);

        TipoBusqueda modalidad;
        try {
            modalidad = TipoBusqueda.desdeCodigo(tipo);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("tipo", TipoBusqueda.porOmision());
            model.addAttribute("ordenFaqs", CriterioOrden.RELEVANCIA);
            model.addAttribute("ordenPoliticas", CriterioOrden.RELEVANCIA);
            model.addAttribute("errorTipo", ERROR_TIPO);
            return "fuentes";
        }
        model.addAttribute("tipo", modalidad);

        CriterioOrden criterioFaqs;
        CriterioOrden criterioPoliticas;
        try {
            criterioFaqs = CriterioOrden.desdeCodigo(ordenFaqs);
            criterioPoliticas = CriterioOrden.desdeCodigo(ordenPoliticas);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("ordenFaqs", CriterioOrden.RELEVANCIA);
            model.addAttribute("ordenPoliticas", CriterioOrden.RELEVANCIA);
            model.addAttribute("errorOrden", ERROR_ORDEN);
            return "fuentes";
        }
        model.addAttribute("ordenFaqs", criterioFaqs);
        model.addAttribute("ordenPoliticas", criterioPoliticas);

        if (texto.isEmpty()) {
            return "fuentes";
        }

        try {
            ResultadosBusqueda resultados = busqueda.buscar(texto, modalidad, propiedades.limiteMaximo());
            PresentadorFuentes.ListadoFuentes listado = PresentadorFuentes.presentar(
                    resultados.faqs(),
                    resultados.politicas(),
                    modalidad,
                    criterioFaqs,
                    criterioPoliticas,
                    paginaFaqs,
                    paginaPoliticas
            );
            model.addAttribute("faqs", listado.faqs());
            model.addAttribute("politicas", listado.politicas());
            log.info("Página de fuentes mostrada: tipo={}, faqs={}, politicas={}.",
                    modalidad.codigo(), listado.faqs().total(), listado.politicas().total());
        } catch (ExcepcionEmbeddings ex) {
            log.warn("La página de fuentes no pudo usar vectores (tipo={}, codigo={}).",
                    modalidad.codigo(), ex.codigo());
            model.addAttribute("avisoVectores", AVISO_VECTORES);
        } catch (DataAccessException ex) {
            log.error("Fallo controlado al consultar fuentes (tipo={}): {}", modalidad.codigo(), ex.getMessage());
            model.addAttribute("errorBusqueda", ERROR_BUSQUEDA);
        }
        return "fuentes";
    }
}
