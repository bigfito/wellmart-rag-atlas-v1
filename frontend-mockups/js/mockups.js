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
    const [year, month, day] = iso.split("-").map(Number);
    const months = ["ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"];
    return `${day} ${months[month - 1]} ${year}`;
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
    return `<nav class="pagination" aria-label="Paginación"><p class="pagination-summary">${start} a ${end} de ${total}</p><div class="pagination-buttons"><button class="btn btn-tertiary" type="button" data-${prefix}-page="${page - 1}" ${page <= 1 ? "disabled" : ""}>${icon("chevron-left")}Anterior</button>${buttons.join("")}<button class="btn btn-tertiary" type="button" data-${prefix}-page="${page + 1}" ${page >= pages ? "disabled" : ""}>Siguiente${icon("chevron-right")}</button></div></nav>`;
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

  const CLIENTS = [
    { id: "CLI-1001", name: "Ana Solís", email: "ana.solis@correo.demo", phone: "+52 55 0000 1001", conversations: 128 },
    { id: "CLI-1048", name: "Ana Solís", email: "ana.solis.m@correo.demo", phone: "+52 55 0000 1048", conversations: 3 },
    { id: "CLI-1002", name: "Bruno Keller", email: "bruno.keller@correo.demo", phone: "+52 55 0000 1002", conversations: 0 },
    { id: "CLI-1003", name: "Elena Vargas", email: "elena.vargas@correo.demo", phone: "+52 55 0000 1003", conversations: 1 }
  ];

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
      if (!user.value.trim() || !password.value) { showEmpty(); return; }
      if (normalize(user.value) === "incorrecto" || normalize(password.value) === "incorrecta") { showIncorrect(); return; }
      clearErrors();
      loading(true);
      window.setTimeout(() => { window.location.href = `inicio.html?agente=${encodeURIComponent(agentName(user.value))}`; }, 700);
    });

    if (state === "vacio") showEmpty();
    if (state === "incorrecto") { user.value = "incorrecto"; password.value = "incorrecta"; showIncorrect(); }
    if (state === "cerrada") showClosed();
    if (state === "cargando") { user.value = "maria.lopez"; password.value = "demostracion"; loading(true); }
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
    const query = $("#customer-query");
    const clientQuery = $("#client-query");
    const feedback = $("#client-feedback");
    const selectedContainer = $("#client-selected");
    const historyContent = $("#history-content");
    const searchSubmit = $("#search-submit");
    const searchHelp = $("#search-disabled-help");
    const agent = params.get("agente") || "María López";
    $("#agent-name").textContent = agent;

    function updateSearch() {
      const empty = !query.value.trim();
      searchSubmit.disabled = empty;
      searchHelp.textContent = empty ? "Escribe una consulta para activar la búsqueda." : `Buscarás en modo ${MODE_NAMES[$('input[name="mode"]:checked').value]}.`;
    }

    function renderSelected() {
      if (!selected) {
        selectedContainer.hidden = true;
        selectedContainer.innerHTML = "";
        return;
      }
      selectedContainer.hidden = false;
      selectedContainer.innerHTML = `<div class="client-card"><div class="client-data"><div class="client-name">${icon("circle-check", "icon-sm")}<strong>${escapeHtml(selected.name)}</strong></div><div><span class="mono">${selected.id}</span></div><div><span>${escapeHtml(selected.email)}</span></div><div><span>${escapeHtml(selected.phone)}</span></div></div><div class="cluster"><button class="btn btn-secondary" type="button" id="clear-client" data-icon="x">Quitar cliente</button></div></div>`;
      hydrateIcons(selectedContainer);
      $("#clear-client").addEventListener("click", () => { clearClient(); clientQuery.focus(); });
    }

    function clearClient() {
      selected = null;
      historyStatus = "normal";
      historyPage = 1;
      renderSelected();
      renderHistory();
      feedback.innerHTML = "";
      clientQuery.removeAttribute("aria-invalid");
    }

    function selectClient(client) {
      selected = client;
      historyStatus = "normal";
      historyPage = 1;
      feedback.innerHTML = "";
      renderSelected();
      renderHistory();
    }

    function showMatches(clients) {
      if (clients.length === 1) { selectClient(clients[0]); return; }
      selected = null;
      renderSelected();
      renderHistory();
      feedback.innerHTML = `<div class="stack"><div class="alert alert-info">${icon("users")}<div><strong class="alert-title">Varias coincidencias</strong><p>Encontramos ${clients.length} personas con ese nombre. Compara sus datos y elige una.</p></div></div><div class="matches">${clients.map(client => `<article class="match-row"><div><h3>${escapeHtml(client.name)}</h3><p class="small"><span class="mono">${client.id}</span> · ${escapeHtml(client.email)}</p><p class="small">${escapeHtml(client.phone)}</p></div><button class="btn btn-secondary" type="button" data-client="${client.id}" data-icon="user">Elegir cliente</button></article>`).join("")}</div></div>`;
      hydrateIcons(feedback);
      $$('[data-client]', feedback).forEach(button => button.addEventListener("click", () => selectClient(CLIENTS.find(client => client.id === button.dataset.client))));
    }

    function identify() {
      const value = clientQuery.value.trim();
      if (!value) {
        clientQuery.setAttribute("aria-invalid", "true");
        const error = $("#client-query-error");
        error.innerHTML = `${icon("alert-circle", "icon-sm")}<span>Escribe un nombre, correo, número de cliente o teléfono.</span>`;
        error.hidden = false;
        clientQuery.focus();
        return;
      }
      $("#client-query-error").hidden = true;
      clientQuery.removeAttribute("aria-invalid");
      if (normalize(value) === "error") {
        selected = null;
        renderSelected();
        renderHistory();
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
        return nameMatch || emailMatch || idMatch || phoneMatch;
      });
      if (!matches.length) {
        selected = null;
        renderSelected();
        renderHistory();
        feedback.innerHTML = alertBlock("info", "Sin coincidencias", `No encontramos clientes para “${value}”. Revisa el dato o intenta con correo, número de cliente o teléfono.`, "search");
        return;
      }
      showMatches(matches);
    }

    function makeConversations(client) {
      const titles = ["Devolución de un pedido", "Seguimiento de envío", "Duda sobre métodos de pago", "Cambio de fragancia", "Consulta sobre recogida en tienda", "Reembolso pendiente", "Condiciones de una promoción", "Actualización de dirección"];
      const agents = ["María López", "Diego Quispe", "Camila Restrepo", "Hugo Martín"];
      return Array.from({ length: client.conversations }, (_, index) => {
        const timestamp = new Date(Date.UTC(2026, 11, 10, 20, 35, 8) - index * 5 * 60 * 60 * 1000).toISOString();
        return { id: index + 1, timestamp, agent: agents[index % agents.length], title: `${titles[index % titles.length]}${index > 7 ? ` · seguimiento ${index + 1}` : ""}` };
      });
    }

    function renderHistory() {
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
      all.sort((a, b) => historySort === "desc" ? b.timestamp.localeCompare(a.timestamp) : a.timestamp.localeCompare(b.timestamp));
      const pages = Math.ceil(all.length / historySize);
      historyPage = Math.min(historyPage, pages);
      const start = (historyPage - 1) * historySize;
      const visible = all.slice(start, start + historySize);
      historyContent.innerHTML = `
        <div class="history-top">
          <div class="history-controls"><div class="field"><label for="history-sort">Orden del historial</label><div class="select-wrap"><select id="history-sort"><option value="desc" ${historySort === "desc" ? "selected" : ""}>Recientes</option><option value="asc" ${historySort === "asc" ? "selected" : ""}>Antiguas</option></select>${icon("chevron-down")}</div></div><div class="field"><label for="history-size">Por página</label><div class="select-wrap"><select id="history-size">${[50, 75, 100].map(size => `<option value="${size}" ${historySize === size ? "selected" : ""}>${size}</option>`).join("")}</select>${icon("chevron-down")}</div></div></div>
          <p class="meta cluster">${icon(historySort === "desc" ? "chevron-down" : "chevron-up", "icon-sm")}${all.length} conversaciones · orden ${historySort === "desc" ? "descendente" : "ascendente"}</p>
        </div>
        <div class="history-scroll" tabindex="0" aria-label="Conversaciones del cliente">
          <ol class="history-list">${visible.map(item => `<li class="history-item"><article><h3 class="history-title">${escapeHtml(item.title)}</h3><p class="history-meta"><span>Atendió ${escapeHtml(item.agent)}</span><time datetime="${item.timestamp}">${icon("calendar", "icon-sm")}${formatMexico(item.timestamp)}</time></p></article></li>`).join("")}</ol>
        </div>
        <div class="history-footer">${pagination({ page: historyPage, size: historySize, total: all.length, prefix: "history" })}</div>`;
    }

    $("#client-form").addEventListener("submit", event => { event.preventDefault(); identify(); });
    clientQuery.addEventListener("input", () => { clientQuery.removeAttribute("aria-invalid"); $("#client-query-error").hidden = true; });
    query.addEventListener("input", updateSearch);
    $$('input[name="mode"]').forEach(input => input.addEventListener("change", updateSearch));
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
    $("#query-form").addEventListener("submit", event => {
      event.preventDefault();
      if (!query.value.trim()) { updateSearch(); query.focus(); return; }
      const search = new URLSearchParams({ consulta: query.value.trim(), modo: $('input[name="mode"]:checked').value, agente: agent });
      if (selected) search.set("cliente", selected.id); else search.set("general", "1");
      window.location.href = `resultados.html?${search}`;
    });

    const requestedMode = params.get("modo");
    if (MODE_NAMES[requestedMode]) $(`input[name="mode"][value="${requestedMode}"]`).checked = true;
    query.value = params.get("consulta") || "";
    const requestedClient = CLIENTS.find(client => client.id === params.get("cliente"));
    if (requestedClient) selectClient(requestedClient); else clearClient();
    const state = params.get("estado") || "normal";
    if (state === "una") { clientQuery.value = "ana.solis@correo.demo"; selectClient(CLIENTS[0]); }
    if (state === "varias") { clientQuery.value = "Ana Solís"; showMatches(CLIENTS.slice(0, 2)); }
    if (state === "sin-cliente") { clientQuery.value = "Cliente inexistente"; identify(); }
    if (state === "error-cliente") { clientQuery.value = "error"; identify(); }
    if (state === "identificado") { selectClient(CLIENTS[0]); query.value = DEFAULT_QUERY; }
    if (state === "sin-conversaciones") selectClient(CLIENTS[2]);
    if (state === "historial-cargando") { selectClient(CLIENTS[0]); historyStatus = "cargando"; renderHistory(); }
    if (state === "historial-error") { selectClient(CLIENTS[0]); historyStatus = "error"; renderHistory(); }
    updateSearch();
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

  function traceMarkup(sources, query) {
    const now = formatMexico(new Date().toISOString());
    const folio = query.match(/WM-\d{4}/i);
    const tool = folio
      ? `<li><span class="aux">${escapeHtml(now)}</span><span>${icon("tool", "icon-sm")}Herramienta usada: consulta de pedido. Folio ${escapeHtml(folio[0].slice(0, 3))}••••${escapeHtml(folio[0].slice(-2))}. Sin resultados.</span></li>`
      : "";
    const memory = priorTurns.length
      ? "Memoria consultada. Alcance: historial de esta conversación."
      : "Sin memoria previa disponible.";
    const links = sources.map(source => citeLink(source)).join("");
    const verified = sources[0] ? formatDate(sources[0].verified) : "No registrado";
    return `<details class="trace"><summary>${icon("chevron-right")}Cómo se obtuvo la respuesta</summary><ol>
      <li><span class="aux">${escapeHtml(now)}</span><span>${icon("brain", "icon-sm")}${escapeHtml(memory)}</span></li>
      ${tool}
      <li><span class="aux">${escapeHtml(now)}</span><span>${icon("book-2", "icon-sm")}Fuentes consultadas</span><div class="source-list">${links}</div></li>
      <li><span class="aux">${escapeHtml(now)}</span><span>${icon("circle-check", "icon-sm")}Vigencia comprobada. Última verificación: ${escapeHtml(verified)}.</span></li>
    </ol></details>`;
  }

  function answerCard({ query, title, body, plain, sources }) {
    const head = `<header class="copilot-head"><h2 id="copilot-heading">${escapeHtml(title)}</h2><span class="copilot-mark">${icon("sparkles")}ROC</span><time datetime="${new Date().toISOString()}">${escapeHtml(formatMexico(new Date().toISOString()))}</time><span class="badge badge-secondary">${icon("sparkles", "icon-sm")}Respuesta generada con fuentes</span></header>`;
    return `<article class="copilot-card" data-turn="done" data-query="${escapeHtml(query)}">${head}${body}<div class="copilot-actions"><button class="btn btn-secondary" type="button" data-copy="respuesta">${icon("copy")}Copiar respuesta</button></div><p class="copy-error" hidden>No se pudo copiar. Selecciona el resumen manualmente.</p><p class="plain-copy" aria-hidden="true">${escapeHtml(plain)}</p>${traceMarkup(sources, query)}</article>`;
  }

  function shippingAnswer(query) {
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
    return answerCard({ query, title: "Respuesta del copiloto", body, plain, sources });
  }

  function faqAnswer(query, faq) {
    const source = sourceFromFaq(faq);
    const body = `<div><p>${escapeHtml(faq.fragment)}</p>${citeLink(source)}</div><section><h3>Fuentes</h3><div class="source-list">${citeLink(source)}</div></section>`;
    const plain = `${faq.fragment}\nFuente: ${source.label}`;
    return answerCard({ query, title: "Respuesta del copiloto", body, plain, sources: [source] });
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
    const query = params.get("consulta") || DEFAULT_QUERY;
    const general = params.get("general") === "1";
    const client = general ? null : (CLIENTS.find(item => item.id === params.get("cliente")) || CLIENTS[0]);
    const agent = params.get("agente") || "María López";
    $(".agent-name").textContent = agent;
    queryInput.value = query;
    modeSelect.value = mode;

    function updateBackLink() {
      const back = new URLSearchParams({ consulta: queryInput.value.trim(), modo: modeSelect.value, agente: agent });
      if (client) back.set("cliente", client.id); else back.set("general", "1");
      $("#back-home").href = `inicio.html?${back}`;
    }
    updateBackLink();
    $("#result-client-context").innerHTML = client
      ? `<p class="client-context">${icon("user")}<strong>Consulta para ${escapeHtml(client.name)}</strong><span class="mono">${client.id}</span></p>`
      : `<p class="client-context">${icon("world")}<strong>Consulta general</strong><span>Sin cliente identificado</span></p>`;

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
      return `<li><article class="result-card"><div class="between"><span class="mono">${escapeHtml(key === "policies" ? item.display : item.id)}</span><span class="badge badge-${badge}">${icon(categoryIcon, "icon-sm")}${escapeHtml(category)}</span></div><h3>${escapeHtml(item.title)}</h3><p class="result-fragment">${escapeHtml(item.fragment.slice(0, 120))}${item.fragment.length > 120 ? "…" : ""}</p>${relevance(item)}<footer class="result-footer"><span class="source-state">${icon("circle-check", "icon-sm")}Vigente</span><span class="aux">Última verificación: <time datetime="${item.lastVerified}">${formatDate(item.lastVerified)}</time></span></footer></article></li>`;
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
      if (copilotMode === "insuficiente" || !faqs.length) {
        region.innerHTML = insufficientMarkup(query);
        return;
      }
      if (copilotMode === "escalamiento" || isEscalationQuery(query)) {
        region.innerHTML = escalationMarkup(query);
        return;
      }
      if (normalize(query) === SHIPPING_QUERY) region.innerHTML = shippingAnswer(query);
      else region.innerHTML = faqAnswer(query, faqs[0]);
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
      if (event.target.closest("[data-reformulate]")) queryInput.focus();
      if (event.target.closest("[data-see-sources]")) $("#copilot .cite")?.focus();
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
    updateModeHelp();
    runSearch(false);
  }

  document.addEventListener("DOMContentLoaded", () => {
    hydrateIcons();
    const page = document.body.dataset.page;
    if (page === "login") initLogin();
    if (page === "inicio") initHome();
    if (page === "resultados") initResults();
  });
})();
