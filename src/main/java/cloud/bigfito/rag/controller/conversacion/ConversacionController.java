package cloud.bigfito.rag.controller.conversacion;

import java.time.ZoneId;
import java.util.List;

import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.conversacion.FormularioConsulta;
import cloud.bigfito.rag.model.conversacion.VistaTurno;
import cloud.bigfito.rag.model.copiloto.EstadoRespuestaCopiloto;
import cloud.bigfito.rag.model.copiloto.RespuestaCopiloto;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Controlador Spring MVC de la pantalla principal en la fase 1 (RF-01 parcial y RF-24).
 */
@Controller
public class ConversacionController {

    static final String ERROR_CONSULTA_VACIA =
            "Escribe la consulta del cliente en lenguaje natural antes de enviar.";

    static final String ERROR_BUSQUEDA_NO_DISPONIBLE =
            "No pudimos consultar la base de conocimiento en este momento. "
            + "Tu consulta se conservó; verifica los servicios o cambia el tipo de búsqueda e inténtalo de nuevo.";

    private static final Logger log = LoggerFactory.getLogger(ConversacionController.class);

    private final CopilotoService copilotoService;
    private final ZoneId zonaHoraria;

    public ConversacionController(CopilotoService copilotoService, ZoneId zonaHoraria) {
        this.copilotoService = copilotoService;
        this.zonaHoraria = zonaHoraria;
    }

    @GetMapping("/")
    public String raiz() {
        return "redirect:/home";
    }

    @GetMapping("/home")
    public String mostrarPantallaPrincipal(Model model) {
        prepararCatalogos(model);
        model.addAttribute("formulario", FormularioConsulta.vacio());
        return "home";
    }

    @PostMapping("/home")
    public String procesarConsulta(
            @RequestParam(name = "consulta", required = false) String consulta,
            @RequestParam(name = "modo", required = false) String modo,
            Model model
    ) {
        prepararCatalogos(model);

        TipoBusqueda modalidad = resolverModalidadSegura(modo);
        if (consulta == null || consulta.isBlank()) {
            model.addAttribute("formulario", new FormularioConsulta(consulta == null ? "" : consulta, modalidad.codigo()));
            model.addAttribute("errorValidacion", ERROR_CONSULTA_VACIA);
            return "home";
        }

        String consultaLimpia = consulta.trim();
        try {
            RespuestaCopiloto respuesta = copilotoService.responder(consultaLimpia, modalidad);
            VistaTurno vista = VistaTurno.desde(respuesta, zonaHoraria);
            model.addAttribute("vista", vista);

            // Si el modelo falló, se conserva la consulta escrita para permitir reintentar (RF-01 y RF-46).
            String textoEnCaja = respuesta.estado() == EstadoRespuestaCopiloto.FALLO_MODELO
                    ? consulta
                    : "";
            model.addAttribute("formulario", new FormularioConsulta(textoEnCaja, modalidad.codigo()));
        } catch (RuntimeException ex) {
            log.error("Fallo al ejecutar la búsqueda de conocimiento (modalidad={}): {}",
                    modalidad.codigo(), ex.getMessage());
            model.addAttribute("formulario", new FormularioConsulta(consulta, modalidad.codigo()));
            model.addAttribute("errorSistema", ERROR_BUSQUEDA_NO_DISPONIBLE);
        }

        return "home";
    }

    private static void prepararCatalogos(Model model) {
        model.addAttribute("modalidades", List.of(
                TipoBusqueda.TEXTO,
                TipoBusqueda.SEMANTICA,
                TipoBusqueda.HIBRIDA
        ));
    }

    private static TipoBusqueda resolverModalidadSegura(String modo) {
        try {
            return TipoBusqueda.desdeCodigo(modo);
        } catch (IllegalArgumentException ex) {
            return TipoBusqueda.porOmision();
        }
    }
}
