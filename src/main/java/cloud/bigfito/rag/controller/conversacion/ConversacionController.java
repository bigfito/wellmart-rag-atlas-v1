package cloud.bigfito.rag.controller.conversacion;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import cloud.bigfito.rag.controller.cliente.ClienteController;
import cloud.bigfito.rag.controller.memoriacliente.PropuestaMemoriaController;
import cloud.bigfito.rag.controller.fuentes.FuentesController;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.cliente.ClientePerfil;
import cloud.bigfito.rag.model.cliente.ExcepcionDatosCliente;
import cloud.bigfito.rag.model.conversacion.FormularioConsulta;
import cloud.bigfito.rag.model.conversacion.VistaTurno;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings;
import cloud.bigfito.rag.model.copiloto.EstadoRespuestaCopiloto;
import cloud.bigfito.rag.model.copiloto.RespuestaCopiloto;
import cloud.bigfito.rag.model.memoria.ExcepcionTurnoEnCurso;
import cloud.bigfito.rag.model.memoriacliente.CierrePendiente;
import cloud.bigfito.rag.model.memoriacliente.ExcepcionMemoriaCliente;
import cloud.bigfito.rag.model.memoriacliente.VistaCierreConversacion;
import cloud.bigfito.rag.model.memoriacliente.VistaPanelMemorias;
import cloud.bigfito.rag.service.acceso.OperadorAutenticadoService;
import cloud.bigfito.rag.service.cliente.ClienteService;
import cloud.bigfito.rag.service.copiloto.CopilotoService;
import cloud.bigfito.rag.service.memoria.ControlConcurrenciaConversacion;
import cloud.bigfito.rag.service.memoria.ConversacionMemoriaService;
import cloud.bigfito.rag.service.historial.HistorialService;
import cloud.bigfito.rag.service.memoriacliente.CierreConversacionService;
import cloud.bigfito.rag.service.memoriacliente.MemoriaClienteService;
import cloud.bigfito.rag.service.pedido.PresentadorEstados;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.mongodb.MongoException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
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
            + "Tu consulta se conservó; inténtalo de nuevo.";

    static final String AVISO_CLIENTE =
            "No pudimos consultar los datos del cliente en este momento. La selección se conserva.";

    static final String ERROR_CONVERSACION_NO_DISPONIBLE =
            "No pudimos consultar la conversación en este momento. Inténtalo de nuevo.";

    static final String ERROR_TERMINAR =
            "No pudimos terminar la conversación en este momento. Inténtalo de nuevo.";

    private static final Logger log = LoggerFactory.getLogger(ConversacionController.class);
    static final String ERROR_CIERRE = "cierreError";
    static final String REINTENTAR_CIERRE = "cierreReintentar";

    private final CopilotoService copilotoService;
    private final ClienteService clienteService;
    private final PresentadorEstados presentadorEstados;
    private final ZoneId zonaHoraria;
    private final @Nullable ConversacionMemoriaService memoriaService;
    private final @Nullable ControlConcurrenciaConversacion controlConcurrencia;
    private final @Nullable OperadorAutenticadoService operadorAutenticadoService;
    private final @Nullable MemoriaClienteService memoriaClienteService;
    private final @Nullable CierreConversacionService cierreService;
    private final @Nullable HistorialService historialService;

    @Autowired
    public ConversacionController(
            CopilotoService copilotoService,
            ClienteService clienteService,
            PresentadorEstados presentadorEstados,
            ZoneId zonaHoraria,
            ObjectProvider<ConversacionMemoriaService> memoriaServiceProvider,
            ObjectProvider<ControlConcurrenciaConversacion> controlConcurrenciaProvider,
            ObjectProvider<OperadorAutenticadoService> operadorAutenticadoProvider,
            ObjectProvider<MemoriaClienteService> memoriaClienteProvider,
            ObjectProvider<CierreConversacionService> cierreProvider,
            ObjectProvider<HistorialService> historialProvider
    ) {
        this(copilotoService, clienteService, presentadorEstados, zonaHoraria,
                memoriaServiceProvider.getIfAvailable(), controlConcurrenciaProvider.getIfAvailable(),
                operadorAutenticadoProvider.getIfAvailable(), memoriaClienteProvider.getIfAvailable(),
                cierreProvider.getIfAvailable(), historialProvider.getIfAvailable());
    }

    /** Controlador sin memoria del cliente (pruebas de las olas anteriores). */
    public ConversacionController(
            CopilotoService copilotoService,
            ClienteService clienteService,
            PresentadorEstados presentadorEstados,
            ZoneId zonaHoraria,
            ObjectProvider<ConversacionMemoriaService> memoriaServiceProvider,
            ObjectProvider<ControlConcurrenciaConversacion> controlConcurrenciaProvider,
            ObjectProvider<OperadorAutenticadoService> operadorAutenticadoProvider
    ) {
        this(copilotoService, clienteService, presentadorEstados, zonaHoraria,
                memoriaServiceProvider.getIfAvailable(), controlConcurrenciaProvider.getIfAvailable(),
                operadorAutenticadoProvider.getIfAvailable(), null, null, null);
    }

    private ConversacionController(
            CopilotoService copilotoService,
            ClienteService clienteService,
            PresentadorEstados presentadorEstados,
            ZoneId zonaHoraria,
            @Nullable ConversacionMemoriaService memoriaService,
            @Nullable ControlConcurrenciaConversacion controlConcurrencia,
            @Nullable OperadorAutenticadoService operadorAutenticadoService,
            @Nullable MemoriaClienteService memoriaClienteService,
            @Nullable CierreConversacionService cierreService,
            @Nullable HistorialService historialService
    ) {
        this.copilotoService = copilotoService;
        this.clienteService = clienteService;
        this.presentadorEstados = presentadorEstados;
        this.zonaHoraria = zonaHoraria;
        this.memoriaService = memoriaService;
        this.controlConcurrencia = controlConcurrencia;
        this.operadorAutenticadoService = operadorAutenticadoService;
        this.memoriaClienteService = memoriaClienteService;
        this.cierreService = cierreService;
        this.historialService = historialService;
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
        this.memoriaClienteService = null;
        this.cierreService = null;
        this.historialService = null;
    }

    @GetMapping("/")
    public String raiz() {
        return "redirect:/home";
    }

    @GetMapping("/home")
    public String mostrarPantallaPrincipal(
            @RequestParam(name = "conversacionId", required = false) String conversacionIdParam,
            @RequestParam(name = "cierre", required = false) String cierre,
            Model model,
            HttpSession session
    ) {
        prepararCatalogos(model);
        if (ERROR_TERMINAR.equals(model.getAttribute("errorSistema"))) {
            prepararCliente(model, session);
            String id = session.getAttribute(CONVERSACION_SESION) instanceof String valor ? valor : null;
            publicarTurnosEnModelo(model, leerTurnosSiSePuede(id), null, id);
            model.addAttribute("formulario", FormularioConsulta.vacio());
            return "home";
        }
        sincronizarConversacionSolicitada(conversacionIdParam, session);
        Long clienteId = prepararCliente(model, session);
        cargarTurnosConversacionActiva(model, session, clienteId);
        model.addAttribute("formulario", FormularioConsulta.vacio());
        prepararDialogoDeCierre(cierre != null, model, session);
        return "home";
    }

    /**
     * «Terminar conversación» (RF-04). Con cliente, el copiloto redacta el resumen de los turnos
     * verificados y queda pendiente en la sesión; en una consulta general solo se confirma, sin
     * llamar al modelo. Mientras un turno está en curso responde 409, con el mismo control.
     */
    @PostMapping("/home/terminar")
    public String terminarConversacion(
            Model model,
            HttpSession session,
            HttpServletResponse response,
            RedirectAttributes redireccion
    ) {
        if (memoriaService == null || controlConcurrencia == null || cierreService == null) {
            return "redirect:/home";
        }
        session.removeAttribute(CierrePendiente.ATRIBUTO_SESION);
        String conversacionId = conversacionDeSesion(session);
        if (conversacionId == null) {
            redireccion.addFlashAttribute(PropuestaMemoriaController.ERROR_MEMORIA,
                    ExcepcionMemoriaCliente.Codigo.SIN_TURNOS.mensajeOperador());
            return "redirect:/home";
        }
        if (!controlConcurrencia.intentarAdquirir(conversacionId)) {
            return responderTurnoEnCurso(conversacionId, model, session, response);
        }
        try {
            Long clienteId = clienteDeSesion(session);
            CierrePendiente pendiente = cierreService.preparar(conversacionId, resolverOperadorActual(), clienteId);
            session.setAttribute(CierrePendiente.ATRIBUTO_SESION, pendiente);
        } catch (ExcepcionMemoriaCliente ex) {
            log.warn("No se pudo preparar el cierre de la conversación ({}): {}", ex.codigo(), ex.getMessage());
            if (ex.codigo() == ExcepcionMemoriaCliente.Codigo.SIN_TURNOS
                    || ex.codigo() == ExcepcionMemoriaCliente.Codigo.CONVERSACION_NO_VIGENTE) {
                redireccion.addFlashAttribute(PropuestaMemoriaController.ERROR_MEMORIA, ex.mensajeOperador());
                return "redirect:/home";
            }
            redireccion.addFlashAttribute(ERROR_CIERRE, ex.mensajeOperador());
            redireccion.addFlashAttribute(REINTENTAR_CIERRE, permiteReintentarResumen(ex.codigo()));
        } catch (DataAccessException | MongoException ex) {
            log.error("No se pudo terminar la conversación: {}", ex.getClass().getSimpleName());
            redireccion.addFlashAttribute("errorSistema", ERROR_TERMINAR);
            return "redirect:/home";
        } finally {
            controlConcurrencia.liberar(conversacionId);
        }
        return "redirect:/home?cierre=1";
    }

    /** Guarda el resumen pendiente con la aprobación del operador y termina la conversación. */
    @PostMapping("/home/terminar/guardar")
    public String guardarResumenYTerminar(
            Model model,
            HttpSession session,
            HttpServletResponse response,
            RedirectAttributes redireccion
    ) {
        if (memoriaService == null || controlConcurrencia == null || cierreService == null) {
            return "redirect:/home";
        }
        String conversacionId = conversacionDeSesion(session);
        if (conversacionId != null && !controlConcurrencia.intentarAdquirir(conversacionId)) {
            return responderTurnoEnCurso(conversacionId, model, session, response);
        }
        try {
            CierrePendiente pendiente = session.getAttribute(CierrePendiente.ATRIBUTO_SESION) instanceof CierrePendiente p ? p : null;
            cierreService.guardarResumen(pendiente, conversacionId, resolverOperadorActual(), clienteDeSesion(session));
            terminarEnSesion(session);
            redireccion.addFlashAttribute(PropuestaMemoriaController.AVISO_MEMORIA,
                    "Resumen guardado en la memoria del cliente. La conversación terminó: la siguiente consulta empieza una nueva.");
            return "redirect:/home";
        } catch (ExcepcionMemoriaCliente ex) {
            log.warn("No se guardó el resumen de la conversación ({}): {}", ex.codigo(), ex.getMessage());
            redireccion.addFlashAttribute(PropuestaMemoriaController.ERROR_MEMORIA, ex.mensajeOperador());
            if (ex.codigo() == ExcepcionMemoriaCliente.Codigo.VECTOR_NO_DISPONIBLE) {
                return "redirect:/home?cierre=1";
            }
            session.removeAttribute(CierrePendiente.ATRIBUTO_SESION);
            return "redirect:/home";
        } catch (DataAccessException | MongoException ex) {
            log.error("No se pudo guardar el resumen de la conversación: {}", ex.getClass().getSimpleName());
            redireccion.addFlashAttribute("errorSistema", ERROR_TERMINAR);
            return "redirect:/home";
        } finally {
            if (conversacionId != null) {
                controlConcurrencia.liberar(conversacionId);
            }
        }
    }

    /** Termina la conversación sin guardar nada en la memoria del cliente. */
    @PostMapping("/home/terminar/sin-guardar")
    public String terminarSinGuardar(
            Model model,
            HttpSession session,
            HttpServletResponse response,
            RedirectAttributes redireccion
    ) {
        String conversacionId = conversacionDeSesion(session);
        if (conversacionId != null && controlConcurrencia != null && !controlConcurrencia.intentarAdquirir(conversacionId)) {
            return responderTurnoEnCurso(conversacionId, model, session, response);
        }
        try {
            terminarEnSesion(session);
            log.info("Conversación terminada por el operador sin guardar resumen.");
            redireccion.addFlashAttribute(PropuestaMemoriaController.AVISO_MEMORIA,
                    "Conversación terminada. No se guardó ningún resumen; la siguiente consulta empieza una nueva.");
        } finally {
            if (conversacionId != null && controlConcurrencia != null) {
                controlConcurrencia.liberar(conversacionId);
            }
        }
        return "redirect:/home";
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
        // Un turno nuevo invalida cualquier resumen pendiente de «Terminar conversación» (RF-04).
        session.removeAttribute(CierrePendiente.ATRIBUTO_SESION);
        if (memoriaService == null || controlConcurrencia == null) {
            ejecutarTurnoSinMemoria(consulta, consultaLimpia, modalidad, clienteId, model);
            return "home";
        }

        String operador = resolverOperadorActual();
        String conversacionId;
        try {
            conversacionId = resolverOReservarConversacion(session, operador, clienteId);
        } catch (DataAccessException | MongoException ex) {
            publicarFalloDeConocimiento(model, consulta, modalidad, null, ex);
            return "home";
        }

        if (!controlConcurrencia.intentarAdquirir(conversacionId)) {
            log.info("Turno concurrente rechazado con 409 sobre la conversación activa {}", conversacionId);
            response.setStatus(HttpStatus.CONFLICT.value());
            List<VistaTurno> turnosPrevios = memoriaService.listarTurnosDeConversacion(conversacionId, zonaHoraria);
            publicarTurnosEnModelo(model, turnosPrevios, null, conversacionId);
            publicarRastroGuardado(model, conversacionId, turnosPrevios.size());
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
            if (!turnos.isEmpty()) {
                publicarRastroGuardado(model, sesionActiva.id(), turnos.size());
            }

            String textoEnCaja = respuesta.estado() == EstadoRespuestaCopiloto.FALLO_MODELO
                    ? consulta
                    : "";
            model.addAttribute("formulario", new FormularioConsulta(textoEnCaja, modalidad.codigo()));
        } catch (RuntimeException ex) {
            publicarFalloDeConocimiento(model, consulta, modalidad, conversacionId, ex);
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
            publicarFalloDeConocimiento(model, consultaOriginal, modalidad, null, ex);
        }
    }

    private void sincronizarConversacionSolicitada(@Nullable String conversacionIdParam, HttpSession session) {
        if (memoriaService == null || conversacionIdParam == null || conversacionIdParam.isBlank()) {
            return;
        }
        String operador = resolverOperadorActual();
        try {
            memoriaService.obtenerConversacionPropiaPorId(conversacionIdParam, operador).ifPresent(sesion -> {
                Long clienteConversacion = ConversacionMemoriaService.extraerClienteId(sesion);
                if (clienteConversacion == null) {
                    session.removeAttribute(ClienteController.CLIENTE_SESION);
                    session.setAttribute(CONVERSACION_SESION, sesion.id());
                } else if (clienteConfirmado(clienteConversacion)) {
                    session.setAttribute(ClienteController.CLIENTE_SESION, clienteConversacion);
                    session.setAttribute(CONVERSACION_SESION, sesion.id());
                }
            });
        } catch (DataAccessException | MongoException ex) {
            log.error("No se pudo sincronizar la conversación solicitada: {}", ex.getClass().getSimpleName());
        }
    }

    /** Verdadero si el cliente existe. Si la base no responde, no cambia la sesión. */
    private boolean clienteConfirmado(long clienteId) {
        try {
            return clienteService.revalidar(clienteId).isPresent();
        } catch (ExcepcionDatosCliente ex) {
            return false;
        }
    }

    /** Una sola lectura. Si MongoDB no responde, la lista queda vacía y la pantalla sigue. */
    private List<VistaTurno> leerTurnosSiSePuede(@Nullable String conversacionId) {
        if (memoriaService == null || conversacionId == null || conversacionId.isBlank()) {
            return List.of();
        }
        try {
            return memoriaService.listarTurnosDeConversacion(conversacionId, zonaHoraria);
        } catch (DataAccessException | MongoException ex) {
            log.warn("No se pudieron leer los turnos tras fallar el cierre: {}", ex.getClass().getSimpleName());
            return List.of();
        }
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
        try {
            Optional<?> sesionVigente = memoriaService.obtenerConversacionVigentePropia(
                    conversacionId, operador, clienteId);
            if (sesionVigente.isEmpty()) {
                session.removeAttribute(CONVERSACION_SESION);
                publicarTurnosEnModelo(model, List.of(), null, null);
                return;
            }
            List<VistaTurno> turnos = memoriaService.listarTurnosDeConversacion(conversacionId, zonaHoraria);
            publicarTurnosEnModelo(model, turnos, null, conversacionId);
            publicarRastroGuardado(model, conversacionId, turnos.size());
        } catch (DataAccessException | MongoException ex) {
            log.error("No se pudieron leer los turnos de la conversación activa: {}", ex.getClass().getSimpleName());
            publicarTurnosEnModelo(model, List.of(), null, conversacionId);
            model.addAttribute("errorSistema", ERROR_CONVERSACION_NO_DISPONIBLE);
        }
    }

    private void publicarFalloDeConocimiento(
            Model model,
            String consulta,
            TipoBusqueda modalidad,
            @Nullable String conversacionId,
            RuntimeException ex
    ) {
        List<VistaTurno> turnos = List.of();
        ExcepcionEmbeddings vectores = embeddingsDe(ex);
        if (vectores != null && conversacionId != null && !conversacionId.isBlank() && memoriaService != null) {
            try {
                turnos = memoriaService.listarTurnosDeConversacion(conversacionId, zonaHoraria);
            } catch (RuntimeException lectura) {
                log.warn("No se pudieron leer los turnos tras el fallo de vectores: {}",
                        lectura.getClass().getSimpleName());
            }
        }
        publicarTurnosEnModelo(model, turnos, null, conversacionId);
        model.addAttribute("formulario", new FormularioConsulta(consulta, modalidad.codigo()));
        if (vectores != null) {
            publicarRastroGuardado(model, conversacionId, turnos.size());
            log.warn("No se pudieron usar vectores (tipo={}, codigo={}).", modalidad.codigo(), vectores.codigo());
            model.addAttribute("avisoVectores", FuentesController.AVISO_VECTORES);
            return;
        }
        log.error("Fallo al ejecutar la búsqueda de conocimiento (modalidad={}): {}",
                modalidad.codigo(), ex.getClass().getSimpleName());
        model.addAttribute("errorSistema", ERROR_BUSQUEDA_NO_DISPONIBLE);
    }

    private static @Nullable ExcepcionEmbeddings embeddingsDe(Throwable ex) {
        for (Throwable actual = ex; actual != null; actual = actual.getCause()) {
            if (actual instanceof ExcepcionEmbeddings vectores) {
                return vectores;
            }
        }
        return null;
    }

    private void publicarRastroGuardado(Model model, @Nullable String conversacionId, int cantidadTurnos) {
        if (historialService == null || conversacionId == null || conversacionId.isBlank() || cantidadTurnos <= 0) {
            return;
        }
        try {
            model.addAttribute("rastros", historialService.rastros(conversacionId, cantidadTurnos));
            model.addAttribute("zonaHoraria", zonaHoraria);
        } catch (RuntimeException ex) {
            log.warn("No se pudo leer el rastro de la conversación activa ({}).", ex.getClass().getSimpleName());
        }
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
            model.addAttribute("memoriasCliente", VistaPanelMemorias.sinCliente());
            return null;
        }
        try {
            Optional<ClientePerfil> revalidado = clienteService.revalidar(clienteId);
            if (revalidado.isEmpty()) {
                session.removeAttribute(ClienteController.CLIENTE_SESION);
                session.removeAttribute(CONVERSACION_SESION);
                model.addAttribute("clienteSeleccionado", null);
                model.addAttribute("memoriasCliente", VistaPanelMemorias.sinCliente());
                return null;
            }
            model.addAttribute("clienteSeleccionado", revalidado.get());
            model.addAttribute("memoriasCliente", panelDeMemorias(revalidado.get().clienteId()));
            return revalidado.get().clienteId();
        } catch (ExcepcionDatosCliente ex) {
            model.addAttribute("avisoCliente", AVISO_CLIENTE);
            model.addAttribute("memoriasCliente", panelDeMemorias(clienteId));
            return clienteId;
        }
    }

    /** Memorias vigentes del cliente para el fragmento «memorias-cliente», solo lectura (RF-04). */
    private VistaPanelMemorias panelDeMemorias(@Nullable Long clienteId) {
        if (clienteId == null || memoriaClienteService == null) {
            return VistaPanelMemorias.sinCliente();
        }
        try {
            return VistaPanelMemorias.de(memoriaClienteService.listarParaPantalla(clienteId, zonaHoraria));
        } catch (RuntimeException ex) {
            log.warn("No se pudieron listar las memorias del cliente: {}", ex.getMessage());
            return VistaPanelMemorias.fallido();
        }
    }

    /**
     * Solo se ofrece reintentar cuando falló la redacción del modelo; si el filtro descartó el
     * resumen por privacidad o no hay turnos verificados, el operador termina sin guardar o sigue
     * conversando.
     */
    static boolean permiteReintentarResumen(ExcepcionMemoriaCliente.Codigo codigo) {
        return codigo == ExcepcionMemoriaCliente.Codigo.RESUMEN_NO_DISPONIBLE;
    }

    private void prepararDialogoDeCierre(boolean solicitado, Model model, HttpSession session) {
        Object error = model.getAttribute(ERROR_CIERRE);
        if (error instanceof String mensaje) {
            boolean reintentar = Boolean.TRUE.equals(model.getAttribute(REINTENTAR_CIERRE));
            model.addAttribute("cierre", VistaCierreConversacion.conError(mensaje, reintentar));
            return;
        }
        if (!solicitado || memoriaService == null) {
            return;
        }
        String conversacionId = conversacionDeSesion(session);
        if (!(session.getAttribute(CierrePendiente.ATRIBUTO_SESION) instanceof CierrePendiente pendiente)
                || !pendiente.conversacionId().equals(conversacionId)) {
            return;
        }
        try {
            if (pendiente.versionEventos() == memoriaService.versionDeEventos(conversacionId)) {
                model.addAttribute("cierre", VistaCierreConversacion.desde(pendiente));
            }
        } catch (DataAccessException | MongoException ex) {
            log.error("No se pudo abrir el cierre de la conversación: {}", ex.getClass().getSimpleName());
            model.addAttribute("errorSistema", ERROR_BUSQUEDA_NO_DISPONIBLE);
        }
    }

    private String responderTurnoEnCurso(String conversacionId, Model model, HttpSession session, HttpServletResponse response) {
        log.info("Terminar conversación rechazado con 409: hay un turno en curso en {}", conversacionId);
        response.setStatus(HttpStatus.CONFLICT.value());
        prepararCatalogos(model);
        Long clienteId = prepararCliente(model, session);
        cargarTurnosConversacionActiva(model, session, clienteId);
        model.addAttribute("avisoConcurrencia", ExcepcionTurnoEnCurso.MENSAJE_OPERADOR);
        model.addAttribute("formulario", FormularioConsulta.vacio());
        return "home";
    }

    /** La conversación termina: la siguiente consulta crea otra. El cliente sigue identificado. */
    private static void terminarEnSesion(HttpSession session) {
        session.removeAttribute(CierrePendiente.ATRIBUTO_SESION);
        session.removeAttribute(CONVERSACION_SESION);
    }

    private static @Nullable String conversacionDeSesion(HttpSession session) {
        return session.getAttribute(CONVERSACION_SESION) instanceof String id && !id.isBlank() ? id : null;
    }

    private @Nullable Long clienteDeSesion(HttpSession session) {
        if (!(session.getAttribute(ClienteController.CLIENTE_SESION) instanceof Long clienteId)) {
            return null;
        }
        try {
            return clienteService.revalidar(clienteId).map(c -> c.clienteId()).orElse(null);
        } catch (ExcepcionDatosCliente ex) {
            return clienteId;
        }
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
