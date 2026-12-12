package cloud.bigfito.rag.controller.conversacion;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import cloud.bigfito.rag.controller.cliente.ClienteController;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.conversacion.FormularioConsulta;
import cloud.bigfito.rag.model.conversacion.VistaTurno;
import cloud.bigfito.rag.model.copiloto.EstadoRespuestaCopiloto;
import cloud.bigfito.rag.model.copiloto.RespuestaCopiloto;
import cloud.bigfito.rag.model.memoria.ExcepcionTurnoEnCurso;
import cloud.bigfito.rag.service.acceso.OperadorAutenticadoService;
import cloud.bigfito.rag.service.cliente.ClienteService;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import cloud.bigfito.rag.service.memoria.ControlConcurrenciaConversacion;
import cloud.bigfito.rag.service.memoria.ConversacionMemoriaService;
import cloud.bigfito.rag.service.pedido.PresentadorEstados;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.WebUtils;

/**
 * Controlador Spring MVC del área principal de conversación ({@code /home}), integrando la
 * conversación activa en MongoDB ({@code wellmart.conversacionId}), la validación de titularidad
 * del operador (RF-44) y el control de un turno a la vez con HTTP 409 (RF-01, RF-03 y RF-24).
 */
@Controller
public class ConversacionController {

    public static final String CONVERSACION_SESION = ConversacionMemoriaService.CONVERSACION_SESION;

    static final String ERROR_CONSULTA_VACIA =
            "Escribe la consulta del cliente en lenguaje natural antes de enviar.";

    static final String ERROR_BUSQUEDA_NO_DISPONIBLE =
            "No pudimos consultar la base de conocimiento en este momento. "
            + "Tu consulta se conservó; verifica los servicios o cambia el tipo de búsqueda e inténtalo de nuevo.";

    private static final Logger log = LoggerFactory.getLogger(ConversacionController.class);

    private final CopilotoService copilotoService;
    private final ClienteService clienteService;
    private final PresentadorEstados presentadorEstados;
    private final ZoneId zonaHoraria;
    private final @Nullable ConversacionMemoriaService memoriaService;
    private final @Nullable ControlConcurrenciaConversacion controlConcurrencia;
    private final @Nullable OperadorAutenticadoService operadorAutenticadoService;

    @Autowired
    public ConversacionController(
            CopilotoService copilotoService,
            ClienteService clienteService,
            PresentadorEstados presentadorEstados,
            ZoneId zonaHoraria,
            ObjectProvider<ConversacionMemoriaService> memoriaServiceProvider,
            ObjectProvider<ControlConcurrenciaConversacion> controlConcurrenciaProvider,
            ObjectProvider<OperadorAutenticadoService> operadorAutenticadoProvider
    ) {
        this.copilotoService = copilotoService;
        this.clienteService = clienteService;
        this.presentadorEstados = presentadorEstados;
        this.zonaHoraria = zonaHoraria;
        this.memoriaService = memoriaServiceProvider.getIfAvailable();
        this.controlConcurrencia = controlConcurrenciaProvider.getIfAvailable();
        this.operadorAutenticadoService = operadorAutenticadoProvider.getIfAvailable();
    }

    public ConversacionController(
            CopilotoService copilotoService,
            ClienteService clienteService,
            PresentadorEstados presentadorEstados,
            ZoneId zonaHoraria
    ) {
        this.copilotoService = copilotoService;
        this.clienteService = clienteService;
        this.presentadorEstados = presentadorEstados;
        this.zonaHoraria = zonaHoraria;
        this.memoriaService = null;
        this.controlConcurrencia = null;
        this.operadorAutenticadoService = null;
    }

    @GetMapping("/")
    public String raiz() {
        return "redirect:/home";
    }

    @GetMapping("/home")
    public String mostrarPantallaPrincipal(
            @RequestParam(name = "conversacionId", required = false) String conversacionIdParam,
            Model model,
            HttpSession session
    ) {
        prepararCatalogos(model);
        sincronizarConversacionSolicitada(conversacionIdParam, session);
        Long clienteId = prepararCliente(model, session);
        cargarTurnosConversacionActiva(model, session, clienteId);
        model.addAttribute("formulario", FormularioConsulta.vacio());
        return "home";
    }

    @PostMapping("/home")
    public String procesarConsulta(
            @RequestParam(name = "consulta", required = false) String consulta,
            @RequestParam(name = "modo", required = false) String modo,
            Model model,
            HttpSession session,
            HttpServletResponse response
    ) {
        prepararCatalogos(model);
        Long clienteId = prepararCliente(model, session);

        TipoBusqueda modalidad = resolverModalidadSegura(modo);
        if (consulta == null || consulta.isBlank()) {
            cargarTurnosConversacionActiva(model, session, clienteId);
            model.addAttribute("formulario", new FormularioConsulta(consulta == null ? "" : consulta, modalidad.codigo()));
            model.addAttribute("errorValidacion", ERROR_CONSULTA_VACIA);
            return "home";
        }

        String consultaLimpia = consulta.trim();
        if (memoriaService == null || controlConcurrencia == null) {
            ejecutarTurnoSinMemoria(consulta, consultaLimpia, modalidad, clienteId, model);
            return "home";
        }

        String operador = resolverOperadorActual();
        String conversacionId = resolverOReservarConversacion(session, operador, clienteId);

        if (!controlConcurrencia.intentarAdquirir(conversacionId)) {
            log.info("Turno concurrente rechazado con 409 sobre la conversación activa {}", conversacionId);
            response.setStatus(HttpStatus.CONFLICT.value());
            List<VistaTurno> turnosPrevios = memoriaService.listarTurnosDeConversacion(conversacionId, zonaHoraria);
            publicarTurnosEnModelo(model, turnosPrevios, null, conversacionId);
            model.addAttribute("avisoConcurrencia", ExcepcionTurnoEnCurso.MENSAJE_OPERADOR);
            model.addAttribute("formulario", new FormularioConsulta(consulta, modalidad.codigo()));
            return "home";
        }

        try {
            var sesionActiva = memoriaService.asegurarConversacionConIdReservado(conversacionId, operador, clienteId);
            session.setAttribute(CONVERSACION_SESION, sesionActiva.id());
            memoriaService.asignarTituloSiFalta(sesionActiva.id(), consultaLimpia);

            RespuestaCopiloto respuesta = copilotoService.responder(
                    consultaLimpia, modalidad, clienteId, sesionActiva.id());
            VistaTurno vistaActual = VistaTurno.desde(respuesta, zonaHoraria);
            List<VistaTurno> turnos = memoriaService.listarTurnosDeConversacion(sesionActiva.id(), zonaHoraria);
            publicarTurnosEnModelo(model, turnos.isEmpty() ? List.of(vistaActual) : turnos, vistaActual, sesionActiva.id());

            String textoEnCaja = respuesta.estado() == EstadoRespuestaCopiloto.FALLO_MODELO
                    ? consulta
                    : "";
            model.addAttribute("formulario", new FormularioConsulta(textoEnCaja, modalidad.codigo()));
        } catch (RuntimeException ex) {
            log.error("Fallo al ejecutar la búsqueda de conocimiento (modalidad={}): {}",
                    modalidad.codigo(), ex.getMessage());
            List<VistaTurno> turnosPrevios = memoriaService.listarTurnosDeConversacion(conversacionId, zonaHoraria);
            publicarTurnosEnModelo(model, turnosPrevios, null, conversacionId);
            model.addAttribute("formulario", new FormularioConsulta(consulta, modalidad.codigo()));
            model.addAttribute("errorSistema", ERROR_BUSQUEDA_NO_DISPONIBLE);
        } finally {
            controlConcurrencia.liberar(conversacionId);
        }

        return "home";
    }

    private void ejecutarTurnoSinMemoria(
            String consultaOriginal,
            String consultaLimpia,
            TipoBusqueda modalidad,
            @Nullable Long clienteId,
            Model model
    ) {
        try {
            RespuestaCopiloto respuesta = clienteId == null
                    ? copilotoService.responder(consultaLimpia, modalidad)
                    : copilotoService.responder(consultaLimpia, modalidad, clienteId);
            VistaTurno vista = VistaTurno.desde(respuesta, zonaHoraria);
            publicarTurnosEnModelo(model, List.of(vista), vista, null);

            String textoEnCaja = respuesta.estado() == EstadoRespuestaCopiloto.FALLO_MODELO
                    ? consultaOriginal
                    : "";
            model.addAttribute("formulario", new FormularioConsulta(textoEnCaja, modalidad.codigo()));
        } catch (RuntimeException ex) {
            log.error("Fallo al ejecutar la búsqueda de conocimiento (modalidad={}): {}",
                    modalidad.codigo(), ex.getMessage());
            publicarTurnosEnModelo(model, List.of(), null, null);
            model.addAttribute("formulario", new FormularioConsulta(consultaOriginal, modalidad.codigo()));
            model.addAttribute("errorSistema", ERROR_BUSQUEDA_NO_DISPONIBLE);
        }
    }

    private void sincronizarConversacionSolicitada(@Nullable String conversacionIdParam, HttpSession session) {
        if (memoriaService == null || conversacionIdParam == null || conversacionIdParam.isBlank()) {
            return;
        }
        String operador = resolverOperadorActual();
        memoriaService.obtenerConversacionPropiaPorId(conversacionIdParam, operador).ifPresent(sesion -> {
            Long clienteConversacion = ConversacionMemoriaService.extraerClienteId(sesion);
            if (clienteConversacion == null) {
                session.removeAttribute(ClienteController.CLIENTE_SESION);
                session.setAttribute(CONVERSACION_SESION, sesion.id());
            } else if (clienteService.revalidar(clienteConversacion).isPresent()) {
                session.setAttribute(ClienteController.CLIENTE_SESION, clienteConversacion);
                session.setAttribute(CONVERSACION_SESION, sesion.id());
            }
        });
    }

    private void cargarTurnosConversacionActiva(Model model, HttpSession session, @Nullable Long clienteId) {
        if (memoriaService == null) {
            publicarTurnosEnModelo(model, List.of(), null, null);
            return;
        }
        String conversacionId = session.getAttribute(CONVERSACION_SESION) instanceof String id ? id : null;
        if (conversacionId == null || conversacionId.isBlank()) {
            publicarTurnosEnModelo(model, List.of(), null, null);
            return;
        }
        String operador = resolverOperadorActual();
        Optional<?> sesionVigente = memoriaService.obtenerConversacionVigentePropia(conversacionId, operador, clienteId);
        if (sesionVigente.isEmpty()) {
            session.removeAttribute(CONVERSACION_SESION);
            publicarTurnosEnModelo(model, List.of(), null, null);
            return;
        }
        List<VistaTurno> turnos = memoriaService.listarTurnosDeConversacion(conversacionId, zonaHoraria);
        publicarTurnosEnModelo(model, turnos, null, conversacionId);
    }

    private String resolverOReservarConversacion(HttpSession session, String operador, @Nullable Long clienteId) {
        assert memoriaService != null && controlConcurrencia != null;
        Object mutex = WebUtils.getSessionMutex(session);
        synchronized (mutex) {
            String actual = session.getAttribute(CONVERSACION_SESION) instanceof String id ? id : null;
            if (actual != null && !actual.isBlank()) {
                if (controlConcurrencia.estaEnCurso(actual)
                        || memoriaService.obtenerConversacionVigentePropia(actual, operador, clienteId).isPresent()) {
                    return actual;
                }
            }
            String nueva = UUID.randomUUID().toString();
            session.setAttribute(CONVERSACION_SESION, nueva);
            return nueva;
        }
    }

    private static void publicarTurnosEnModelo(
            Model model,
            List<VistaTurno> turnos,
            @Nullable VistaTurno vistaActual,
            @Nullable String conversacionActivaId
    ) {
        model.addAttribute("turnos", turnos);
        model.addAttribute("vista", vistaActual);
        model.addAttribute("ultimoTurno", turnos.isEmpty() ? vistaActual : turnos.getLast());
        model.addAttribute("conversacionActivaId", conversacionActivaId);
    }

    private String resolverOperadorActual() {
        if (operadorAutenticadoService != null) {
            Optional<String> username = operadorAutenticadoService.obtenerUsernameActual();
            if (username.isPresent()) {
                return username.get();
            }
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return OperadorAutenticadoService.extraerVistaDeAutenticacion(auth)
                .map(v -> v.username())
                .orElseThrow(() -> new IllegalStateException("No existe un operador autenticado en la sesión."));
    }

    private @Nullable Long prepararCliente(Model model, HttpSession session) {
        Object atributo = session.getAttribute(ClienteController.CLIENTE_SESION);
        if (!(atributo instanceof Long clienteId)) {
            model.addAttribute("clienteSeleccionado", null);
            return null;
        }
        return clienteService.revalidar(clienteId).map(cliente -> {
            model.addAttribute("clienteSeleccionado", cliente);
            return cliente.clienteId();
        }).orElseGet(() -> {
            session.removeAttribute(ClienteController.CLIENTE_SESION);
            session.removeAttribute(CONVERSACION_SESION);
            model.addAttribute("clienteSeleccionado", null);
            return null;
        });
    }

    private void prepararCatalogos(Model model) {
        model.addAttribute("presentador", presentadorEstados);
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
