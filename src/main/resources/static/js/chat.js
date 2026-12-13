/* RF-51: mejora progresiva del POST clásico. No abre SSE ni simula actividad. */
(function () {
  "use strict";

  var panel = document.getElementById("chat-panel");
  var formulario = document.getElementById("query-form");
  var texto = document.getElementById("customer-query");
  var boton = document.getElementById("send-submit");
  if (!panel || !formulario || !texto || !boton) { return; }
  var historial = document.getElementById("chat-historial");
  var lista = document.getElementById("thread-list");
  var nuevoAviso = document.getElementById("chat-nuevo");
  var ocupado = false;
  var solicitud = 0;
  var controlador = null;
  var estadoHttp = 0;
  var huellaEnvio = null;

  function estaAbajo() {
    return historial.scrollHeight - historial.scrollTop - historial.clientHeight < 100;
  }
  function irAbajo() {
    historial.scrollTop = historial.scrollHeight;
    nuevoAviso.hidden = true;
  }
  function dimensionar() {
    texto.style.height = "auto";
    texto.style.height = Math.min(texto.scrollHeight, 128) + "px";
  }
  function firma(origen) {
    var contexto = origen || panel;
    return (contexto.dataset.conversacionId || "") + "|" + (contexto.dataset.clienteId || "");
  }
  function nuevoEnvioId() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") { return window.crypto.randomUUID(); }
    return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, function (letra) {
      var aleatorio = Math.random() * 16 | 0;
      return (letra === "x" ? aleatorio : (aleatorio & 3 | 8)).toString(16);
    });
  }
  function crear(nombre, clase, contenido) {
    var nodo = document.createElement(nombre);
    if (clase) { nodo.className = clase; }
    if (contenido) { nodo.textContent = contenido; }
    return nodo;
  }
  function avatar(operador) {
    var nodo = crear("span", "chat-avatar " + (operador ? "chat-avatar-operador" : "chat-avatar-agente"),
      operador ? "ML" : "");
    nodo.setAttribute("aria-hidden", "true");
    if (!operador) { nodo.dataset.icon = "sparkles"; }
    return nodo;
  }
  function quitarPendientes() {
    lista.querySelectorAll("[data-envio-pendiente], [data-espera-turno]").forEach(function (nodo) {
      nodo.remove();
    });
    var vacio = document.getElementById("thread-empty");
    if (vacio && !lista.querySelector(".thread-item-operator, .thread-item-copilot")) {
      vacio.hidden = false;
    }
  }
  function mostrarOperador(consulta, id) {
    var li = crear("li", "thread-item thread-item-operator chat-mensaje chat-mensaje-operador");
    li.dataset.envioPendiente = String(id);
    var burbuja = crear("article", "msg-operator chat-burbuja");
    var cabecera = crear("div", "msg-operator-head");
    cabecera.appendChild(crear("strong", "chat-autor", "Tú"));
    var ahora = new Date();
    var hora = crear("time", "", ahora.toLocaleTimeString("es-MX", { hour: "2-digit", minute: "2-digit" }));
    hora.dateTime = ahora.toISOString();
    cabecera.appendChild(hora);
    burbuja.appendChild(cabecera);
    burbuja.appendChild(crear("p", "", consulta));
    li.append(burbuja, avatar(true));
    lista.appendChild(li);
    var vacio = document.getElementById("thread-empty");
    if (vacio) { vacio.hidden = true; }
  }
  function mostrarEspera(id) {
    var li = crear("li", "chat-mensaje chat-mensaje-agente chat-espera");
    li.dataset.esperaTurno = String(id);
    li.setAttribute("role", "status");
    var burbuja = crear("div", "agent-message chat-burbuja");
    burbuja.appendChild(crear("strong", "chat-autor", "Copiloto ROC"));
    var puntos = crear("span", "chat-espera-puntos");
    puntos.setAttribute("aria-label", "El agente está respondiendo");
    puntos.append(crear("i"), crear("i"), crear("i"));
    burbuja.appendChild(puntos);
    li.append(avatar(false), burbuja);
    lista.appendChild(li);
  }
  function fijarOcupado(valor) {
    ocupado = valor;
    var activo = Boolean(panel.dataset.conversacionId);
    boton.disabled = valor || !activo;
    texto.disabled = valor || !activo;
    boton.setAttribute("aria-busy", String(valor));
    var desconectar = document.getElementById("desconectar");
    if (desconectar) { desconectar.disabled = valor || !activo; }
    var estado = document.getElementById("thread-status");
    if (estado && valor) { estado.textContent = "El agente está respondiendo…"; }
    else if (estado && estado.textContent === "El agente está respondiendo…") {
      estado.textContent = "Listo para consultar";
    }
  }
  function actualizarFuentes(documento) {
    var actual = document.getElementById("retrieved-sources");
    var nuevo = documento.getElementById("retrieved-sources");
    if (actual && nuevo) { actual.replaceWith(nuevo); }
    else if (actual) { actual.remove(); }
    else if (nuevo) {
      var lateral = document.getElementById("context-panel");
      if (lateral) { lateral.after(nuevo); }
    }
  }
  function actualizarAvisoContexto(documento) {
    var avisoNuevoContexto = documento.getElementById("conexion-error");
    var avisoContexto = document.getElementById("conexion-error");
    if (avisoContexto && avisoNuevoContexto) { avisoContexto.replaceWith(avisoNuevoContexto); }
    else if (avisoContexto) { avisoContexto.remove(); }
    else if (avisoNuevoContexto) { panel.insertBefore(avisoNuevoContexto, historial); }
  }
  function quitarAvisoRed() {
    var anterior = document.getElementById("chat-error-red");
    if (anterior) { anterior.remove(); }
  }
  function quitarAvisosServicioObsoletos() {
    ["thread-vector-alert", "thread-concurrency-alert", "thread-system-error"].forEach(function (id) {
      var aviso = document.getElementById(id);
      if (aviso) { aviso.remove(); }
    });
  }
  function mostrarErrorGeneral(error) {
    panel.insertBefore(error, formulario);
  }
  function aplicarRespuesta(documento, firmaInicial) {
    var nuevoHistorial = documento.getElementById("chat-historial");
    var nuevoPanel = documento.getElementById("chat-panel");
    if (!nuevoHistorial || !nuevoPanel) { throw new Error("Respuesta HTML incompleta"); }
    if (estadoHttp === 409 && firma(nuevoPanel) !== firmaInicial) {
      quitarPendientes();
      quitarAvisoRed();
      actualizarAvisoContexto(documento);
      nuevoAviso.hidden = true;
      return;
    }
    if (firma(nuevoPanel) !== firmaInicial) { throw new Error("Identidad de conversación distinta"); }
    var errorGeneral = nuevoHistorial.querySelector("#thread-system-error");
    if (estadoHttp === 200 && errorGeneral
        && nuevoHistorial.querySelectorAll("[data-turno-numero]").length === 0) {
      quitarPendientes();
      quitarAvisoRed();
      quitarAvisosServicioObsoletos();
      mostrarErrorGeneral(errorGeneral);
      nuevoAviso.hidden = true;
      return;
    }
    quitarAvisosServicioObsoletos();
    var respuestasPrevias = historial.querySelectorAll("[data-turno-respuesta]").length;
    var nuevaSatisfactoria = estadoHttp === 200
      && nuevoHistorial.querySelectorAll("[data-turno-respuesta]").length > respuestasPrevias
      && nuevoHistorial.querySelector("#thread-system-error, #thread-vector-alert") === null;
    var seguir = estaAbajo();
    var posicion = historial.scrollTop;
    historial.replaceWith(nuevoHistorial);
    historial = nuevoHistorial;
    lista = historial.querySelector("#thread-list");
    if (estadoHttp === 200 && errorGeneral) { mostrarErrorGeneral(errorGeneral); }
    panel.dataset.conversacionId = nuevoPanel.dataset.conversacionId || "";
    panel.dataset.clienteId = nuevoPanel.dataset.clienteId || "";
    actualizarFuentes(documento);

    var nuevaConexion = documento.getElementById("conexion-agente");
    var conexion = document.getElementById("conexion-agente");
    if (conexion && nuevaConexion) {
      conexion.dataset.conexion = nuevaConexion.dataset.conexion;
      var nuevoEstado = documento.getElementById("conexion-estado-texto");
      document.getElementById("conexion-estado-texto").textContent = nuevoEstado.textContent;
      document.getElementById("conectar").disabled = documento.getElementById("conectar").disabled;
      document.getElementById("desconectar").disabled = documento.getElementById("desconectar").disabled;
    }
    var nuevoEstadoHilo = documento.getElementById("thread-status");
    var estadoHilo = document.getElementById("thread-status");
    if (estadoHilo && nuevoEstadoHilo) { estadoHilo.textContent = nuevoEstadoHilo.textContent; }
    if (window.WellmartChatUI) { window.WellmartChatUI.actualizar(); }
    if (seguir) { irAbajo(); }
    else {
      historial.scrollTop = Math.min(posicion, historial.scrollHeight - historial.clientHeight);
      nuevoAviso.hidden = !nuevaSatisfactoria;
    }
    actualizarAvisoContexto(documento);
    var cajaDevuelta = documento.getElementById("customer-query");
    var conservar = estadoHttp === 409 || (cajaDevuelta && cajaDevuelta.value.trim().length > 0);
    if (!conservar) { texto.value = ""; dimensionar(); }
    if (estadoHttp !== 409) {
      var envioNuevo = documento.getElementById("envio-id");
      var envioActual = document.getElementById("envio-id");
      if (envioNuevo && envioActual) { envioActual.value = envioNuevo.value; }
      huellaEnvio = null;
    }
  }
  function mostrarErrorRed() {
    quitarAvisoRed();
    var li = crear("li", "thread-item thread-item-status", "");
    li.id = "chat-error-red";
    var alerta = crear("div", "alert alert-error");
    alerta.setAttribute("role", "alert");
    alerta.appendChild(crear("strong", "alert-title", "No pudimos generar la respuesta"));
    alerta.appendChild(crear("p", "", "Tu mensaje se conservó. Inténtalo de nuevo."));
    li.appendChild(alerta);
    lista.appendChild(li);
    if (estaAbajo()) { irAbajo(); }
  }

  texto.addEventListener("input", dimensionar);
  document.getElementById("ir-respuesta").addEventListener("click", function () {
    irAbajo();
    historial.focus({ preventScroll: true });
  });
  panel.addEventListener("scroll", function (evento) {
    if (evento.target === historial && estaAbajo()) { nuevoAviso.hidden = true; }
  }, true);
  panel.addEventListener("submit", function (evento) {
    if (ocupado && evento.target.closest(".conexion-form")) { evento.preventDefault(); }
  }, true);
  window.addEventListener("pagehide", function () {
    solicitud += 1;
    if (controlador) { controlador.abort(); }
  });

  formulario.addEventListener("submit", function (evento) {
    evento.preventDefault();
    var consulta = texto.value.trim();
    if (ocupado || !consulta || !panel.dataset.conversacionId) { return; }
    var selectorModo = formulario.querySelector("[name=\"modo\"]");
    var huella = consulta + "\n" + (selectorModo ? selectorModo.value : "hibrida");
    if (huellaEnvio !== null && huellaEnvio !== huella) {
      document.getElementById("envio-id").value = nuevoEnvioId();
    }
    huellaEnvio = huella;
    var datos = new FormData(formulario);
    var id = ++solicitud;
    var firmaInicial = firma();
    var seguir = estaAbajo();
    var posicion = historial.scrollTop;
    quitarPendientes();
    mostrarOperador(consulta, id);
    mostrarEspera(id);
    if (seguir) { irAbajo(); }
    else {
      historial.scrollTop = posicion;
      nuevoAviso.hidden = true;
    }
    fijarOcupado(true);
    controlador = new AbortController();
    estadoHttp = 0;
    fetch(formulario.action, {
      method: "POST",
      body: datos,
      credentials: "same-origin",
      signal: controlador.signal,
      headers: { "X-Requested-With": "XMLHttpRequest" }
    }).then(function (respuesta) {
      estadoHttp = respuesta.status;
      if (!respuesta.ok && respuesta.status !== 409) { throw new Error("HTTP " + respuesta.status); }
      return respuesta.text();
    }).then(function (html) {
      if (id !== solicitud) { return; }
      if (firma() !== firmaInicial) {
        quitarPendientes();
        nuevoAviso.hidden = true;
        fijarOcupado(false);
        return;
      }
      aplicarRespuesta(new DOMParser().parseFromString(html, "text/html"), firmaInicial);
      fijarOcupado(false);
      texto.focus({ preventScroll: true });
    }).catch(function () {
      if (id !== solicitud) { return; }
      quitarPendientes();
      nuevoAviso.hidden = true;
      fijarOcupado(false);
      if (firma() === firmaInicial) { mostrarErrorRed(); }
      texto.focus({ preventScroll: true });
    });
  });
  dimensionar();
}());
