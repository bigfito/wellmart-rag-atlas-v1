(() => {
  "use strict";

  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];
  const params = new URLSearchParams(window.location.search);
  const DEFAULT_QUERY = "¿Me reembolsan el costo de envío original cuando devuelvo un pedido?";
  const MODE_NAMES = { texto: "Texto", semantica: "Semántica", hibrida: "Híbrida" };
  const MODE_HELP = {
    texto: "Busca coincidencias por palabras y muestra su puntaje de texto.",
    semantica: "Busca por significado y muestra una similitud entre 0 y 1.",
    hibrida: "Combina ambos métodos y muestra el puntaje y la posición en cada uno."
  };

  function escapeHtml(value = "") {
    return String(value).replace(/[&<>'"]/g, char => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", "'": "&#39;", '"': "&quot;" })[char]);
  }

  function icon(name, extra = "") {
    const content = window.WM_ICONOS?.[name] || "";
    const spin = name === "loader-2" ? " spin" : "";
    return `<svg class="icon${spin}${extra ? ` ${extra}` : ""}" viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true" focusable="false">${content}</svg>`;
  }

  function hydrateIcons(root = document) {
    $$('[data-icon]', root).forEach(element => {
      element.insertAdjacentHTML("afterbegin", icon(element.dataset.icon));
      element.removeAttribute("data-icon");
    });
  }

  function alertBlock(type, title, text, iconName, action = "") {
    return `<div class="alert alert-${type}" role="${type === "error" ? "alert" : "status"}">${icon(iconName)}<div><strong class="alert-title">${escapeHtml(title)}</strong><p>${escapeHtml(text)}</p>${action}</div></div>`;
  }

  function emptyState(title, text, iconName = "search", action = "") {
    return `<div class="empty-state"><span class="empty-icon">${icon(iconName, "icon-lg")}</span><h3>${escapeHtml(title)}</h3><p>${escapeHtml(text)}</p>${action}</div>`;
  }

  function loadingState(text, rows = 3) {
    return `<div class="loading-state" aria-busy="true"><p class="loading-label">${icon("loader-2")}${escapeHtml(text)}</p>${Array.from({ length: rows }, () => '<div class="skeleton" aria-hidden="true"></div>').join("")}</div>`;
  }

  function normalize(value = "") {
    return value.toLowerCase().normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/[^a-z0-9]+/g, " ").trim();
  }

  function formatMexico(iso) {
    const date = new Date(iso);
    const parts = new Intl.DateTimeFormat("es-MX", {
      timeZone: "America/Mexico_City", day: "numeric", month: "short", year: "numeric",
      hour: "2-digit", minute: "2-digit", second: "2-digit", hourCycle: "h23"
    }).formatToParts(date);
    const get = type => parts.find(part => part.type === type)?.value || "";
    return `${get("day")} ${get("month")} ${get("year")}, ${get("hour")}:${get("minute")}:${get("second")} CST (UTC−06:00)`;
  }

  function formatDate(iso) {
    if (!iso) return "No registrado";
    const [year, month, day] = iso.split("-").map(Number);
    const months = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"];
    return `${day} ${months[month - 1]} ${year}`;
  }

  function formatMoney(amount) {
    const cents = Math.round(Number(amount) * 100);
    const sign = cents < 0 ? "−" : "";
    const abs = Math.abs(cents);
    const whole = Math.floor(abs / 100).toLocaleString("en-US");
    return `${sign}${whole}.${String(abs % 100).padStart(2, "0")}\u00a0MXN`;
  }

  function stateBadge(map, value) {
    const [label, tone, iconName] = map[value] || ["No registrado", "neutral", "alert-circle"];
    return `<span class="badge badge-${tone}">${icon(iconName, "icon-sm")}${escapeHtml(label)}</span>`;
  }

  function ordersFor(clientId) {
    return ORDERS.filter(order => order.clientId === String(clientId));
  }

  function clientNumber(id) {
    return `N.º ${id}`;
  }

  function addDays(iso, days) {
    const date = new Date(iso);
    date.setUTCDate(date.getUTCDate() + days);
    return date.toISOString();
  }

  function pagination({ page, size, total, prefix }) {
    const pages = Math.max(1, Math.ceil(total / size));
    const start = total ? (page - 1) * size + 1 : 0;
    const end = Math.min(page * size, total);
    const pageNumbers = [...new Set([1, page - 1, page, page + 1, pages].filter(number => number >= 1 && number <= pages))].sort((a, b) => a - b);
    const buttons = [];
    let previous = 0;
    pageNumbers.forEach(number => {
      if (previous && number - previous > 1) buttons.push('<span class="btn btn-tertiary" aria-label="Páginas omitidas">…</span>');
      buttons.push(`<button class="btn btn-tertiary page-number" type="button" data-${prefix}-page="${number}" ${number === page ? 'aria-current="page" aria-label="Página actual"' : `aria-label="Ir a la página ${number}"`}>${number}</button>`);
      previous = number;
    });
    const compact = prefix === "history";
    const previousLabel = compact ? `${icon("chevron-left")}<span class="sr-only">Anterior</span>` : `${icon("chevron-left")}Anterior`;
    const nextLabel = compact ? `<span class="sr-only">Siguiente</span>${icon("chevron-right")}` : `Siguiente${icon("chevron-right")}`;
    return `<nav class="pagination" aria-label="Paginación"><p class="pagination-summary">${start} a ${end} de ${total}</p><div class="pagination-buttons"><button class="btn btn-tertiary" type="button" data-${prefix}-page="${page - 1}" ${page <= 1 ? "disabled" : ""} aria-label="Anterior">${previousLabel}</button>${buttons.join("")}<button class="btn btn-tertiary" type="button" data-${prefix}-page="${page + 1}" ${page >= pages ? "disabled" : ""} aria-label="Siguiente">${nextLabel}</button></div></nav>`;
  }

  function focusListStart(title) {
    if (!title) return;
    if (title.id === "history-title") {
      const scroller = $(".history-scroll");
      if (scroller) scroller.scrollTop = 0;
    }
    title.focus({ preventScroll: true });
    title.scrollIntoView({ block: "start", behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" });
  }

  const CLIENTS = window.WM_EJEMPLO.clients;
  const ORDERS = window.WM_EJEMPLO.orders;
  const HISTORY_AGENTS = window.WM_EJEMPLO.historyAgents;
  const MEMORY_QUERY_TEXT = "El cliente dice que siempre prefiere devolver en la tienda. ¿Qué tiene que llevar?";
  const MEMORY_QUERY = normalize(MEMORY_QUERY_TEXT);
  const ORDER_BADGE = {
    recibida: ["Recibida", "info", "inbox"],
    pagada: ["Pagada", "success", "credit-card"],
    preparando: ["Preparando", "accent", "package"],
    enviada: ["Enviada", "primary", "truck-delivery"],
    lista_para_recoger: ["Lista para recoger", "secondary", "shopping-bag"],
    entregada: ["Entregada", "success", "circle-check"],
    cancelada: ["Cancelada", "neutral", "circle-x"],
    parcialmente_devuelta: ["Parcialmente devuelta", "warning", "arrow-back-up"],
    devuelta: ["Devuelta", "neutral", "rotate-2"]
  };
  const PAYMENT_BADGE = {
    pendiente: ["Pendiente", "warning", "clock"],
    autorizado: ["Autorizado", "info", "shield-check"],
    capturado: ["Capturado", "success", "credit-card"],
    parcialmente_reembolsado: ["Parcialmente reembolsado", "accent", "arrow-back-up"],
    reembolsado: ["Reembolsado", "neutral", "rotate-2"]
  };
  const RETURN_BADGE = {
    solicitada: ["Solicitada", "info", "file-description"],
    aprobada: ["Aprobada", "success", "circle-check"],
    rechazada: ["Rechazada", "error", "circle-x"],
    reembolsada: ["Reembolsada", "secondary", "cash"]
  };
  const DELIVERY_BADGE = {
    envio: ["Envío a domicilio", "primary", "truck-delivery"],
    recogida: ["Recogida en tienda", "secondary", "shopping-bag"],
    mostrador: ["Entrega en mostrador", "accent", "building-store"]
  };
  const CHANNEL_BADGE = {
    ecommerce: ["Tienda en línea", "info", "world"],
    pos: ["Tienda física", "neutral", "building-store"]
  };
  const PAY_METHOD = { tarjeta: "Tarjeta", paypal: "PayPal", gift_card: "Tarjeta de regalo", efectivo_tienda: "Efectivo en tienda" };
  const RETURN_REASON = { cambio_de_opinion: "Cambio de opinión", producto_defectuoso: "Producto defectuoso", producto_equivocado: "Producto equivocado", dano_en_transito: "Daño en tránsito" };

  function clientCard(client, compact = false) {
    return `<div class="cluster"><span class="badge badge-success">${icon("circle-check")}Cliente identificado</span><span class="mono">${client.id}</span></div><div class="between"><div><strong>${escapeHtml(client.name)}</strong>${compact ? "" : `<p class="small">${escapeHtml(client.email)} · ${escapeHtml(client.phone)}</p>`}</div></div>`;
  }

  function initLogin() {
    const form = $("#login-form");
    const user = $("#login-user");
    const password = $("#login-password");
    const submit = $("#login-submit");
    const alert = $("#login-alert");
    const state = params.get("estado") || "normal";

    function clearErrors() {
      alert.hidden = true;
      [user, password].forEach(input => input.removeAttribute("aria-invalid"));
      ["#login-user-error", "#login-password-error"].forEach(selector => { $(selector).hidden = true; $(selector).textContent = ""; });
    }
    function fieldError(input, selector, message) {
      input.setAttribute("aria-invalid", "true");
      const error = $(selector);
      error.innerHTML = `${icon("alert-circle", "icon-sm")}<span>${escapeHtml(message)}</span>`;
      error.hidden = false;
    }
    function showEmpty() {
      clearErrors();
      if (!user.value.trim()) fieldError(user, "#login-user-error", "Escribe tu usuario.");
      if (!password.value) fieldError(password, "#login-password-error", "Escribe tu contraseña.");
      alert.innerHTML = alertBlock("warning", "Faltan datos", "Escribe tu usuario y contraseña para entrar.", "alert-triangle");
      alert.hidden = false;
      (user.value.trim() ? password : user).focus();
    }
    function showIncorrect() {
      clearErrors();
      alert.innerHTML = alertBlock("error", "Credenciales incorrectas.", "Revisa tu usuario y tu contraseña e inténtalo de nuevo.", "alert-circle");
      alert.hidden = false;
      password.focus();
    }
    function showLocked() {
      clearErrors();
      alert.innerHTML = alertBlock("error", "Demasiados intentos.", "Espera 15 minutos y vuelve a intentarlo.", "alert-circle");
      alert.hidden = false;
      submit.disabled = true;
      user.readOnly = true;
      password.readOnly = true;
    }
    function showClosed() {
      clearErrors();
      alert.innerHTML = `<div class="alert alert-success" role="status">${icon("circle-check")}<div><strong class="alert-title">Cerraste sesión.</strong></div></div>`;
      alert.hidden = false;
    }
    function loading(active) {
      submit.disabled = active;
      submit.setAttribute("aria-busy", String(active));
      submit.innerHTML = active ? `${icon("loader-2")}Entrando…` : `${icon("login")}Entrar`;
      user.readOnly = active;
      password.readOnly = active;
    }

    [user, password].forEach(input => input.addEventListener("input", clearErrors));
    form.addEventListener("submit", event => {
      event.preventDefault();
      if (submit.disabled) return;
      if (!user.value.trim() || !password.value) { showEmpty(); return; }
      if (normalize(user.value) === "incorrecto" || normalize(password.value) === "incorrecta") { showIncorrect(); return; }
      clearErrors();
      loading(true);
      window.setTimeout(() => { window.location.href = `inicio.html?agente=${encodeURIComponent(agentName(user.value))}`; }, 700);
    });

    if (state === "vacio") showEmpty();
    if (state === "incorrecto") { user.value = "incorrecto"; password.value = "incorrecta"; showIncorrect(); }
    if (state === "bloqueado") showLocked();
    if (state === "cerrada") showClosed();
    if (state === "cargando") { user.value = "maria.lopez"; password.value = "demostracion"; loading(true); }
  }

  function workspaceAnswer(query, client, mode, agent) {
    const faqs = scoreCollection(window.WM_DATOS.faqs, query, mode);
    const folio = (query.match(/WM-\d{4}/i) || [])[0]?.toUpperCase() || "";
    const known = folio ? ORDERS.find(item => item.folio === folio) : null;
    if (folio && !client) return generalOrderNotice(query, folio, { modo: mode, agente: agent });
    if (folio && known && client && known.clientId === client.id) return orderStatusAnswer(query, known);
    if (folio) return orderMissingAnswer(query, folio, Boolean(client));
    if (normalize(query) === MEMORY_QUERY) return storeReturnAnswer(query);
    if (!faqs.length) return insufficientMarkup(query);
    if (isEscalationQuery(query)) return escalationMarkup(query);
    if (normalize(query) === SHIPPING_QUERY) return shippingAnswer(query);
    return faqAnswer(query, faqs[0]);
  }

  function memoryOffer(query, client, choice) {
    if (!client || normalize(query) !== MEMORY_QUERY) return "";
    if (choice === "recordar") return `<div class="alert alert-success" id="memory-saved" tabindex="-1" role="status">${icon("circle-check")}<div><strong class="alert-title">Dato recordado</strong><p>Prefiere devolver en la tienda.</p></div></div>`;
    if (choice === "descartar") return `<div class="alert alert-info" id="memory-saved" tabindex="-1" role="status">${icon("info-circle")}<div><strong class="alert-title">Dato descartado</strong><p>No se guardó nada del cliente.</p></div></div>`;
    return `<section class="memory-proposal" aria-labelledby="memory-offer-title"><h3 id="memory-offer-title">¿Recordar esto del cliente?</h3><p>Prefiere devolver en la tienda.</p><div class="cluster"><button class="btn btn-primary" type="button" data-memory="recordar">Recordar</button><button class="btn btn-secondary" type="button" data-memory="descartar">Descartar</button></div></section>`;
  }

  function copyTurns(search) {
    params.getAll("turno").forEach(turn => search.append("turno", turn));
    if (params.get("borrador")) search.set("borrador", params.get("borrador"));
    return search;
  }

  function agentName(value) {
    if (normalize(value).replace(/ /g, "") === "marialopez" || normalize(value) === "maria lopez") return "María López";
    const local = value.trim().split("@")[0].replace(/[._-]+/g, " ");
    return local.split(" ").filter(Boolean).map(part => part.charAt(0).toUpperCase() + part.slice(1)).join(" ") || "María López";
  }

  function initHome() {
    let selected = null;
    let historyStatus = "normal";
    let historySort = "desc";
    let historySize = 50;
    let historyPage = 1;
    let historySearch = "";
    let sending = false;
    let lastQuery = "";
    let turns = [];
    let memoryChoice = "";
    let answerTimer = 0;
    let answerToken = 0;
    const query = $("#customer-query");
    const clientQuery = $("#client-query");
    const feedback = $("#client-feedback");
    const selectedContainer = $("#client-selected");
    const historyContent = $("#history-content");
    const searchSubmit = $("#search-submit");
    const sendSubmit = $("#send-submit");
    const searchHelp = $("#search-disabled-help");
    const session = window.WM_EJEMPLO.operator || { name: "María López", username: "maria.lopez" };
    const agent = params.get("agente") || session.name;
    const username = params.get("usuario") || (normalize(agent) === normalize(session.name) ? session.username : normalize(agent).replace(/ /g, "."));
    const nameNode = $("#agent-name");
    const userNode = $("#agent-username");
    const initialsNode = $("#agent-initials");
    if (nameNode) nameNode.textContent = agent;
    if (userNode) userNode.textContent = username;
    if (initialsNode) {
      const parts = agent.split(" ").filter(Boolean);
      initialsNode.textContent = ((parts[0]?.[0] || "") + (parts.length > 1 ? parts.at(-1)[0] : "")).toUpperCase();
    }

    function currentMode() {
      return $("#search-mode")?.value || "hibrida";
    }

    function homeSearch(extra) {
      const search = new URLSearchParams({ agente: agent, modo: currentMode() });
      if (selected) search.set("cliente", selected.id);
      else search.set("general", "1");
      turns.forEach(turn => search.append("turno", turn));
      const draft = query?.value.trim() || "";
      if (draft && !turns.includes(draft)) search.set("borrador", draft);
      if (extra) Object.entries(extra).forEach(([key, value]) => { if (value) search.set(key, value); });
      return search;
    }

    function refreshLeaveHref(link) {
      const raw = link.getAttribute("href") || "";
      const file = raw.split("?")[0];
      if (!["pedidos.html", "resultados.html", "conversacion.html"].includes(file)) return;
      const current = new URLSearchParams(raw.includes("?") ? raw.slice(raw.indexOf("?") + 1) : "");
      const search = homeSearch();
      ["origen", "pedido", "conversacion"].forEach(key => { if (current.get(key)) search.set(key, current.get(key)); });
      if (file === "pedidos.html" && !search.get("origen")) search.set("origen", "inicio");
      if (file === "resultados.html") {
        const asked = current.get("consulta") || query.value.trim() || turns.at(-1) || "";
        if (asked) search.set("consulta", asked);
      }
      link.href = `${file}?${search}`;
    }

    function refreshLeaveLinks() {
      $$("a[href]").forEach(refreshLeaveHref);
    }

    function cancelPending() {
      answerToken += 1;
      window.clearTimeout(answerTimer);
      $(".thread-item-pending")?.remove();
      if (query) query.readOnly = false;
      setSending(false);
    }

    function updateEnd() {
      const end = $("#end-conversation");
      if (end) end.disabled = !$("#thread-list")?.children.length;
    }

    function setSearchOpen(open) {
      const details = $("#client-search");
      const summary = details?.querySelector("summary");
      if (!details) return;
      details.open = open;
      const label = $("#client-search-label");
      if (label) label.textContent = selected ? "Buscar otro cliente" : "Buscar cliente";
    }

    function updateSearch() {
      const empty = !query.value.trim();
      if (searchSubmit) searchSubmit.disabled = empty || sending;
      if (sendSubmit) {
        sendSubmit.disabled = empty || sending;
        if (!sending) sendSubmit.textContent = "";
      }
      if (sendSubmit && !sending) {
        sendSubmit.insertAdjacentHTML("afterbegin", icon("send"));
        const label = document.createTextNode("Enviar consulta");
        sendSubmit.append(label);
      }
      if (searchHelp) searchHelp.textContent = empty ? "Escribe una consulta para enviar." : `Enviarás la consulta y podrás buscar fuentes en modo ${MODE_NAMES[currentMode()]}.`;
      updateNav();
    }

    function updateNav() {
      const orders = $("#nav-orders");
      const sources = $("#nav-sources");
      if (orders) {
        if (!selected) orders.href = "inicio.html#cliente";
        else orders.href = `pedidos.html?${homeSearch({ origen: "inicio" })}`;
      }
      if (sources) {
        const search = homeSearch();
        const asked = query.value.trim() || turns.at(-1) || "";
        if (asked) search.set("consulta", asked);
        sources.href = `resultados.html?${search}`;
      }
      refreshLeaveLinks();
    }

    function renderSelected() {
      if (!selectedContainer) return;
      if (!selected) {
        selectedContainer.hidden = true;
        selectedContainer.innerHTML = "";
        setQueryHeading();
        updateNav();
        renderMemory();
        return;
      }
      selectedContainer.hidden = false;
      const orders = homeSearch({ origen: "inicio" });
      selectedContainer.innerHTML = `<div class="client-card"><div class="client-data"><div class="client-name">${icon("circle-check", "icon-sm")}<strong>${escapeHtml(selected.name)}</strong></div><div><span class="mono">${clientNumber(selected.id)}</span></div><div><span>${escapeHtml(selected.email)}</span></div><div><span>${escapeHtml(selected.phone)}</span></div></div><div class="cluster"><a class="btn btn-secondary" data-icon="package" href="pedidos.html?${orders}">Ver pedidos</a><button class="btn btn-secondary" type="button" id="open-client-history" data-icon="clock">Consultar historial</button><button class="btn btn-secondary" type="button" id="clear-client" data-icon="x">Quitar cliente</button></div></div>`;
      hydrateIcons(selectedContainer);
      setQueryHeading();
      setSearchOpen(false);
      updateNav();
      renderMemory();
      $("#clear-client").addEventListener("click", () => { clearClient(); clientQuery.focus(); setSearchOpen(true); });
      $("#open-client-history").addEventListener("click", () => { selectTab("historial"); openHistory(); });
    }

    function setQueryHeading() {
      const title = $("#query-title");
      if (title) title.textContent = selected ? "Consulta del cliente" : "Consulta general";
      const identify = $("#identify-title");
      if (identify) identify.textContent = selected ? "Cliente" : "Identifica al cliente";
    }

    function resetThread() {
      cancelPending();
      lastQuery = "";
      turns = [];
      memoryChoice = "";
      const list = $("#thread-list");
      const empty = $("#thread-empty");
      if (list) list.innerHTML = "";
      if (empty) empty.hidden = false;
      const subject = $("#thread-title");
      if (subject) subject.textContent = "Nueva consulta";
      const status = $("#thread-status");
      if (status) status.textContent = "Listo para consultar";
      const banner = $("#new-answer");
      if (banner) banner.hidden = true;
      updateEnd();
    }

    function clearClient() {
      selected = null;
      historyStatus = "normal";
      historyPage = 1;
      historySearch = "";
      const historyInput = $("#history-search");
      if (historyInput) historyInput.value = "";
      resetThread();
      renderSelected();
      renderHistory();
      feedback.innerHTML = "";
      clientQuery.removeAttribute("aria-invalid");
      setSearchOpen(true);
    }

    function selectClient(client) {
      if (selected && selected.id === client.id) {
        feedback.innerHTML = "";
        setSearchOpen(false);
        return;
      }
      selected = client;
      historyStatus = "normal";
      historyPage = 1;
      historySearch = "";
      const historyInput = $("#history-search");
      if (historyInput) historyInput.value = "";
      feedback.innerHTML = "";
      resetThread();
      renderSelected();
      renderHistory();
    }

    function showMatches(clients) {
      if (clients.length === 1) { selectClient(clients[0]); return; }
      setSearchOpen(true);
      feedback.innerHTML = `<div class="stack"><div class="alert alert-info">${icon("users")}<div><strong class="alert-title">Varias coincidencias</strong><p>Encontramos ${clients.length} personas con ese nombre. Compara sus datos y elige una.</p></div></div><div class="matches">${clients.map(client => `<article class="match-row"><div><h3>${escapeHtml(client.name)}</h3><p class="small"><span class="mono">${clientNumber(client.id)}</span> · ${escapeHtml(client.email)}</p><p class="small">${escapeHtml(client.phone)}</p></div><button class="btn btn-secondary" type="button" data-client="${client.id}" data-icon="user">Elegir cliente</button></article>`).join("")}</div></div>`;
      hydrateIcons(feedback);
      $$('[data-client]', feedback).forEach(button => button.addEventListener("click", () => selectClient(CLIENTS.find(client => client.id === button.dataset.client))));
    }

    function identify() {
      const value = clientQuery.value.trim();
      if (!value) {
        clientQuery.setAttribute("aria-invalid", "true");
        const error = $("#client-query-error");
        error.innerHTML = `${icon("alert-circle", "icon-sm")}<span>Escribe un nombre, correo, número de cliente, teléfono o folio.</span>`;
        error.hidden = false;
        clientQuery.focus();
        return;
      }
      $("#client-query-error").hidden = true;
      clientQuery.removeAttribute("aria-invalid");
      if (normalize(value) === "error") {
        setSearchOpen(true);
        feedback.innerHTML = alertBlock("error", "No pudimos consultar el cliente", "La consulta no se completó. Conservamos el dato escrito; inténtalo de nuevo.", "alert-circle", '<button class="btn btn-secondary" type="button" id="retry-client" data-icon="refresh">Reintentar</button>');
        hydrateIcons(feedback);
        $("#retry-client").addEventListener("click", () => { clientQuery.value = "ana.solis@correo.demo"; identify(); });
        return;
      }
      const normalized = normalize(value);
      const digits = value.replace(/\D/g, "");
      const matches = CLIENTS.filter(client => {
        const nameMatch = normalized.length >= 2 && normalize(client.name).includes(normalized);
        const emailMatch = normalize(client.email) === normalized;
        const idMatch = normalize(client.id) === normalized;
        const phoneDigits = client.phone.replace(/\D/g, "");
        const phoneMatch = digits.length >= 7 && (phoneDigits === digits || phoneDigits.endsWith(digits));
        const folioMatch = ordersFor(client.id).some(order => normalize(order.folio) === normalized);
        return nameMatch || emailMatch || idMatch || phoneMatch || folioMatch;
      });
      if (!matches.length) {
        setSearchOpen(true);
        feedback.innerHTML = alertBlock("info", "Sin coincidencias", `No encontramos clientes para “${value}”. Revisa el dato o intenta con correo, número de cliente, teléfono o folio.`, "search");
        return;
      }
      showMatches(matches);
    }

    function makeConversations(client) {
      const titles = ["Devolución de un pedido", "Seguimiento de envío", "Duda sobre métodos de pago", "Cambio de fragancia", "Consulta sobre recogida en tienda", "Reembolso pendiente", "Condiciones de una promoción", "Actualización de dirección"];
      const agents = HISTORY_AGENTS;
      return Array.from({ length: client.conversations }, (_, index) => {
        const timestamp = new Date(Date.UTC(2026, 11, 10, 20, 35, 8) - index * 5 * 60 * 60 * 1000).toISOString();
        return { id: index + 1, timestamp, agent: agents[index % agents.length], title: `${titles[index % titles.length]}${index > 7 ? ` · seguimiento ${index + 1}` : ""}` };
      });
    }

    function syncHistoryClear() {
      const button = $("#history-clear");
      if (button) button.hidden = !historySearch;
    }

    function renderHistory() {
      syncHistoryClear();
      if (!selected) {
        historyContent.innerHTML = emptyState("Sin cliente identificado", "Identifica a una persona para ver sus conversaciones almacenadas. Tu consulta también puede ser general.", "message-circle");
        return;
      }
      if (historyStatus === "cargando") { historyContent.innerHTML = loadingState("Cargando conversaciones…", 4); return; }
      if (historyStatus === "error") {
        historyContent.innerHTML = alertBlock("error", "No pudimos cargar el historial", "El cliente sigue identificado. Inténtalo de nuevo para ver sus conversaciones.", "alert-circle", '<button class="btn btn-secondary" type="button" id="history-retry" data-icon="refresh">Reintentar</button>');
        hydrateIcons(historyContent);
        $("#history-retry").addEventListener("click", () => { historyStatus = "normal"; renderHistory(); });
        return;
      }
      const all = makeConversations(selected);
      if (!all.length) {
        historyContent.innerHTML = emptyState("Sin conversaciones", `${selected.name} no tiene conversaciones en los últimos 30 días. Puedes iniciar una consulta nueva.`, "message-circle");
        return;
      }
      const tokens = normalize(historySearch).split(" ").filter(Boolean);
      const filtered = tokens.length
        ? all.filter(item => tokens.every(token => normalize(`${item.title} ${item.id}`).includes(token)))
        : all;
      if (!filtered.length) {
        historyContent.innerHTML = emptyState("Sin conversaciones para esa búsqueda", "No hay títulos que coincidan con esas palabras en el historial de este cliente. Prueba con otras o limpia la búsqueda.", "search");
        return;
      }
      filtered.sort((a, b) => historySort === "desc" ? b.timestamp.localeCompare(a.timestamp) : a.timestamp.localeCompare(b.timestamp));
      const pages = Math.ceil(filtered.length / historySize);
      historyPage = Math.min(historyPage, pages);
      const start = (historyPage - 1) * historySize;
      const visible = filtered.slice(start, start + historySize);
      historyContent.innerHTML = `
        <div class="history-top">
          <div class="history-controls"><div class="field"><label for="history-sort">Orden</label><div class="select-wrap"><select id="history-sort"><option value="desc" ${historySort === "desc" ? "selected" : ""}>Recientes</option><option value="asc" ${historySort === "asc" ? "selected" : ""}>Antiguas</option></select>${icon("chevron-down")}</div></div><div class="field"><label for="history-size">Por página</label><div class="select-wrap"><select id="history-size">${[50, 75, 100].map(size => `<option value="${size}" ${historySize === size ? "selected" : ""}>${size}</option>`).join("")}</select>${icon("chevron-down")}</div></div></div>
          <p class="meta cluster">${icon(historySort === "desc" ? "chevron-down" : "chevron-up", "icon-sm")}${filtered.length} conversaciones · orden ${historySort === "desc" ? "descendente" : "ascendente"}</p>
        </div>
        <div class="history-scroll" tabindex="0" aria-label="Conversaciones del cliente">
          <ol class="history-list">${visible.map(item => {
            const href = homeSearch({ conversacion: String(item.id), origen: "inicio" });
            return `<li class="history-item"><a class="history-row" href="conversacion.html?${href}"><span class="history-title">${escapeHtml(item.title)}</span><span class="history-who">Atendió ${escapeHtml(item.agent)}</span><time datetime="${item.timestamp}">${formatMexico(item.timestamp)}</time></a></li>`;
          }).join("")}</ol>
        </div>
        <div class="history-footer">${pagination({ page: historyPage, size: historySize, total: filtered.length, prefix: "history" })}</div>`;
    }

    function renderMemory() {
      const memoryContent = $("#memory-content");
      if (!memoryContent) return;
      if (!selected) {
        memoryContent.innerHTML = emptyState("Sin cliente identificado", "Identifica a una persona para ver lo que se recuerda de ella.", "brain");
        return;
      }
      const now = Date.now();
      const memories = (window.WM_EJEMPLO.memories || []).filter(item => item.customerId === selected.id && new Date(item.expiresAt).getTime() > now);
      if (!memories.length) {
        memoryContent.innerHTML = emptyState("Sin memorias vigentes", `${selected.name} no tiene datos recordados vigentes.`, "brain");
        return;
      }
      memoryContent.innerHTML = `<ul class="memory-list">${memories.map(item => `<li class="memory-item"><p>${escapeHtml(item.content)}</p><p class="meta">Aprobó ${escapeHtml(item.approvedBy)} · <time datetime="${item.approvedAt}">${formatMexico(item.approvedAt)}</time></p></li>`).join("")}</ul>`;
    }

    function selectTab(name) {
      const history = name !== "memoria";
      $("#history-title")?.setAttribute("aria-selected", String(history));
      $("#tab-memory")?.setAttribute("aria-selected", String(!history));
      $("#history-title")?.setAttribute("tabindex", history ? "0" : "-1");
      $("#tab-memory")?.setAttribute("tabindex", history ? "-1" : "0");
      const historyPanel = $("#panel-history");
      const memoryPanel = $("#panel-memory");
      if (historyPanel) historyPanel.hidden = !history;
      if (memoryPanel) memoryPanel.hidden = history;
    }

    function openHistory() {
      const panel = $("#context-panel");
      const toggle = $("#nav-history");
      if (panel && window.matchMedia("(max-width: 1279px)").matches) {
        panel.classList.add("is-open");
        $("#drawer-backdrop")?.classList.add("is-open");
        if (toggle) toggle.setAttribute("aria-expanded", "true");
      }
      $("#history-title")?.focus();
    }

    function closeDrawers() {
      $("#context-panel")?.classList.remove("is-open");
      $("#app-nav")?.classList.remove("is-open");
      $("#drawer-backdrop")?.classList.remove("is-open");
      $("#nav-toggle")?.setAttribute("aria-expanded", "false");
      $("#nav-history")?.setAttribute("aria-expanded", "false");
    }

    function threadNearBottom() {
      const log = $("#thread-log");
      if (!log) return true;
      return log.scrollHeight - log.scrollTop - log.clientHeight < 80;
    }

    function revealAnswer() {
      const last = $("#thread-list .thread-item-copilot:last-child, #thread-list .thread-item-error:last-child");
      const banner = $("#new-answer");
      if (!last) return;
      if (banner) banner.hidden = true;
      last.scrollIntoView({ block: "nearest", behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches ? "auto" : "smooth" });
    }

    function threadActions(text) {
      const folio = (text.match(/WM-\d{4}/i) || [])[0]?.toUpperCase() || "";
      const known = folio ? ORDERS.find(item => item.folio === folio) : null;
      const own = selected && known && known.clientId === selected.id;
      const source = homeSearch({ consulta: text });
      const order = own ? `<a class="btn btn-secondary" data-icon="package" href="pedidos.html?${homeSearch({ origen: "inicio", consulta: text, pedido: known.folio })}">Consultar pedido</a>` : "";
      return `<div class="thread-actions">${order}<a class="btn btn-secondary" data-icon="book-2" href="resultados.html?${source}">Buscar fuentes</a></div>`;
    }

    function appendOperator(text, at) {
      const list = $("#thread-list");
      const empty = $("#thread-empty");
      if (!list) return;
      if (empty) empty.hidden = true;
      const item = document.createElement("li");
      item.className = "thread-item thread-item-operator";
      item.innerHTML = `<article class="msg-operator"><p></p><time></time></article>`;
      item.querySelector("p").textContent = text;
      const time = item.querySelector("time");
      time.dateTime = at;
      time.textContent = formatMexico(at);
      list.append(item);
      const subject = $("#thread-title");
      if (subject && subject.textContent === "Nueva consulta") subject.textContent = text;
    }

    function appendCopilot(html, text) {
      const list = $("#thread-list");
      if (!list) return;
      const item = document.createElement("li");
      item.className = "thread-item thread-item-copilot";
      item.innerHTML = `<div class="msg-copilot">${html}<div class="memory-slot">${memoryOffer(text, selected, memoryChoice)}</div>${threadActions(text)}</div>`;
      list.append(item);
      hydrateIcons(item);
      updateEnd();
    }

    function appendSendError(text) {
      const list = $("#thread-list");
      if (!list) return;
      const item = document.createElement("li");
      item.className = "thread-item thread-item-error";
      item.innerHTML = alertBlock("error", "No se envió", "No pudimos generar una respuesta. Tu consulta se conservó.", "alert-circle", '<button class="btn btn-secondary" type="button" id="send-retry" data-icon="refresh">Reintentar</button>');
      list.append(item);
      hydrateIcons(item);
      $("#send-retry")?.addEventListener("click", () => { query.value = text; updateSearch(); sendQuery(text); });
    }

    function setSending(active) {
      sending = active;
      if (sendSubmit) {
        sendSubmit.disabled = active || !query.value.trim();
        sendSubmit.replaceChildren();
        sendSubmit.insertAdjacentHTML("afterbegin", icon(active ? "loader-2" : "send"));
        sendSubmit.append(document.createTextNode(active ? "Enviando consulta…" : "Enviar consulta"));
        sendSubmit.setAttribute("aria-busy", String(active));
      }
      const status = $("#thread-status");
      if (status && active) status.textContent = "Consultando pedidos y fuentes…";
    }

    function deliverAnswer(text, delay = 800) {
      const token = ++answerToken;
      const clientAtSend = selected ? selected.id : null;
      const at = new Date().toISOString();
      appendOperator(text, at);
      const pending = document.createElement("li");
      pending.className = "thread-item thread-item-copilot thread-item-pending";
      pending.innerHTML = `<article class="copilot-card" aria-busy="true"><p class="loading-label">${icon("loader-2")}Consultando pedidos y fuentes…</p></article>`;
      $("#thread-list")?.append(pending);
      answerTimer = window.setTimeout(() => {
        if (token !== answerToken) return;
        if ((selected ? selected.id : null) !== clientAtSend) return;
        pending.remove();
        if (normalize(text) === "fallo de respuesta") {
          appendSendError(text);
          query.value = text;
          setSending(false);
          updateSearch();
          const status = $("#thread-status");
          if (status) status.textContent = "No se envió. Reintentar";
          revealAnswer();
          return;
        }
        turns.push(text);
        appendCopilot(workspaceAnswer(text, selected, currentMode(), agent), text);
        lastQuery = text;
        query.value = "";
        setSending(false);
        updateSearch();
        const status = $("#thread-status");
        if (status) status.textContent = "Respuesta lista";
        revealAnswer();
      }, delay);
    }

    function sendQuery(text) {
      const value = text.trim();
      if (!value || sending) return;
      if ($("#thread-empty")) $("#thread-empty").hidden = true;
      setSending(true);
      deliverAnswer(value);
    }

    $("#client-form").addEventListener("submit", event => { event.preventDefault(); identify(); });
    clientQuery.addEventListener("input", () => { clientQuery.removeAttribute("aria-invalid"); $("#client-query-error").hidden = true; });
    query.addEventListener("input", updateSearch);
    $("#search-mode")?.addEventListener("change", updateSearch);
    historyContent.addEventListener("change", event => {
      const controlId = event.target.id;
      if (controlId === "history-sort") { historySort = event.target.value; historyPage = 1; renderHistory(); }
      if (controlId === "history-size") { historySize = Number(event.target.value); historyPage = 1; renderHistory(); }
      const control = $(`#${controlId}`);
      if (control) control.focus({ preventScroll: true });
    });
    historyContent.addEventListener("click", event => {
      const button = event.target.closest("[data-history-page]");
      if (!button || button.disabled) return;
      historyPage = Number(button.dataset.historyPage);
      renderHistory();
      focusListStart($("#history-title"));
    });
    $("#query-form")?.addEventListener("submit", event => {
      event.preventDefault();
      if (!query.value.trim() || sending) { updateSearch(); query.focus(); return; }
      sendQuery(query.value);
    });
    query?.addEventListener("keydown", event => {
      if (event.key !== "Enter" || event.shiftKey || event.isComposing || event.keyCode === 229) return;
      event.preventDefault();
      if (!query.value.trim()) { updateSearch(); return; }
      $("#query-form")?.requestSubmit();
    });
    searchSubmit?.addEventListener("click", () => {
      if (!query.value.trim()) { updateSearch(); query.focus(); return; }
      window.location.href = `resultados.html?${homeSearch({ consulta: query.value.trim() })}`;
    });
    $("#history-search-form")?.addEventListener("submit", event => {
      event.preventDefault();
      historySearch = $("#history-search")?.value.trim() || "";
      historyPage = 1;
      renderHistory();
      $("#history-title")?.focus();
    });
    $("#history-clear")?.addEventListener("click", () => {
      historySearch = "";
      const historyInput = $("#history-search");
      if (historyInput) historyInput.value = "";
      historyPage = 1;
      renderHistory();
      historyInput?.focus();
    });
    $("#context-panel")?.addEventListener("keydown", event => {
      const tabs = [$("#history-title"), $("#tab-memory")].filter(Boolean);
      const index = tabs.indexOf(document.activeElement);
      if (index < 0) return;
      const next = { ArrowRight: 1, ArrowLeft: -1, Home: -index, End: tabs.length - 1 - index }[event.key];
      if (next === undefined) return;
      event.preventDefault();
      const target = tabs[Math.min(tabs.length - 1, Math.max(0, index + (event.key === "Home" || event.key === "End" ? next : next)))];
      target.focus();
      selectTab(target.id === "tab-memory" ? "memoria" : "historial");
    });
    $("#nav-home")?.addEventListener("click", event => event.preventDefault());
    document.addEventListener("click", event => {
      const link = event.target.closest("a[href]");
      if (!link || !link.closest("body")) return;
      refreshLeaveHref(link);
    }, true);
    $("#nav-orders")?.addEventListener("click", event => {
      if (selected) return;
      event.preventDefault();
      feedback.innerHTML = alertBlock("info", "Identifica al cliente", "Los pedidos se consultan solo del cliente identificado.", "info-circle");
      clientQuery.focus();
    });
    $("#nav-history")?.addEventListener("click", () => { selectTab("historial"); openHistory(); });
    $("#history-title")?.addEventListener("click", () => selectTab("historial"));
    $("#tab-memory")?.addEventListener("click", () => selectTab("memoria"));
    $("#nav-toggle")?.addEventListener("click", () => {
      const nav = $("#app-nav");
      const open = !nav.classList.contains("is-open");
      closeDrawers();
      if (open) {
        nav.classList.add("is-open");
        $("#drawer-backdrop")?.classList.add("is-open");
        $("#nav-toggle").setAttribute("aria-expanded", "true");
        nav.querySelector("a, button")?.focus();
      }
    });
    $("#drawer-backdrop")?.addEventListener("click", () => {
      const returnTo = $("#app-nav")?.classList.contains("is-open") ? $("#nav-toggle") : $("#nav-history");
      closeDrawers();
      returnTo?.focus();
    });
    $("#jump-answer")?.addEventListener("click", () => revealAnswer(true));
    $("#thread")?.addEventListener("click", async event => {
      const cite = event.target.closest("[data-cite]");
      if (cite) {
        event.preventDefault();
        const label = $("#source-back .back-label");
        if (label) label.textContent = "Volver a la respuesta";
        openSource(cite.dataset.cite, cite);
        return;
      }
      const more = event.target.closest("[data-more]");
      if (more) {
        const extra = more.parentElement?.querySelector(".copilot-extra");
        if (!extra) return;
        const open = extra.hidden;
        extra.hidden = !open;
        more.setAttribute("aria-expanded", String(open));
        const label = more.querySelector("span");
        if (label) label.textContent = open ? "Ver menos" : "Ver más";
        return;
      }
      const copyButton = event.target.closest("[data-copy]");
      if (copyButton) {
        const root = copyButton.closest("[data-turn]");
        const plain = root?.querySelector(".plain-copy");
        const error = root?.querySelector(".copy-error");
        try {
          await navigator.clipboard.writeText(plain?.textContent || "");
          if (error) error.hidden = true;
          showToast(copyButton.dataset.copy === "resumen" ? "Resumen copiado." : "Respuesta copiada.");
        } catch {
          if (error) error.hidden = false;
        }
        return;
      }
      if (event.target.closest("[data-reformulate]")) query.focus();
      if (event.target.closest("[data-see-sources]")) $("#thread .cite")?.focus();
      if (event.target.closest("[data-open-history]")) openHistory();
      if (event.target.closest("[data-need-client]")) {
        feedback.innerHTML = alertBlock("info", "Identifica al cliente", "Consulta el pedido después de identificar a la persona.", "info-circle");
        clientQuery.focus();
      }
      const memory = event.target.closest("[data-memory]");
      if (memory) {
        memoryChoice = memory.dataset.memory;
        const slot = memory.closest(".memory-slot");
        if (slot) slot.innerHTML = memoryOffer(lastQuery, selected, memoryChoice);
        $("#memory-saved")?.focus();
      }
    });

    const requestedMode = params.get("modo");
    if (MODE_NAMES[requestedMode] && $("#search-mode")) $("#search-mode").value = requestedMode;
    query.value = params.get("borrador") || "";
    const requestedClient = CLIENTS.find(client => client.id === params.get("cliente"));
    if (requestedClient) selectClient(requestedClient); else clearClient();
    const notices = {
      resumen: ["success", "circle-check", "Resumen guardado."],
      "sin-guardar": ["info", "info-circle", "Conversación terminada sin guardar."],
      consulta: ["info", "info-circle", "Consulta terminada."]
    };
    const notice = notices[params.get("aviso")];
    if (notice) feedback.innerHTML = `<div class="alert alert-${notice[0]}" role="status">${icon(notice[1])}<div><strong class="alert-title">${notice[2]}</strong></div></div>`;
    const state = params.get("estado") || "normal";
    if (state === "una") { clientQuery.value = "ana.solis@correo.demo"; selectClient(CLIENTS[0]); }
    if (state === "varias") { clientQuery.value = "Camila"; showMatches(CLIENTS.filter(client => normalize(client.name).includes("camila"))); }
    if (state === "sin-cliente") { clientQuery.value = "Cliente inexistente"; identify(); }
    if (state === "error-cliente") { clientQuery.value = "error"; identify(); }
    if (state === "identificado") { selectClient(CLIENTS[0]); query.value = DEFAULT_QUERY; }
    if (state === "sin-conversaciones") selectClient(CLIENTS.find(client => client.id === "2"));
    if (state === "historial-cargando") { selectClient(CLIENTS[0]); historyStatus = "cargando"; renderHistory(); }
    if (state === "historial-error") { selectClient(CLIENTS[0]); historyStatus = "error"; renderHistory(); }
    if (state === "historial-sin-resultados") {
      selectClient(CLIENTS[0]);
      historySearch = "xyzzy";
      const historyInput = $("#history-search");
      if (historyInput) historyInput.value = "xyzzy";
      renderHistory();
    }
    params.getAll("turno").forEach(text => seedTurn(text));
    if (state === "conversacion" && !params.getAll("turno").length) {
      selectClient(CLIENTS[0]);
      seedTurn(DEFAULT_QUERY);
      query.value = "";
    }
    if (state === "error-envio" || state === "error-copiloto") {
      if (!selected && params.get("general") !== "1") selectClient(CLIENTS[0]);
      seedError(params.get("consulta") || "¿Dónde está el pedido WM-0016?");
    }
    if (state === "generando") {
      if (params.get("general") !== "1") selectClient(CLIENTS[0]);
      const text = params.get("consulta") || DEFAULT_QUERY;
      appendOperator(text, new Date().toISOString());
      const pending = document.createElement("li");
      pending.className = "thread-item thread-item-copilot thread-item-pending";
      pending.innerHTML = `<article class="copilot-card" aria-busy="true"><p class="loading-label">${icon("loader-2")}Consultando pedidos y fuentes…</p></article>`;
      $("#thread-list")?.append(pending);
      if ($("#thread-empty")) $("#thread-empty").hidden = true;
      query.value = text;
      setSending(true);
      const status = $("#thread-status");
      if (status) status.textContent = "Consultando pedidos y fuentes…";
    }
    if (state === "insuficiente") {
      selectClient(CLIENTS[0]);
      if ($("#search-mode")) $("#search-mode").value = "texto";
      seedTurn("xyzzy qwerty");
      query.value = "";
    }
    if (state === "escalamiento") {
      selectClient(CLIENTS[0]);
      seedTurn(params.get("consulta") || "Todas las unidades llegaron dañadas y el cliente pide también el reembolso del envío inicial.");
      query.value = "";
    }
    if (state === "retrasado") {
      selectClient(CLIENTS[0]);
      seedTurn("¿Dónde está el pedido WM-0016?");
      query.value = "";
    }
    if (state === "folio-general") {
      clearClient();
      seedTurn("¿Dónde está el pedido WM-0016?");
      query.value = "";
    }
    if (state === "folio-ajeno") {
      selectClient(CLIENTS[0]);
      seedTurn(params.get("consulta") || "¿Dónde está el pedido WM-0008?");
      query.value = "";
    }
    if (state === "recordar") {
      selectClient(CLIENTS[0]);
      seedTurn(MEMORY_QUERY_TEXT);
      query.value = "";
    }
    if (state === "terminar") {
      if (params.get("general") === "1") clearClient();
      else selectClient(CLIENTS[0]);
      if (!turns.length) seedTurn(DEFAULT_QUERY);
      query.value = "";
      openEnd();
    }
    if (params.get("folio")) clientQuery.value = params.get("folio");
    if (turns.includes(query.value.trim())) query.value = "";
    updateSearch();
    refreshLeaveLinks();

    function seedTurn(text) {
      if ($("#thread-empty")) $("#thread-empty").hidden = true;
      appendOperator(text, new Date().toISOString());
      turns.push(text);
      appendCopilot(workspaceAnswer(text, selected, currentMode(), agent), text);
      lastQuery = text;
      const status = $("#thread-status");
      if (status) status.textContent = "Respuesta lista";
      updateEnd();
      refreshLeaveLinks();
    }

    function seedError(text) {
      appendOperator(text, new Date().toISOString());
      appendSendError(text);
      query.value = text;
      const status = $("#thread-status");
      if (status) status.textContent = "No se envió. Reintentar";
    }

    function openEnd() {
      const dialog = $("#end-dialog");
      if (!dialog) return;
      const current = lastQuery || query.value.trim();
      if (selected) {
        $("#end-lead").textContent = "Resumen propuesto. Nada se guarda hasta que elijas.";
        $("#end-summary").hidden = false;
        $("#end-summary").textContent = normalize(current) === SHIPPING_QUERY
          ? "Preguntó si se reembolsa el costo de envío original al devolver un pedido. Se le explicó que no, en devoluciones por cambio de opinión ni en devoluciones parciales."
          : (current ? `Preguntó: ${current}` : "No hay una consulta que resumir.");
        $("#end-save").hidden = false;
        $("#end-drop").hidden = false;
        $("#end-confirm").hidden = true;
      } else {
        $("#end-lead").textContent = "¿Confirmas que quieres terminar esta consulta?";
        $("#end-summary").hidden = true;
        $("#end-save").hidden = true;
        $("#end-drop").hidden = true;
        $("#end-confirm").hidden = false;
      }
      dialog.hidden = false;
      setDialogInert(true);
      $("#end-stay").focus();
    }

    function closeEnd() {
      const dialog = $("#end-dialog");
      if (!dialog || dialog.hidden) return;
      dialog.hidden = true;
      setDialogInert(false);
      $("#end-conversation")?.focus();
    }

    function closeHelp() {
      const dialog = $("#help-dialog");
      if (!dialog || dialog.hidden) return;
      dialog.hidden = true;
      setDialogInert(false);
      $("#help-open")?.focus();
    }

    $("#end-conversation")?.addEventListener("click", openEnd);
    $("#end-stay")?.addEventListener("click", closeEnd);
    $("#end-close")?.addEventListener("click", closeEnd);
    $("#end-save")?.addEventListener("click", () => { window.location.href = `inicio.html?${new URLSearchParams({ agente: agent, aviso: "resumen" })}`; });
    $("#end-drop")?.addEventListener("click", () => { window.location.href = `inicio.html?${new URLSearchParams({ agente: agent, aviso: "sin-guardar" })}`; });
    $("#end-confirm")?.addEventListener("click", () => { window.location.href = `inicio.html?${new URLSearchParams({ agente: agent, aviso: "consulta" })}`; });
    $("#help-open")?.addEventListener("click", () => {
      const dialog = $("#help-dialog");
      if (!dialog) return;
      dialog.hidden = false;
      setDialogInert(true);
      $("#help-title").focus();
    });
    $("#help-close")?.addEventListener("click", closeHelp);
    $("#help-close-action")?.addEventListener("click", closeHelp);
    $("#source-close")?.addEventListener("click", closeSource);
    $("#source-back")?.addEventListener("click", closeSource);
    document.addEventListener("keydown", event => {
      const help = $("#help-dialog");
      const endDialog = $("#end-dialog");
      const source = $("#source-dialog");
      const openDialog = [help, endDialog, source].find(dialog => dialog && !dialog.hidden);
      if (openDialog) {
        if (event.key === "Escape") {
          event.preventDefault();
          if (openDialog === help) closeHelp();
          else if (openDialog === endDialog) closeEnd();
          else closeSource();
          return;
        }
        if (event.key !== "Tab") return;
        const focusable = [...openDialog.querySelectorAll("button, a[href]")].filter(element => !element.disabled && !element.hidden);
        const first = focusable[0];
        const last = focusable.at(-1);
        if (!first || !last) return;
        if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
        else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
        return;
      }
      if (event.key === "Escape") closeDrawers();
    });
  }

  const CATEGORY = {
    returns: ["Devoluciones", "arrow-back-up", "secondary"], purchase: ["Proceso de compra", "shopping-bag", "info"],
    shipping: ["Envíos y entrega", "truck-delivery", "primary"], discounts: ["Descuentos y promociones", "discount", "accent"],
    loyalty: ["Programa de fidelidad", "sparkles", "secondary"], product: ["Producto", "package", "secondary"],
    payments: ["Pagos", "book-2", "info"], orders: ["Pedidos", "book-2", "info"],
    gift_cards: ["Tarjetas de regalo", "book-2", "neutral"], product_safety: ["Uso y seguridad", "book-2", "neutral"],
    product_ingredients: ["Ingredientes", "package", "secondary"], product_availability: ["Disponibilidad", "package", "neutral"],
    customer_care: ["Atención al cliente", "users", "info"], privacy: ["Privacidad", "book-2", "neutral"],
    security: ["Seguridad", "book-2", "neutral"], terms: ["Términos", "book-2", "neutral"], accessibility: ["Accesibilidad", "users", "info"]
  };

  function scoreCollection(items, query, mode) {
    const stop = new Set(["para", "como", "cuando", "sobre", "esta", "este", "esto", "tengo", "puedo", "hacer", "wellmart", "quiero", "debo", "donde", "cuanto", "cuanta", "unos", "unas", "del", "las", "los", "que", "con", "por", "una", "uno", "the"]);
    const tokens = normalize(query).split(" ").filter(token => token.length > 2 && !stop.has(token));
    const q = normalize(query);
    const boosts = { returns: 0, shipping: 0, purchase: 0, payments: 0, loyalty: 0, discounts: 0, product: 0 };
    if (/devol|reembols|regres/.test(q)) boosts.returns += 7;
    if (/envio|entrega|paquete|guia|transito/.test(q)) boosts.shipping += 5;
    if (/pago|pagar|tarjeta|paypal/.test(q)) { boosts.payments += 6; boosts.purchase += 3; }
    if (/punto|fidel|aura/.test(q)) boosts.loyalty += 6;
    if (/promo|descuento|cupon/.test(q)) boosts.discounts += 6;
    if (/ingrediente|crema|fragancia|vela|difusor/.test(q)) boosts.product += 5;
    const featured = {
      "FAQ-DEVO-009": /costo envio original|reembolsan.*envio|devolucion/.test(q) ? 24 : 0,
      "FAQ-DEVO-001": /tiempo|plazo|devol/.test(q) ? 14 : 0,
      "FAQ-COMP-006": /combinar.*metodo|dos metodos|pago/.test(q) ? 18 : 0,
      "POL-DEVO-002#5": /devol|reembols/.test(q) ? 22 : 0,
      "POL-DEVO-001#6": /costo envio|reembols/.test(q) ? 20 : 0,
      "POL-ENVI-004#1": /transito|retras|vencid/.test(q) ? 24 : 0
    };
    const scored = items.map((item, index) => {
      const haystack = normalize(`${item.title} ${item.fragment} ${item.keywords || ""} ${item.subcategory || ""}`);
      const matches = tokens.filter(token => haystack.includes(token)).length;
      const categoryBoost = boosts[item.category] || (item.category === "product_ingredients" ? boosts.product : 0);
      const bonus = featured[item.id] || 0;
      const deterministic = ((index * 17) % 13) / 100;
      const text = Math.min(9.99, 1.2 + matches * 0.58 + categoryBoost * 0.28 + bonus * 0.15 + deterministic);
      const semantic = Math.min(0.99, 0.42 + matches * 0.018 + categoryBoost * 0.035 + bonus * 0.008 + deterministic);
      return { ...item, text, semantic, matches, textRank: 0, semanticRank: 0, combined: 0 };
    });
    const textMatches = scored.filter(item => item.matches > 0).sort((a, b) => b.text - a.text || a.id.localeCompare(b.id));
    const semanticMatches = [...scored].sort((a, b) => b.semantic - a.semantic || a.id.localeCompare(b.id)).slice(0, 50);
    textMatches.forEach((item, index) => { item.textRank = index + 1; });
    semanticMatches.forEach((item, index) => { item.semanticRank = index + 1; });
    if (mode === "texto") return textMatches;
    if (mode === "semantica") return semanticMatches;
    const union = new Map();
    [...textMatches, ...semanticMatches].forEach(item => union.set(item.id, item));
    const hybrid = [...union.values()];
    hybrid.forEach(item => {
      item.combined = (item.textRank ? 1 / (60 + item.textRank) : 0) + (item.semanticRank ? 1 / (60 + item.semanticRank) : 0);
    });
    return hybrid.filter(item => item.combined > 0);
  }

  const SHIPPING_QUERY = normalize(DEFAULT_QUERY);
  const priorTurns = [];
  let toastTimer = 0;
  let citeTrigger = null;

  function findFaq(id) {
    return window.WM_DATOS.faqs.find(item => item.id === id);
  }

  function findPolicy(id, section) {
    return window.WM_DATOS.policies.find(item => item.id === `${id}#${section}`);
  }

  function faqRecord(id) {
    return window.WM_FUENTES?.faqs?.[id] || {};
  }

  function policyRecord(id) {
    return window.WM_FUENTES?.policies?.[id] || {};
  }

  function sourceFromFaq(faq) {
    const record = faqRecord(faq.id);
    return {
      kind: "faq",
      key: faq.id,
      label: faq.id,
      title: faq.title,
      identifier: faq.id,
      fragment: record.answer || faq.fragment,
      conditions: record.conditions || "",
      exceptions: record.exceptions || "",
      type: "Pregunta frecuente",
      language: record.language || "",
      verified: faq.lastVerified,
      status: faq.status || "Vigente"
    };
  }

  function sourceFromPolicy(policy) {
    const identifier = policy.id.split("#")[0];
    const record = policyRecord(identifier);
    return {
      kind: "policy",
      key: policy.id,
      label: policy.display,
      title: policy.policyName,
      identifier,
      section: `sección ${policy.section}`,
      fragment: policy.fragment,
      type: "Política",
      version: record.version || "",
      market: record.market || "",
      language: record.language || "",
      verified: policy.lastVerified,
      status: policy.status || "Vigente"
    };
  }

  function citeLink(source) {
    return `<a class="cite" href="#fuente-${escapeHtml(source.key)}" data-cite="${escapeHtml(source.key)}">${icon("book-2", "icon-sm")}<span>${escapeHtml(source.label)}</span>${icon("chevron-right", "icon-sm")}</a>`;
  }

  function maskedFolio(folio) {
    const value = String(folio || "").toUpperCase();
    return `${value.slice(0, 3)}••${value.slice(-2)}`;
  }

  function traceMarkup(sources, query, options = {}) {
    const when = options.at || new Date().toISOString();
    const stamp = formatMexico(when);
    const found = query.match(/WM-\d{4}/i);
    const folio = options.tool?.hideFolio ? "" : (options.tool?.folio || (found ? found[0] : "")).toUpperCase();
    const result = options.tool?.result || (folio ? "sin resultados" : "");
    const folioText = folio ? ` Folio ${maskedFolio(folio)}.` : "";
    const tool = folio || options.tool
      ? `<li><span class="aux">${escapeHtml(stamp)}</span><span>${icon("tool", "icon-sm")}Herramienta usada: consulta de pedido.${escapeHtml(folioText)} ${escapeHtml(result)}.</span></li>`
      : "";
    const memory = priorTurns.length
      ? "Memoria consultada. Alcance: historial de esta conversación."
      : "Sin memoria previa disponible.";
    const links = sources.map(source => citeLink(source)).join("");
    const verified = sources[0] ? formatDate(sources[0].verified) : "";
    const consulted = sources.length
      ? `<li><span class="aux">${escapeHtml(stamp)}</span><span>${icon("book-2", "icon-sm")}Fuentes consultadas</span><div class="source-list">${links}</div></li>
      <li><span class="aux">${escapeHtml(stamp)}</span><span>${icon("circle-check", "icon-sm")}Vigencia comprobada. Última verificación: ${escapeHtml(verified)}.</span></li>`
      : "";
    return `<details class="trace"><summary>${icon("chevron-right")}Cómo se obtuvo la respuesta</summary><ol>
      <li><span class="aux">${escapeHtml(stamp)}</span><span>${icon("brain", "icon-sm")}${escapeHtml(memory)}</span></li>
      ${tool}
      ${consulted}
    </ol></details>`;
  }

  function answerCard({ query, title, body, plain, sources, at, tool }) {
    const when = at || new Date().toISOString();
    const fromOrder = !sources.length && tool;
    const badge = fromOrder
      ? `${icon("package", "icon-sm")}Respuesta con datos del pedido`
      : `${icon("sparkles", "icon-sm")}Respuesta generada con fuentes`;
    const head = `<header class="copilot-head"><h2>${escapeHtml(title)}</h2><span class="copilot-mark">${icon("sparkles")}ROC</span><time datetime="${when}">${escapeHtml(formatMexico(when))}</time><span class="badge badge-secondary">${badge}</span></header>`;
    return `<article class="copilot-card" data-turn="done" data-query="${escapeHtml(query)}">${head}${body}<div class="copilot-actions"><button class="btn btn-secondary" type="button" data-copy="respuesta">${icon("copy")}Copiar respuesta</button></div><p class="copy-error" hidden>No se pudo copiar. Selecciona el resumen manualmente.</p><p class="plain-copy" aria-hidden="true">${escapeHtml(plain)}</p>${traceMarkup(sources, query, { at: when, tool })}</article>`;
  }

  function shippingAnswer(query, options = {}) {
    const faq = findFaq("FAQ-DEVO-009");
    const policy = findPolicy("POL-DEVO-007", 4);
    const route = findPolicy("POL-ATEN-002", 3);
    const faqSource = sourceFromFaq(faq);
    const policySource = sourceFromPolicy(policy);
    const routeSource = sourceFromPolicy(route);
    const sources = [faqSource, policySource, routeSource];
    const direct = faqSource.fragment;
    const partial = "Debido a que el flete inicial no se reintegra en esos casos, el pago original figura como parcialmente reembolsado incluso si devolviste todas las unidades por cambio de opinión.";
    const damaged = "Si todas las unidades de un pedido con envío resultaron afectadas por defecto, producto equivocado o daño en tránsito y se solicita recuperar también el envío inicial, ese ajuste de flete se escala a Supervisión de Operaciones y Reembolsos en supervision@wellmart.example, con respuesta en 2 días hábiles.";
    const condition = faqSource.conditions;
    const body = `<div><p>${escapeHtml(direct)}</p>${citeLink(faqSource)}</div>
      <div class="copilot-extra" hidden>
        <section><h3>Detalles</h3><p>${escapeHtml(partial)}</p>${citeLink(faqSource)}<p>${escapeHtml(damaged)}</p>${citeLink(faqSource)}${citeLink(policySource)}${citeLink(routeSource)}</section>
        <section><h3>Condiciones o límites</h3><p>${escapeHtml(condition)}</p>${citeLink(faqSource)}</section>
        <section><h3>Fuentes</h3><div class="source-list">${sources.map(citeLink).join("")}</div></section>
      </div>
      <button class="btn btn-tertiary" type="button" data-more aria-expanded="false"><span>Ver más</span></button>`;
    const plain = `${direct}\nFuente: ${faqSource.label}\n\n${partial}\nFuente: ${faqSource.label}\n\n${damaged}\nFuente: ${faqSource.label}; ${policySource.label}; ${routeSource.label}\n\n${condition}\nFuente: ${faqSource.label}`;
    return answerCard({ query, title: "Respuesta del copiloto", body, plain, sources, at: options.at });
  }

  function isLateOrder(order) {
    const ship = order.shipment || {};
    return order.status === "enviada" && Boolean(ship.shipped && ship.estimated && ship.carrier && ship.guide && !ship.delivered);
  }

  function orderSentence(order) {
    const ship = order.shipment || {};
    if (order.delivery === "mostrador" && order.store) return `Se entregó en el mostrador de ${order.store.name}.`;
    if (order.status === "recibida" && !ship.shipped) {
      return ship.estimated
        ? `Está recibido y todavía no se envía. Su entrega estimada es el ${formatDate(ship.estimated)}.`
        : "Está recibido y todavía no se envía.";
    }
    if (ship.delivered && ship.carrier && ship.guide) {
      const units = (order.returns || []).reduce((sum, item) => sum + Number(item.qty || 0), 0);
      const returned = units === 1 ? " Se devolvió 1 unidad." : units > 1 ? ` Se devolvieron ${units} unidades.` : "";
      return `Se entregó el ${formatDate(ship.delivered)}. Lo llevó ${ship.carrier}, con la guía ${ship.guide}.${returned}`;
    }
    return "No tengo información suficiente para describir ese pedido.";
  }

  function delayedOrderAnswer(query, order, options = {}) {
    const policy = findPolicy("POL-ENVI-004", 1);
    const source = sourceFromPolicy(policy);
    const ship = order.shipment;
    const direct = `Va retrasado: salió el ${formatDate(ship.shipped)} con ${ship.carrier}, guía ${ship.guide}, su entrega estimada era el ${formatDate(ship.estimated)} y no tiene entrega registrada.`;
    const link = options.orderHref ? `<p><a class="btn btn-secondary" href="${escapeHtml(options.orderHref)}">Ver pedido</a></p>` : "";
    const body = `<div><p>${escapeHtml(direct)}</p></div><section><h3>Qué hacer</h3><p>${escapeHtml(source.fragment)}</p>${citeLink(source)}</section>${link}<section><h3>Fuentes</h3><div class="source-list">${citeLink(source)}</div></section>`;
    const plain = `${direct}\n\n${source.fragment}\nFuente: ${source.label}`;
    return answerCard({ query, title: "Respuesta del copiloto", body, plain, sources: [source], at: options.at, tool: { folio: order.folio, result: "1 pedido encontrado" } });
  }

  function orderStatusAnswer(query, order, options = {}) {
    if (isLateOrder(order)) return delayedOrderAnswer(query, order, options);
    const direct = orderSentence(order);
    const link = options.orderHref ? `<p><a class="btn btn-secondary" href="${escapeHtml(options.orderHref)}">Ver pedido</a></p>` : "";
    const body = `<div><p>${escapeHtml(direct)}</p></div>${link}`;
    return answerCard({ query, title: "Respuesta del copiloto", body, plain: direct, sources: [], at: options.at, tool: { folio: order.folio, result: "1 pedido encontrado" } });
  }

  function generalOrderNotice(query, folio, options = {}) {
    const search = new URLSearchParams({ folio, consulta: query });
    if (options.modo) search.set("modo", options.modo);
    if (options.agente) search.set("agente", options.agente);
    return `<div class="alert alert-info" role="status" data-turn="done" data-query="${escapeHtml(query)}">${icon("info-circle")}<div><strong class="alert-title">Identifica al cliente para consultar un pedido</strong><p>En una consulta general no puedo ver pedidos. Busca al cliente con el folio y vuelve a preguntar.</p><a class="btn btn-secondary" href="inicio.html?${search}">Identificar al cliente</a></div></div>`;
  }

  function orderMissingAnswer(query, folio, identified) {
    const text = identified
      ? "No encontré ese pedido entre los del cliente identificado."
      : `No tengo información suficiente para confirmar el estado del pedido ${folio}.`;
    const tool = identified ? { hideFolio: true, result: "sin resultados" } : { folio, result: "sin resultados" };
    return `<div class="alert alert-warning" role="status" data-turn="done" data-query="${escapeHtml(query)}">${icon("info-circle")}<div><strong class="alert-title">No tengo información suficiente</strong><p>${escapeHtml(text)}</p><button class="btn btn-secondary" type="button" data-reformulate>Reformular la consulta</button></div></div>${traceMarkup([], query, { tool })}`;
  }

  function storeReturnAnswer(query, options = {}) {
    const policy = findPolicy("POL-DEVO-003", 4);
    const source = sourceFromPolicy(policy);
    const body = `<div><p>${escapeHtml(source.fragment)}</p>${citeLink(source)}</div><section><h3>Fuentes</h3><div class="source-list">${citeLink(source)}</div></section>`;
    const plain = `${source.fragment}\nFuente: ${source.label}`;
    return answerCard({ query, title: "Respuesta del copiloto", body, plain, sources: [source], at: options.at });
  }

  function faqAnswer(query, faq, options = {}) {
    const source = sourceFromFaq(faq);
    const body = `<div><p>${escapeHtml(faq.fragment)}</p>${citeLink(source)}</div><section><h3>Fuentes</h3><div class="source-list">${citeLink(source)}</div></section>`;
    const plain = `${faq.fragment}\nFuente: ${source.label}`;
    return answerCard({ query, title: "Respuesta del copiloto", body, plain, sources: [source], at: options.at });
  }

  function insufficientMarkup(query) {
    return `<div class="alert alert-warning" role="status" data-turn="done" data-query="${escapeHtml(query)}">${icon("info-circle")}<div><strong class="alert-title">No tengo información suficiente</strong><p>No tengo información suficiente para confirmar “${escapeHtml(query)}”. Las fuentes consultadas no documentan una respuesta en las preguntas frecuentes.</p><button class="btn btn-secondary" type="button" data-reformulate>Reformular la consulta</button></div></div>`;
  }

  function escalationMarkup(query) {
    const faq = findFaq("FAQ-DEVO-009");
    const policy = findPolicy("POL-DEVO-007", 4);
    const route = findPolicy("POL-ATEN-002", 3);
    const sources = [sourceFromFaq(faq), sourceFromPolicy(policy), sourceFromPolicy(route)];
    const folio = query.match(/WM-\d{4}/i);
    const related = folio ? folio[0] : "No registrado";
    const summary = [
      `Consulta: ${query}`,
      `Pedido relacionado: ${related}`,
      "Datos comprobados: la consulta indica que todas las unidades llegaron dañadas y que el cliente pide también el envío inicial. FAQ-DEVO-009 y POL-DEVO-007, sección 4, documentan que ese ajuste se escala.",
      "Motivo: todas las unidades de un pedido con envío resultaron afectadas y se solicita recuperar el costo de envío inicial.",
      "Destino: Supervisión de Operaciones y Reembolsos, supervision@wellmart.example, respuesta en 2 días hábiles.",
      "Fuentes: FAQ-DEVO-009; POL-DEVO-007, sección 4; POL-ATEN-002, sección 3",
      "Datos que faltan: importes cobrados y estado de la devolución."
    ].join("\n");
    return `<div class="alert alert-warning" role="status" data-turn="done" data-query="${escapeHtml(query)}">${icon("arrow-up-right")}<div>
      <strong class="alert-title">Este caso debe escalarse</strong>
      <p>Este caso debe escalarse porque todas las unidades de un pedido con envío resultaron afectadas y se solicita recuperar el costo de envío inicial. No confirmes al cliente una excepción, plazo o importe que no conste en las fuentes.</p>
      <p><strong>Motivo.</strong> Todas las unidades llegaron dañadas y el cliente pide también el envío inicial.</p>
      <p><strong>Datos comprobados.</strong> La consulta describe ese caso. Las fuentes documentan el escalamiento de ese ajuste de flete.</p>
      <p><strong>Destino.</strong> Supervisión de Operaciones y Reembolsos, supervision@wellmart.example, respuesta en 2 días hábiles.</p>
      <p><strong>Siguiente paso.</strong> Copia el resumen y no confirmes el reembolso del envío inicial.</p>
      <p><strong>Fuentes.</strong></p>
      <div class="source-list">${sources.map(citeLink).join("")}</div>
      <div class="escalation-summary"><h3>Resumen para escalar</h3><p class="plain-copy" aria-hidden="true">${escapeHtml(summary)}</p><p>${escapeHtml(summary).replaceAll("\n", "<br>")}</p></div>
      <div class="copilot-actions"><button class="btn btn-primary" type="button" data-copy="resumen">${icon("copy")}Copiar resumen para escalar</button><button class="btn btn-secondary" type="button" data-see-sources>Ver fuentes</button></div>
      <p class="copy-error" hidden>No se pudo copiar. Selecciona el resumen manualmente.</p>
    </div></div>`;
  }

  function isEscalationQuery(query) {
    const text = normalize(query);
    return text.includes("todas las unidades") && (text.includes("danad") || text.includes("dano")) && text.includes("envio");
  }

  function showToast(message) {
    const toast = $("#toast");
    if (!toast) return;
    toast.hidden = false;
    toast.innerHTML = `${icon("circle-check")}<p>${escapeHtml(message)}</p>`;
    clearTimeout(toastTimer);
    const hide = () => { toast.hidden = true; };
    const arm = () => { clearTimeout(toastTimer); toastTimer = window.setTimeout(hide, 6000); };
    arm();
    toast.onmouseenter = () => clearTimeout(toastTimer);
    toast.onmouseleave = arm;
    toast.onfocusin = () => clearTimeout(toastTimer);
    toast.onfocusout = arm;
  }

  function setDialogInert(active) {
    document.body.classList.toggle("dialog-open", active);
    const main = $("main");
    const topbar = $(".topbar");
    if (main) main.inert = active;
    if (topbar) topbar.inert = active;
    const nav = $(".app-nav");
    const toggle = $(".nav-toggle");
    if (nav) nav.inert = active;
    if (toggle) toggle.inert = active;
  }

  function openSource(key, trigger) {
    const faq = findFaq(key);
    const policy = key.includes("#") ? window.WM_DATOS.policies.find(item => item.id === key) : null;
    const source = faq ? sourceFromFaq(faq) : policy ? sourceFromPolicy(policy) : null;
    const dialog = $("#source-dialog");
    if (!source || !dialog) return;
    citeTrigger = trigger;
    $("#source-dialog-title").textContent = source.title;
    $("#source-identifier").textContent = source.kind === "policy"
      ? `${source.identifier}, ${source.section}.`
      : `${source.identifier}.`;
    const passages = source.kind === "faq"
      ? [["Respuesta", source.fragment], ["Condiciones", source.conditions], ["Excepciones", source.exceptions]].filter(([, text]) => text)
      : [["", source.fragment]];
    $("#source-fragment").innerHTML = passages.map(([label, text]) => `${label ? `<h3>${escapeHtml(label)}</h3>` : ""}<blockquote class="source-fragment">${escapeHtml(text)}</blockquote>`).join("");
    const vigencia = source.status === "Vigente"
      ? `<span class="badge badge-success">${icon("circle-check", "icon-sm")}Vigente</span>`
      : escapeHtml(source.status);
    const rows = [["Tipo", escapeHtml(source.type)]];
    if (source.kind === "policy") {
      if (source.version) rows.push(["Versión", escapeHtml(source.version)]);
      if (source.market) rows.push(["Mercado", escapeHtml(source.market)]);
    }
    if (source.language) rows.push(["Idioma", escapeHtml(source.language)]);
    rows.push(["Última verificación", escapeHtml(formatDate(source.verified))], ["Vigencia", vigencia]);
    $("#source-meta").innerHTML = rows.map(([label, value]) => `<div><dt>${label}</dt><dd>${value}</dd></div>`).join("");
    dialog.hidden = false;
    setDialogInert(true);
    $("#source-dialog-title").focus();
  }

  function closeSource() {
    const dialog = $("#source-dialog");
    if (!dialog || dialog.hidden) return;
    dialog.hidden = true;
    setDialogInert(false);
    const trigger = citeTrigger;
    citeTrigger = null;
    trigger?.focus();
  }

  function initResults() {
    let mode = MODE_NAMES[params.get("modo")] ? params.get("modo") : "hibrida";
    const requested = params.get("estado") || "normal";
    const copilotStates = { generando: "generando", escalamiento: "escalamiento", "error-copiloto": "error", insuficiente: "insuficiente" };
    let copilotMode = copilotStates[requested] || "respuesta";
    let status = copilotStates[requested] ? "normal" : requested;
    if (requested === "terminar") status = "normal";
    let memoryChoice = "";
    if (requested === "insuficiente") status = "sin-faqs";
    let scored = { faqs: [], policies: [] };
    const listState = {
      faqs: { page: 1, size: 10, order: "default" },
      policies: { page: 1, size: 10, order: "default" }
    };
    const queryInput = $("#results-query");
    const modeSelect = $("#results-mode");
    const grid = $("#results-grid");
    const feedback = $("#results-feedback");
    const query = params.has("consulta") ? params.get("consulta") : "";
    const general = params.get("general") === "1" || !params.get("cliente");
    const client = general ? null : CLIENTS.find(item => item.id === params.get("cliente")) || null;
    const agent = params.get("agente") || "María López";
    $(".agent-name").textContent = agent;
    queryInput.value = query;
    modeSelect.value = mode;

    function updateBackLink() {
      const back = new URLSearchParams({ modo: modeSelect.value, agente: agent });
      if (client) back.set("cliente", client.id); else back.set("general", "1");
      copyTurns(back);
      $("#back-home").href = `inicio.html?${back}`;
      renderClientContext();
    }
    updateBackLink();
    function renderClientContext() {
      if (!client) {
        $("#result-client-context").innerHTML = `<p class="client-context">${icon("world")}<strong>Consulta general</strong><span>Sin cliente identificado</span></p>`;
        return;
      }
      const orders = copyTurns(new URLSearchParams({ cliente: client.id, origen: "resultados", consulta: queryInput.value.trim(), modo: modeSelect.value, agente: agent }));
      $("#result-client-context").innerHTML = `<div class="client-context">${icon("user")}<strong>Consulta para ${escapeHtml(client.name)}</strong><span class="mono">${clientNumber(client.id)}</span><a class="btn btn-secondary" data-icon="package" href="pedidos.html?${orders}">Ver pedidos</a></div>`;
      hydrateIcons($("#result-client-context"));
    }
    renderClientContext();

    function updateModeHelp() {
      $("#results-mode-help").textContent = MODE_HELP[modeSelect.value];
    }

    function updateOrderOptions(key) {
      const select = $(`#${key}-order`);
      const current = listState[key].order;
      const options = mode === "hibrida"
        ? [["default", "Puntaje combinado: mayor a menor"], ["textRank", "Posición en búsqueda de texto"], ["semanticRank", "Posición en búsqueda semántica"]]
        : [["default", "Relevancia: mayor a menor"], ["asc", "Relevancia: menor a mayor"]];
      select.innerHTML = options.map(([value, label]) => `<option value="${value}" ${current === value ? "selected" : ""}>${label}</option>`).join("");
      if (!options.some(([value]) => value === current)) listState[key].order = "default";
      select.value = listState[key].order;
    }

    function sortedItems(key) {
      const items = [...scored[key]];
      const order = listState[key].order;
      if (mode === "hibrida" && order === "textRank") return items.sort((a, b) => (a.textRank || 9999) - (b.textRank || 9999) || b.combined - a.combined);
      if (mode === "hibrida" && order === "semanticRank") return items.sort((a, b) => (a.semanticRank || 9999) - (b.semanticRank || 9999) || b.combined - a.combined);
      if (mode === "hibrida") return items.sort((a, b) => b.combined - a.combined || a.id.localeCompare(b.id));
      const field = mode === "texto" ? "text" : "semantic";
      return items.sort((a, b) => order === "asc" ? a[field] - b[field] : b[field] - a[field]);
    }

    function relevance(item) {
      if (mode === "texto") return `<div class="relevance"><strong>Puntaje de texto: ${item.text.toFixed(2)}</strong><span>Una cifra mayor indica más relevancia por palabras.</span></div>`;
      if (mode === "semantica") return `<div class="relevance"><strong>Similitud: ${item.semantic.toFixed(2)}</strong><span>Entre 0 y 1; una cifra mayor indica más cercanía de significado.</span></div>`;
      const textOrigin = item.textRank ? `Texto: posición ${item.textRank}` : "No apareció en la búsqueda de texto";
      const semanticOrigin = item.semanticRank ? `Semántica: posición ${item.semanticRank}` : "No apareció en la búsqueda semántica";
      const only = !item.textRank ? " Resultado proveniente solo de la búsqueda semántica." : !item.semanticRank ? " Resultado proveniente solo de la búsqueda de texto." : "";
      return `<div class="relevance"><strong>Puntaje combinado: ${item.combined.toFixed(4)}</strong><span>${textOrigin} · ${semanticOrigin}.${only}</span></div>`;
    }

    function resultCard(item, key) {
      const [category, categoryIcon, badge] = CATEGORY[item.category] || [item.subcategory || "General", "book-2", "neutral"];
      return `<li><article class="result-card" id="resultado-${escapeHtml(item.id).replace(/[^a-zA-Z0-9_-]/g, "-")}"><div class="between"><span class="mono">${escapeHtml(key === "policies" ? item.display : item.id)}</span><span class="badge badge-${badge}">${icon(categoryIcon, "icon-sm")}${escapeHtml(category)}</span></div><h3><button class="result-title" type="button" data-cite="${escapeHtml(item.id)}" data-back="resultados">${escapeHtml(item.title)}</button></h3><p class="result-fragment">${escapeHtml(item.fragment.slice(0, 120))}${item.fragment.length > 120 ? "…" : ""}</p>${relevance(item)}<footer class="result-footer"><span class="source-state">${icon("circle-check", "icon-sm")}Vigente</span><span class="aux">Última verificación: <time datetime="${item.lastVerified}">${formatDate(item.lastVerified)}</time></span></footer></article></li>`;
    }

    function renderCollection(key) {
      const all = sortedItems(key);
      const state = listState[key];
      const pages = Math.max(1, Math.ceil(all.length / state.size));
      state.page = Math.min(state.page, pages);
      const start = (state.page - 1) * state.size;
      const visible = all.slice(start, start + state.size);
      $(`#${key}-count`).textContent = all.length ? `${all.length} resultados · ${MODE_NAMES[mode]}` : `Sin resultados · ${MODE_NAMES[mode]}`;
      if (!all.length) {
        const alternative = mode === "hibrida" ? "texto" : "hibrida";
        $(`#${key}-content`).innerHTML = emptyState("Sin resultados", `No encontramos resultados para “${queryInput.value.trim()}” en modo ${MODE_NAMES[mode]}. Prueba otro modo o reformula la consulta.`, "search", `<button class="btn btn-secondary" type="button" data-alternative="${alternative}" data-icon="refresh">Probar modo ${MODE_NAMES[alternative]}</button>`);
        hydrateIcons($(`#${key}-content`));
        $(`[data-alternative]`, $(`#${key}-content`)).addEventListener("click", event => {
          mode = event.currentTarget.dataset.alternative;
          modeSelect.value = mode;
          status = "normal";
          copilotMode = "respuesta";
          runSearch(false);
        });
        return;
      }
      $(`#${key}-content`).innerHTML = `<ol class="result-list">${visible.map(item => resultCard(item, key)).join("")}</ol>${pagination({ page: state.page, size: state.size, total: all.length, prefix: key })}`;
    }

    function renderAll() {
      ["faqs", "policies"].forEach(key => { updateOrderOptions(key); renderCollection(key); });
    }

    function archiveCurrent() {
      const card = $("#copilot [data-turn='done']");
      if (!card) return;
      const clone = card.cloneNode(true);
      clone.removeAttribute("id");
      clone.querySelectorAll("[id]").forEach(element => element.removeAttribute("id"));
      clone.querySelectorAll(".copilot-extra").forEach(element => { element.hidden = true; });
      clone.querySelectorAll("[data-more]").forEach(element => {
        element.setAttribute("aria-expanded", "false");
        const label = element.querySelector("span");
        if (label) label.textContent = "Ver más";
      });
      priorTurns.push({ query: card.dataset.query || "", html: clone.outerHTML });
      const prior = $("#prior-section");
      prior.hidden = false;
      $("#prior-list").innerHTML = priorTurns.map(turn => `<details class="prior-item"><summary>${icon("chevron-right")}<span>${escapeHtml(turn.query)}</span></summary><div class="prior-body">${turn.html}</div></details>`).join("");
    }

    function memoryProposal(query) {
      if (!client || normalize(query) !== MEMORY_QUERY || copilotMode !== "respuesta") return "";
      if (memoryChoice === "recordar") return `<div class="alert alert-success" id="memory-confirm" tabindex="-1" role="status">${icon("circle-check")}<div><strong class="alert-title">Dato recordado</strong><p>Prefiere devolver en la tienda.</p></div></div>`;
      if (memoryChoice === "descartar") return `<div class="alert alert-info" id="memory-confirm" tabindex="-1" role="status">${icon("info-circle")}<div><strong class="alert-title">Dato descartado</strong><p>No se guardó nada del cliente.</p></div></div>`;
      return `<section class="memory-proposal" aria-labelledby="memory-title"><h3 id="memory-title">¿Recordar esto del cliente?</h3><p>Prefiere devolver en la tienda.</p><div class="cluster"><button class="btn btn-primary" type="button" data-memory="recordar">Recordar</button><button class="btn btn-secondary" type="button" data-memory="descartar">Descartar</button></div></section>`;
    }

    function proposedSummary(query) {
      if (normalize(query) === SHIPPING_QUERY) return "Preguntó si se reembolsa el costo de envío original al devolver un pedido. Se le explicó que no, en devoluciones por cambio de opinión ni en devoluciones parciales.";
      return `Preguntó: ${query}`;
    }

    function closeEnd(restore = true) {
      const dialog = $("#end-dialog");
      if (!dialog || dialog.hidden) return;
      dialog.hidden = true;
      setDialogInert(false);
      if (restore) $("#end-conversation")?.focus();
    }

    function finishConversation(kind) {
      window.location.href = `inicio.html?${new URLSearchParams({ agente: agent, aviso: kind })}`;
    }

    function openEnd() {
      const dialog = $("#end-dialog");
      if (!dialog) return;
      const current = queryInput.value.trim();
      if (client) {
        $("#end-lead").textContent = "Resumen propuesto. Nada se guarda hasta que elijas.";
        $("#end-summary").hidden = false;
        $("#end-summary").textContent = proposedSummary(current);
        $("#end-save").hidden = false;
        $("#end-drop").hidden = false;
        $("#end-confirm").hidden = true;
      } else {
        $("#end-lead").textContent = "¿Confirmas que quieres terminar esta consulta?";
        $("#end-summary").hidden = true;
        $("#end-save").hidden = true;
        $("#end-drop").hidden = true;
        $("#end-confirm").hidden = false;
      }
      dialog.hidden = false;
      setDialogInert(true);
      $("#end-stay").focus();
    }

    function renderCopilot() {
      const region = $("#copilot");
      if (!region) return;
      const query = queryInput.value.trim();
      if (status === "error") { region.innerHTML = ""; return; }
      if (status === "cargando" && copilotMode !== "generando") { region.innerHTML = ""; return; }
      if (copilotMode === "generando") {
        region.innerHTML = `<article class="copilot-card" aria-busy="true"><h2>Respuesta del copiloto</h2><p class="loading-label">${icon("loader-2")}Consultando pedidos y fuentes…</p></article>`;
        return;
      }
      if (copilotMode === "error") {
        region.innerHTML = `<div class="alert alert-error" role="alert"><span>${icon("alert-circle")}</span><div><strong class="alert-title">No pudimos generar una respuesta</strong><p>No pudimos generar una respuesta. Tu consulta se conservó.</p><button class="btn btn-secondary" type="button" id="copilot-retry" data-icon="refresh">Reintentar</button></div></div>`;
        hydrateIcons(region);
        $("#copilot-retry").addEventListener("click", () => { copilotMode = "respuesta"; revealCopilot(); });
        return;
      }
      const faqs = scored.faqs || [];
      const folio = (query.match(/WM-\d{4}/i) || [])[0]?.toUpperCase() || "";
      const known = folio ? ORDERS.find(item => item.folio === folio) : null;
      if (copilotMode !== "insuficiente" && folio && !client) {
        region.innerHTML = generalOrderNotice(query, folio, { modo: modeSelect.value, agente: agent });
      } else if (copilotMode !== "insuficiente" && folio && known && known.clientId === client.id) {
        const orderHref = `pedidos.html?${new URLSearchParams({ cliente: client.id, pedido: known.folio, origen: "resultados", consulta: query, modo: modeSelect.value, agente: agent })}`;
        region.innerHTML = orderStatusAnswer(query, known, { orderHref });
      } else if (copilotMode !== "insuficiente" && folio) {
        region.innerHTML = orderMissingAnswer(query, folio, Boolean(client));
      } else if (copilotMode !== "insuficiente" && normalize(query) === MEMORY_QUERY) {
        region.innerHTML = storeReturnAnswer(query);
      } else if (copilotMode === "insuficiente" || !faqs.length) {
        region.innerHTML = insufficientMarkup(query);
        return;
      } else if (copilotMode === "escalamiento" || isEscalationQuery(query)) {
        region.innerHTML = escalationMarkup(query);
        return;
      } else if (normalize(query) === SHIPPING_QUERY) region.innerHTML = shippingAnswer(query);
      else region.innerHTML = faqAnswer(query, faqs[0]);
      region.insertAdjacentHTML("beforeend", memoryProposal(query));
      hydrateIcons(region);
      const requestedCite = params.get("cita");
      if (requestedCite && $("#source-dialog")?.hidden) {
        const trigger = document.querySelector(`#copilot [data-cite="${CSS.escape(requestedCite)}"]`);
        if (trigger) openSource(requestedCite, trigger);
      }
    }

    let answerTimer = 0;
    function revealCopilot() {
      clearTimeout(answerTimer);
      if (params.get("estado") === "generando" && copilotMode === "generando") {
        renderCopilot();
        return;
      }
      if (copilotMode === "error" || copilotMode === "escalamiento" || copilotMode === "insuficiente" || status === "error") {
        renderCopilot();
        return;
      }
      copilotMode = "generando";
      renderCopilot();
      answerTimer = window.setTimeout(() => {
        copilotMode = "respuesta";
        renderCopilot();
      }, 800);
    }

    function runSearch(withLoading = true) {
      mode = modeSelect.value;
      updateBackLink();
      updateModeHelp();
      listState.faqs.page = 1;
      listState.policies.page = 1;
      listState.faqs.order = "default";
      listState.policies.order = "default";
      feedback.innerHTML = "";
      grid.hidden = false;
      if (!queryInput.value.trim() && status !== "cargando" && status !== "error" && status !== "sin-faqs" && status !== "sin-politicas" && status !== "sin-resultados") {
        if ($("#retrieved-note")) $("#retrieved-note").hidden = true;
        const invite = emptyState("Escribe una consulta", "Las preguntas frecuentes y las políticas aparecen cuando buscas.", "search");
        $("#faqs-content").innerHTML = invite;
        $("#policies-content").innerHTML = invite;
        $("#faqs-count").textContent = "";
        $("#policies-count").textContent = "";
        return;
      }
      if ($("#retrieved-note")) $("#retrieved-note").hidden = false;
      status = withLoading ? "cargando" : status;
      if (status === "cargando") {
        $("#faqs-content").innerHTML = loadingState("Buscando preguntas frecuentes…", 3);
        $("#policies-content").innerHTML = loadingState("Buscando secciones de políticas…", 3);
        $("#faqs-count").textContent = "Cargando…";
        $("#policies-count").textContent = "Cargando…";
        renderCopilot();
        if (withLoading) window.setTimeout(() => { status = "normal"; copilotMode = "respuesta"; runSearch(false); }, 500);
        return;
      }
      if (status === "error") {
        grid.hidden = true;
        if ($("#retrieved-note")) $("#retrieved-note").hidden = true;
        feedback.innerHTML = alertBlock("error", "No pudimos completar la búsqueda", "Tu consulta y el modo elegido se conservaron. Inténtalo de nuevo.", "alert-circle", '<button class="btn btn-secondary" type="button" id="results-retry" data-icon="refresh">Reintentar</button>');
        hydrateIcons(feedback);
        $("#results-retry").addEventListener("click", () => { status = "cargando"; runSearch(false); window.setTimeout(() => { status = "normal"; copilotMode = "respuesta"; runSearch(false); }, 500); });
        renderCopilot();
        return;
      }
      scored = {
        faqs: status === "sin-faqs" || status === "sin-resultados" ? [] : scoreCollection(window.WM_DATOS.faqs, queryInput.value, mode),
        policies: status === "sin-politicas" || status === "sin-resultados" ? [] : scoreCollection(window.WM_DATOS.policies, queryInput.value, mode)
      };
      renderAll();
      revealCopilot();
    }

    queryInput.addEventListener("input", () => {
      queryInput.removeAttribute("aria-invalid");
      $("#results-query-error").hidden = true;
    });
    $("#results-form").addEventListener("submit", event => {
      event.preventDefault();
      if (!queryInput.value.trim()) {
        queryInput.setAttribute("aria-invalid", "true");
        const error = $("#results-query-error");
        error.innerHTML = `${icon("alert-circle", "icon-sm")}<span>Escribe una consulta para buscar en las fuentes.</span>`;
        error.hidden = false;
        queryInput.focus();
        return;
      }
      queryInput.removeAttribute("aria-invalid");
      $("#results-query-error").hidden = true;
      archiveCurrent();
      memoryChoice = "";
      status = "normal";
      copilotMode = "respuesta";
      runSearch(false);
    });
    modeSelect.addEventListener("change", () => { updateModeHelp(); });
    ["faqs", "policies"].forEach(key => {
      $(`#${key}-order`).addEventListener("change", event => { listState[key].order = event.target.value; listState[key].page = 1; renderCollection(key); event.target.focus({ preventScroll: true }); });
      $(`#${key}-size`).addEventListener("change", event => { listState[key].size = Number(event.target.value); listState[key].page = 1; renderCollection(key); event.target.focus({ preventScroll: true }); });
      $(`#${key}-content`).addEventListener("click", event => {
        const button = event.target.closest(`[data-${key}-page]`);
        if (!button || button.disabled) return;
        listState[key].page = Number(button.dataset[`${key}Page`]);
        renderCollection(key);
        focusListStart($(`#${key}-title`));
      });
    });
    document.addEventListener("click", async event => {
      const cite = event.target.closest("[data-cite]");
      if (cite) {
        event.preventDefault();
        const label = $("#source-back .back-label");
        if (label) label.textContent = "Volver a los resultados";
        openSource(cite.dataset.cite, cite);
        return;
      }
      const memory = event.target.closest("[data-memory]");
      if (memory) {
        memoryChoice = memory.dataset.memory;
        renderCopilot();
        $("#memory-confirm")?.focus();
        return;
      }
      const more = event.target.closest("[data-more]");
      if (more) {
        const extra = more.parentElement?.querySelector(".copilot-extra");
        if (!extra) return;
        const open = extra.hidden;
        extra.hidden = !open;
        more.setAttribute("aria-expanded", String(open));
        const label = more.querySelector("span");
        if (label) label.textContent = open ? "Ver menos" : "Ver más";
        return;
      }
      const copyButton = event.target.closest("[data-copy]");
      if (copyButton) {
        const root = copyButton.closest("[data-turn]");
        const plain = root?.querySelector(".plain-copy");
        const error = root?.querySelector(".copy-error");
        try {
          await navigator.clipboard.writeText(plain?.textContent || "");
          if (error) error.hidden = true;
          showToast(copyButton.dataset.copy === "resumen" ? "Resumen copiado." : "Respuesta copiada.");
        } catch {
          if (error) error.hidden = false;
        }
        return;
      }
      if (event.target.closest("[data-reformulate]")) queryInput.focus();
      if (event.target.closest("[data-see-sources]")) $("#copilot .cite")?.focus();
    });
    $("#source-close")?.addEventListener("click", closeSource);
    $("#source-back")?.addEventListener("click", closeSource);
    $("#end-conversation")?.addEventListener("click", openEnd);
    $("#end-stay")?.addEventListener("click", () => closeEnd(true));
    $("#end-close")?.addEventListener("click", () => closeEnd(true));
    $("#end-save")?.addEventListener("click", () => finishConversation("resumen"));
    $("#end-drop")?.addEventListener("click", () => finishConversation("sin-guardar"));
    $("#end-confirm")?.addEventListener("click", () => finishConversation("consulta"));
    document.addEventListener("keydown", event => {
      const endDialog = $("#end-dialog");
      if (endDialog && !endDialog.hidden) {
        if (event.key === "Escape") {
          event.preventDefault();
          closeEnd(true);
          return;
        }
        if (event.key !== "Tab") return;
        const focusable = [...endDialog.querySelectorAll("button, a[href]")].filter(element => !element.disabled && !element.hidden);
        const first = focusable[0];
        const last = focusable.at(-1);
        if (!first || !last) return;
        if (event.shiftKey && document.activeElement === first) {
          event.preventDefault();
          last.focus();
        } else if (!event.shiftKey && document.activeElement === last) {
          event.preventDefault();
          first.focus();
        }
        return;
      }
      const dialog = $("#source-dialog");
      if (!dialog || dialog.hidden) return;
      if (event.key === "Escape") {
        event.preventDefault();
        closeSource();
        return;
      }
      if (event.key !== "Tab") return;
      const focusable = [...dialog.querySelectorAll("button, a[href]")].filter(element => !element.disabled);
      const first = focusable[0];
      const last = focusable.at(-1);
      if (!first || !last) return;
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    });
    updateModeHelp();
    runSearch(false);
    if (params.get("estado") === "terminar") openEnd();
  }

  function originHref() {
    const origen = params.get("origen") || "inicio";
    const agente = params.get("agente") || "María López";
    const cliente = params.get("cliente") || "";
    if (origen === "resultados") {
      const search = new URLSearchParams({ agente });
      if (cliente) search.set("cliente", cliente);
      ["consulta", "modo"].forEach(key => { if (params.get(key)) search.set(key, params.get(key)); });
      copyTurns(search);
      return `resultados.html?${search}`;
    }
    if (origen === "conversacion") {
      const search = new URLSearchParams({ agente, cliente, conversacion: params.get("conversacion") || "1" });
      if (params.get("consulta")) search.set("consulta", params.get("consulta"));
      if (params.get("modo")) search.set("modo", params.get("modo"));
      copyTurns(search);
      return `conversacion.html?${search}`;
    }
    const search = new URLSearchParams({ agente });
    if (cliente) search.set("cliente", cliente); else search.set("general", "1");
    if (params.get("modo")) search.set("modo", params.get("modo"));
    copyTurns(search);
    return `inicio.html?${search}`;
  }

  function orderHref(folio) {
    const search = new URLSearchParams(window.location.search);
    search.delete("estado");
    if (folio) search.set("pedido", folio);
    else search.delete("pedido");
    return `pedidos.html?${search}`;
  }

  function copyValueButton(value, label, toast) {
    return `<button class="btn btn-secondary" type="button" data-copy-value="${escapeHtml(value)}" data-copy-toast="${escapeHtml(toast)}">${icon("copy")}${escapeHtml(label)}</button><p class="copy-error" hidden>No se pudo copiar. Selecciona el dato manualmente.</p>`;
  }

  function orderDetail(order) {
    const address = order.address
      ? `<p class="address-lines">${[...order.address.lines, `${order.address.locality}, ${order.address.postal}`, order.address.country].map(line => `<span>${escapeHtml(line)}</span>`).join("")}</p>`
      : `<p>No registrado</p>`;
    const lines = order.lines.map(line => `<tr><th scope="row">${escapeHtml(line.name)}</th><td class="mono">${escapeHtml(line.sku)}</td><td>${escapeHtml(line.size)}</td><td class="num">${line.qty}</td><td class="money">${formatMoney(line.unit)}</td><td class="money">${formatMoney(line.discount)}</td><td class="money">${formatMoney(line.amount)}</td></tr>`).join("");
    const payments = order.payments.map(payment => `<tr><td>${escapeHtml(PAY_METHOD[payment.method] || "No registrado")}</td><td>${stateBadge(PAYMENT_BADGE, payment.status)}</td><td class="money">${formatMoney(payment.amount)}</td><td>${payment.at ? escapeHtml(formatMexico(payment.at)) : "No registrado"}</td><td class="mono">${payment.reference ? escapeHtml(payment.reference) : "No registrado"}</td></tr>`).join("");
    const shipment = order.shipment || {};
    const returns = order.returns.length
      ? `<div class="table-scroll" tabindex="0" role="region" aria-label="Tabla con desplazamiento horizontal"><table class="data-table"><caption>Devoluciones</caption><thead><tr><th scope="col">Producto</th><th scope="col">Motivo</th><th scope="col">Cantidad</th><th scope="col">Estado</th><th scope="col">Importe reembolsado</th><th scope="col">Solicitud</th><th scope="col">Resolución</th></tr></thead><tbody>${order.returns.map(item => `<tr><th scope="row">${escapeHtml(item.name)} ${escapeHtml(item.size)}</th><td>${escapeHtml(RETURN_REASON[item.reason] || "No registrado")}</td><td class="num">${item.qty}</td><td>${stateBadge(RETURN_BADGE, item.status)}</td><td class="money">${formatMoney(item.amount)}</td><td><time datetime="${item.requested}">${formatDate(item.requested)}</time></td><td><time datetime="${item.resolved}">${formatDate(item.resolved)}</time></td></tr>`).join("")}</tbody></table></div>`
      : `<p>No hay devoluciones registradas.</p>`;
    const store = order.store ? `<div><dt>Tienda</dt><dd>${escapeHtml(order.store.name)}, ${escapeHtml(order.store.city)}</dd></div>` : "";
    const promotion = order.promotion ? `<div><dt>Promoción</dt><dd>${escapeHtml(order.promotion)}</dd></div>` : "";
    return `<article class="order-panel">
      <header class="order-section"><div class="between"><h2>Pedido <span class="mono">${escapeHtml(order.folio)}</span></h2>${copyValueButton(order.folio, "Copiar folio", "Folio copiado.")}</div><div class="cluster">${stateBadge(ORDER_BADGE, order.status)}<time datetime="${order.at}">${escapeHtml(formatMexico(order.at))}</time></div></header>
      <section class="order-section" aria-labelledby="order-context-title"><h3 id="order-context-title">Contexto</h3><dl class="meta-list"><div><dt>Canal</dt><dd>${stateBadge(CHANNEL_BADGE, order.channel)}</dd></div><div><dt>Tipo de entrega</dt><dd>${stateBadge(DELIVERY_BADGE, order.delivery)}</dd></div><div><dt>País</dt><dd>${escapeHtml(order.country)}</dd></div><div><dt>Moneda</dt><dd>${escapeHtml(order.currency)}</dd></div>${store}${promotion}</dl></section>
      <section class="order-section" aria-labelledby="order-client-title"><h3 id="order-client-title">Cliente</h3><p>${escapeHtml(CLIENTS.find(item => item.id === order.clientId)?.name || "No registrado")} <span class="mono">${clientNumber(order.clientId)}</span></p><details class="address-details"><summary>${icon("chevron-right")}Mostrar dirección de entrega</summary>${address}</details></section>
      <section class="order-section" aria-labelledby="order-lines-title"><h3 id="order-lines-title">Líneas</h3><div class="table-scroll" tabindex="0" role="region" aria-label="Tabla con desplazamiento horizontal"><table class="data-table"><caption>Líneas del pedido ${escapeHtml(order.folio)}</caption><thead><tr><th scope="col">Producto</th><th scope="col">SKU</th><th scope="col">Tamaño</th><th scope="col">Cantidad</th><th scope="col">Precio unitario</th><th scope="col">Descuento</th><th scope="col">Importe</th></tr></thead><tbody>${lines}</tbody></table></div></section>
      <section class="order-section" aria-labelledby="order-totals-title"><h3 id="order-totals-title">Totales</h3><div class="totals"><div><span>Subtotal</span><span class="money">${formatMoney(order.subtotal)}</span></div><div><span>Descuento</span><span class="money">${formatMoney(order.discount)}</span></div><div><span>Envío</span><span class="money">${formatMoney(order.shipping)}</span></div><div class="totals-total"><span>Total</span><span class="money">${formatMoney(order.total)}</span></div></div><p class="aux">Impuestos incluidos</p></section>
      <section class="order-section" aria-labelledby="order-payments-title"><h3 id="order-payments-title">Pagos</h3><div class="table-scroll" tabindex="0" role="region" aria-label="Tabla con desplazamiento horizontal"><table class="data-table"><caption>Pagos del pedido ${escapeHtml(order.folio)}</caption><thead><tr><th scope="col">Forma</th><th scope="col">Estado</th><th scope="col">Monto</th><th scope="col">Fecha</th><th scope="col">Referencia</th></tr></thead><tbody>${payments}</tbody></table></div></section>
      <section class="order-section" aria-labelledby="order-shipping-title"><h3 id="order-shipping-title">Envío</h3><dl class="meta-list"><div><dt>Paquetería</dt><dd>${shipment.carrier ? escapeHtml(shipment.carrier) : "No registrado"}</dd></div><div><dt>Guía</dt><dd>${shipment.guide ? `<span class="mono">${escapeHtml(shipment.guide)}</span> ${copyValueButton(shipment.guide, "Copiar guía", "Guía copiada.")}` : "No registrado"}</dd></div><div><dt>Fecha de envío</dt><dd>${shipment.shipped ? `<time datetime="${shipment.shipped}">${formatDate(shipment.shipped)}</time>` : "No registrado"}</dd></div><div><dt>Entrega estimada</dt><dd>${shipment.estimated ? `<time datetime="${shipment.estimated}">${formatDate(shipment.estimated)}</time>` : "No registrado"}</dd></div><div><dt>Entrega real</dt><dd>${shipment.delivered ? `<time datetime="${shipment.delivered}">${formatDate(shipment.delivered)}</time>` : "No registrado"}</dd></div></dl></section>
      <section class="order-section" aria-labelledby="order-returns-title"><h3 id="order-returns-title">Devoluciones</h3>${returns}</section>
      <p><a class="btn btn-secondary" href="${orderHref()}">Volver a la lista</a></p>
    </article>`;
  }

  function initOrders() {
    document.addEventListener("keydown", event => {
      const region = event.target.closest?.(".table-scroll");
      if (!region) return;
      const step = 48;
      const moves = { ArrowRight: [step, 0], ArrowLeft: [-step, 0], ArrowDown: [0, step], ArrowUp: [0, -step] };
      const move = moves[event.key];
      if (!move) return;
      region.scrollLeft += move[0];
      region.scrollTop += move[1];
      event.preventDefault();
    });
    const agent = params.get("agente") || "María López";
    $(".agent-name").textContent = agent;
    $("#back-origin").href = originHref();
    const client = CLIENTS.find(item => item.id === params.get("cliente"));
    const status = $("#orders-status");
    const state = params.get("estado") || "normal";
    if (!client) {
      $("#orders-client").textContent = "Sin cliente identificado.";
      status.innerHTML = emptyState("Sin cliente identificado", "Identifica a una persona para ver sus pedidos.", "user");
      return;
    }
    $("#orders-client").textContent = `${client.name}. ${clientNumber(client.id)}.`;
    if (state === "cargando") {
      status.innerHTML = loadingState("Cargando pedidos…", 5);
      return;
    }
    if (state === "error") {
      status.innerHTML = alertBlock("error", "No pudimos cargar los pedidos", "El cliente sigue identificado. Inténtalo de nuevo.", "alert-circle", '<button class="btn btn-secondary" type="button" id="orders-retry" data-icon="refresh">Reintentar</button>');
      hydrateIcons(status);
      $("#orders-retry").addEventListener("click", () => {
        const search = new URLSearchParams(window.location.search);
        search.delete("estado");
        window.location.search = search.toString();
      });
      return;
    }
    const orders = ordersFor(client.id);
    const folio = (params.get("pedido") || "").toUpperCase();
    if (!orders.length) {
      status.innerHTML = emptyState("Sin pedidos", `${client.name} no tiene pedidos.`, "package");
      return;
    }
    if (folio) {
      const order = orders.find(item => item.folio === folio);
      status.innerHTML = order ? orderDetail(order) : emptyState("No encontramos ese pedido", `El folio ${folio} no corresponde a ${client.name}.`, "search", `<a class="btn btn-secondary" href="${orderHref()}">Volver a la lista</a>`);
      return;
    }
    const rows = orders.map(order => `<tr><th scope="row"><a class="folio-link" href="${orderHref(order.folio)}">${escapeHtml(order.folio)}</a></th><td><time datetime="${order.date}">${formatDate(order.date)}</time></td><td>${stateBadge(ORDER_BADGE, order.status)}</td><td>${stateBadge(CHANNEL_BADGE, order.channel)}</td><td>${stateBadge(DELIVERY_BADGE, order.delivery)}</td><td class="money">${formatMoney(order.total)}</td></tr>`).join("");
    status.innerHTML = `<div class="table-scroll" tabindex="0" role="region" aria-label="Tabla con desplazamiento horizontal"><table class="data-table"><caption>Pedidos de ${escapeHtml(client.name)}, del más reciente al más antiguo</caption><thead><tr><th scope="col">Folio</th><th scope="col">Fecha</th><th scope="col">Estado</th><th scope="col">Canal</th><th scope="col">Tipo de entrega</th><th scope="col">Total</th></tr></thead><tbody>${rows}</tbody></table></div>`;
  }

  function bindReadOnlyAnswer() {
    document.addEventListener("click", async event => {
      const cite = event.target.closest("[data-cite]");
      if (cite) {
        event.preventDefault();
        const label = $("#source-back .back-label");
        if (label) label.textContent = "Volver a la respuesta";
        openSource(cite.dataset.cite, cite);
        return;
      }
      const more = event.target.closest("[data-more]");
      if (more) {
        const extra = more.parentElement?.querySelector(".copilot-extra");
        if (!extra) return;
        const open = extra.hidden;
        extra.hidden = !open;
        more.setAttribute("aria-expanded", String(open));
        const label = more.querySelector("span");
        if (label) label.textContent = open ? "Ver menos" : "Ver más";
        return;
      }
      const copyButton = event.target.closest("[data-copy]");
      if (!copyButton) return;
      const root = copyButton.closest("[data-turn]");
      const plain = root?.querySelector(".plain-copy");
      const error = root?.querySelector(".copy-error");
      try {
        await navigator.clipboard.writeText(plain?.textContent || "");
        if (error) error.hidden = true;
        showToast("Respuesta copiada.");
      } catch {
        if (error) error.hidden = false;
      }
    });
    $("#source-close")?.addEventListener("click", closeSource);
    $("#source-back")?.addEventListener("click", closeSource);
    document.addEventListener("keydown", event => {
      const dialog = $("#source-dialog");
      if (!dialog || dialog.hidden) return;
      if (event.key === "Escape") {
        event.preventDefault();
        closeSource();
        return;
      }
      if (event.key !== "Tab") return;
      const focusable = [...dialog.querySelectorAll("button, a[href]")].filter(element => !element.disabled);
      const first = focusable[0];
      const last = focusable.at(-1);
      if (!first || !last) return;
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first.focus();
      }
    });
  }

  function initConversation() {
    const sessionAgent = params.get("agente") || "María López";
    $(".agent-name").textContent = sessionAgent;
    const client = CLIENTS.find(item => item.id === params.get("cliente")) || CLIENTS[0];
    const id = Number(params.get("conversacion") || "1");
    const state = params.get("estado") || "normal";
    const back = new URLSearchParams({ cliente: client.id, agente: sessionAgent });
    if (params.get("modo")) back.set("modo", params.get("modo"));
    copyTurns(back);
    $("#back-history").href = `inicio.html?${back}`;
    const status = $("#conversation-status");
    if (state === "cargando") {
      status.innerHTML = loadingState("Cargando conversación…", 4);
      return;
    }
    if (state === "error") {
      status.innerHTML = alertBlock("error", "No pudimos abrir la conversación", "El enlace del historial se conservó. Inténtalo de nuevo.", "alert-circle", '<button class="btn btn-secondary" type="button" id="conversation-retry" data-icon="refresh">Reintentar</button>');
      hydrateIcons(status);
      $("#conversation-retry").addEventListener("click", () => {
        const search = new URLSearchParams(window.location.search);
        search.delete("estado");
        window.location.search = search.toString();
      });
      return;
    }
    if (state === "caducada") {
      document.querySelector(".page-header p")?.setAttribute("hidden", "");
      status.innerHTML = `<div class="empty-state"><span class="empty-icon">${icon("clock", "icon-lg")}</span><h2>Esta conversación ya no está disponible.</h2><p>Las conversaciones se borran 30 días después de su último mensaje.</p></div>`;
      return;
    }
    const index = Math.max(0, id - 1);
    let last = new Date(Date.UTC(2026, 11, 10, 20, 35, 8) - index * 5 * 60 * 60 * 1000).toISOString();
    let first = new Date(new Date(last).getTime() - 20 * 60 * 1000).toISOString();
    const expiry = addDays(last, 30);
    const attendedBy = HISTORY_AGENTS[index % HISTORY_AGENTS.length];
    const question = DEFAULT_QUERY;
    const firstAnswer = shippingAnswer(question, { at: first });
    priorTurns.push({ query: question, html: "" });
    const ownOrder = client.id === "1";
    const followUp = ownOrder ? "¿Dónde está el pedido WM-0016?" : "¿Puedo combinar dos métodos de pago?";
    const orderHrefValue = `pedidos.html?${new URLSearchParams({ cliente: client.id, pedido: "WM-0016", origen: "conversacion", conversacion: String(id), agente: sessionAgent })}`;
    const secondAnswer = ownOrder
      ? orderStatusAnswer(followUp, ORDERS.find(item => item.folio === "WM-0016"), { at: last, orderHref: orderHrefValue })
      : faqAnswer(followUp, findFaq("FAQ-COMP-006"), { at: last });
    const meta = $("#conversation-meta");
    meta.hidden = false;
    meta.innerHTML = `<h2 id="conversation-meta-title">Datos de la conversación</h2><dl class="meta-list"><div><dt>Cliente</dt><dd>${escapeHtml(client.name)} <span class="mono">${clientNumber(client.id)}</span></dd></div><div><dt>Agente</dt><dd>${escapeHtml(attendedBy)}</dd></div><div><dt>Inicio</dt><dd><time datetime="${first}">${escapeHtml(formatMexico(first))}</time></dd></div><div><dt>Caducidad</dt><dd><time datetime="${expiry}">${escapeHtml(formatMexico(expiry))}</time></dd></div></dl>`;
    $("#conversation-thread").innerHTML = `<ol class="thread"><li><article class="thread-question"><h2>Pregunta del agente</h2><p>${escapeHtml(question)}</p><p class="meta">Agente: ${escapeHtml(attendedBy)} · <time datetime="${first}">${escapeHtml(formatMexico(first))}</time></p></article>${firstAnswer}</li><li><article class="thread-question"><h2>Pregunta del agente</h2><p>${escapeHtml(followUp)}</p><p class="meta">Agente: ${escapeHtml(attendedBy)} · <time datetime="${last}">${escapeHtml(formatMexico(last))}</time></p></article>${secondAnswer}</li></ol>`;
    bindReadOnlyAnswer();
  }

  document.addEventListener("click", async event => {
    const button = event.target.closest("[data-copy-value]");
    if (!button) return;
    const error = button.nextElementSibling?.classList.contains("copy-error") ? button.nextElementSibling : null;
    try {
      await navigator.clipboard.writeText(button.dataset.copyValue || "");
      if (error) error.hidden = true;
      showToast(button.dataset.copyToast || "Copiado.");
    } catch {
      if (error) error.hidden = false;
    }
  });

  document.addEventListener("DOMContentLoaded", () => {
    hydrateIcons();
    const page = document.body.dataset.page;
    if (page === "login") initLogin();
    if (page === "inicio") initHome();
    if (page === "resultados") initResults();
    if (page === "pedidos") initOrders();
    if (page === "conversacion") initConversation();
  });
})();
