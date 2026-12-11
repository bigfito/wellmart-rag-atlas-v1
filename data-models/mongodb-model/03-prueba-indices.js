// Prueba de humo del modelo: validadores, índices y los tres tipos de búsqueda.
// Trabaja en una base desechable, "wellmart_prueba", y la borra al terminar.
// No toca la base "wellmart".
//
//   mongosh "<uri>" 03-prueba-indices.js
//
// Los vectores de la prueba son sintéticos: cada tema ocupa un tramo distinto de
// las 1024 dimensiones. Sirven para comprobar índices y filtros, no la calidad de
// Voyage AI.

process.env.WELLMART_DB = "wellmart_prueba";
db.getSiblingDB("wellmart_prueba").dropDatabase();
load(__dirname + "/01-colecciones-e-indices.js");
load(__dirname + "/02-consultas-busqueda.js");

const prueba = db.getSiblingDB("wellmart_prueba");
const TEMAS = { devoluciones: 0, descuentos: 1, producto: 2, envios: 3, pagos: 4 };

function vectorDe(tema, variante) {
  const v = [];
  let norma = 0;
  for (let i = 0; i < 1024; i++) {
    const enTramo = Math.floor(i / 200) === TEMAS[tema];
    const x = (enTramo ? 1 : 0) + 0.05 * Math.sin((i + 1) * (variante + 1));
    v.push(x);
    norma += x * x;
  }
  norma = Math.sqrt(norma);
  return v.map((x) => x / norma);
}

function faq(id, tema, variante, categoria, estado, pregunta, respuesta, extra) {
  const m = Object.assign(
    {
      faq_id: id, category: categoria, subcategory: "prueba", intent: "prueba_" + variante,
      scope: "general", question: pregunta, alt_questions: [], answer: respuesta,
      keywords: ["prueba"], source: "POL-DEVO-002, sección 3", source_refs: ["POL-DEVO-002#3"],
      locale: "es", is_time_sensitive: false, last_verified: "2026-12-10", status: estado,
    },
    extra || {}
  );
  return { _id: id, content: pregunta + "\n" + respuesta, metadata: m, faq_embedding: vectorDe(tema, variante) };
}

function seccion(politica, numero, tema, variante, categoria, estado, nombre, titulo, texto, extra) {
  const m = Object.assign(
    {
      policy_id: politica, policy_name: nombre, policy_type: "policy", category: categoria,
      subcategory: "prueba", market: "global", locale: "es", channel: "all",
      last_verified: "2026-12-10", version: NumberInt(1), source: "Dirección de prueba",
      source_type: "official_policy", authority_level: NumberInt(1), is_time_sensitive: false,
      requires_human_escalation: false, related_policy_ids: [], status: estado,
      section_number: NumberInt(numero), section_title: titulo,
    },
    extra || {}
  );
  return {
    _id: politica + "#" + numero,
    content: nombre + "\n" + titulo + "\n" + texto,
    metadata: m,
    policy_embedding: vectorDe(tema, variante),
  };
}

prueba.faq.insertMany([
  faq("FAQ-DEVO-001", "devoluciones", 1, "returns", "activo", "¿Cuánto tiempo tengo para devolver un producto?", "Tienes 30 días naturales desde la entrega para solicitar la devolución."),
  faq("FAQ-DEVO-009", "devoluciones", 2, "returns", "activo", "¿Me reembolsan el costo de envío original?", "En una devolución por cambio de opinión no se reembolsa el envío.", { conditions: "Aplica a pedidos con envío a domicilio." }),
  faq("FAQ-DEVO-018", "devoluciones", 3, "returns", "obsoleto", "¿Puedo devolver sin comprobante?", "Esta respuesta ya no está vigente."),
  faq("FAQ-DESC-002", "descuentos", 1, "discounts", "activo", "¿Cómo funciona el código BIENVENIDA?", "Otorga 10 % de descuento en Cuidado corporal, un solo uso por cliente."),
  faq("FAQ-PROD-003", "producto", 1, "product", "activo", "¿A qué huele la crema Luna de Azahar?", "Combina flor de azahar, jazmín y almizcle limpio.", { scope: "producto", product_name: "Luna de Azahar" }),
  faq("FAQ-COMP-006", "pagos", 1, "purchase", "activo", "¿Puedo combinar dos métodos de pago?", "Sí, una tarjeta de regalo con una tarjeta bancaria."),
]);

prueba.policy.insertMany([
  seccion("POL-DEVO-002", 3, "devoluciones", 1, "returns", "active", "Devolución de compras en línea", "Plazo y solicitud", "La devolución de una compra en línea se solicita dentro de los 30 días naturales.", { channel: "online", purchase_origin: "online" }),
  seccion("POL-DEVO-003", 1, "devoluciones", 2, "returns", "active", "Devolución de compras en tienda", "Dónde se entrega", "La devolución de una compra en tienda se entrega en la misma sucursal.", { channel: "store", purchase_origin: "store" }),
  seccion("POL-DEVO-001", 2, "devoluciones", 3, "returns", "active", "Política general de devoluciones", "Condición del producto", "El producto debe conservar al menos el 80 % de su contenido."),
  seccion("POL-DEVO-011", 1, "devoluciones", 4, "returns", "superseded", "Política general de devoluciones (versión 2025)", "Plazo anterior", "Esta versión quedó sustituida."),
  seccion("POL-ENVI-001", 1, "envios", 1, "shipping", "active", "Opciones, destinos y costos de envío", "Tarifas", "El envío estándar tiene una tarifa por país."),
  seccion("POL-INGR-001", 1, "producto", 1, "product_ingredients", "active", "Ingredientes y formulación", "Cuidado corporal", "Las cremas usan ingredientes de grado cosmético.", { product_category: "Cuidado corporal" }),
]);

let fallos = 0;
function comprobar(nombre, condicion, detalle) {
  if (!condicion) fallos++;
  print((condicion ? "  ok     " : "  FALLA  ") + nombre + (condicion ? "" : "  ->  " + detalle));
}
function ids(cursor) {
  return cursor.toArray().map((x) => x._id);
}
function rechaza(coleccion, doc) {
  try {
    prueba.getCollection(coleccion).insertOne(doc);
    return false;
  } catch (e) {
    return e.code === 121;
  }
}

print("\nValidadores");
const mala = faq("FAQ-DEVO-099", "devoluciones", 9, "returns", "vigente", "¿Pregunta?", "Respuesta.");
comprobar("rechaza una FAQ con un estado que no existe", rechaza("faq", mala), "la aceptó");
const corta = faq("FAQ-DEVO-098", "devoluciones", 9, "returns", "activo", "¿Pregunta?", "Respuesta.");
corta.faq_embedding = [0.1, 0.2, 0.3, 0.4];
comprobar("rechaza un vector que no tiene 1024 dimensiones", rechaza("faq", corta), "lo aceptó");
const sinSeccion = seccion("POL-DEVO-004", 1, "devoluciones", 9, "returns", "active", "Nombre", "Título", "Texto");
delete sinSeccion.metadata.section_number;
comprobar("rechaza una sección de política sin número", rechaza("policy", sinSeccion), "la aceptó");
let duplicada = false;
try {
  const copia = seccion("POL-ENVI-001", 1, "envios", 9, "shipping", "active", "Nombre", "Título", "Texto");
  copia._id = "POL-ENVI-001#9";
  prueba.policy.insertOne(copia);
} catch (e) {
  duplicada = e.code === 11000;
}
comprobar("rechaza dos documentos para la misma sección", duplicada, "aceptó el duplicado");

// Los documentos recién insertados tardan un momento en llegar a los índices.
sleep(4000);

print("\nBúsqueda de texto");
let r = ids(busquedaTexto(prueba, "faq", "devoluciones", {}, 5));
comprobar("\"devoluciones\" encuentra \"devolución\"", r.includes("FAQ-DEVO-001") && r.includes("FAQ-DEVO-009"), JSON.stringify(r));
comprobar("no devuelve la FAQ obsoleta", !r.includes("FAQ-DEVO-018"), JSON.stringify(r));
r = ids(busquedaTexto(prueba, "faq", "bienvenida", {}, 5));
comprobar("encuentra un código exacto (BIENVENIDA)", r[0] === "FAQ-DESC-002", JSON.stringify(r));
r = ids(busquedaTexto(prueba, "faq", "faq-comp-006", {}, 5));
comprobar("encuentra una FAQ por su identificador", r[0] === "FAQ-COMP-006", JSON.stringify(r));
r = ids(busquedaTexto(prueba, "faq", "domicilio", {}, 5));
comprobar("busca también en las condiciones", r.includes("FAQ-DEVO-009"), JSON.stringify(r));
r = ids(busquedaTexto(prueba, "policy", "POL-DEVO-002", {}, 5));
comprobar("encuentra una política por su identificador", r[0] === "POL-DEVO-002#3", JSON.stringify(r));
r = ids(busquedaTexto(prueba, "policy", "devolución", { channel: "online" }, 5));
comprobar("canal en línea: incluye las de todos los canales y excluye tienda", r.includes("POL-DEVO-002#3") && r.includes("POL-DEVO-001#2") && !r.includes("POL-DEVO-003#1"), JSON.stringify(r));
comprobar("no devuelve la política sustituida", !r.includes("POL-DEVO-011#1"), JSON.stringify(r));

print("\nBúsqueda semántica");
const q = vectorDe("devoluciones", 7);
r = ids(busquedaSemantica(prueba, "faq", q, {}, 3));
comprobar("los más cercanos son del tema consultado", r[0].startsWith("FAQ-DEVO") && r[1].startsWith("FAQ-DEVO"), JSON.stringify(r));
r = ids(busquedaSemantica(prueba, "faq", q, {}, 10));
comprobar("no devuelve la FAQ obsoleta", !r.includes("FAQ-DEVO-018") && r.length === 5, JSON.stringify(r));
r = ids(busquedaSemantica(prueba, "faq", q, { category: "discounts" }, 10));
comprobar("filtra por categoría", r.length === 1 && r[0] === "FAQ-DESC-002", JSON.stringify(r));
r = ids(busquedaSemantica(prueba, "faq", q, { productName: "Luna de Azahar" }, 10));
comprobar("filtra por producto", r.length === 1 && r[0] === "FAQ-PROD-003", JSON.stringify(r));
r = ids(busquedaSemantica(prueba, "policy", q, { channel: "store" }, 10));
comprobar("canal tienda: incluye las de todos los canales y excluye en línea", r.includes("POL-DEVO-003#1") && r.includes("POL-DEVO-001#2") && !r.includes("POL-DEVO-002#3"), JSON.stringify(r));
r = ids(busquedaSemantica(prueba, "policy", q, { purchaseOrigin: "online" }, 10));
comprobar("origen en línea: incluye las que no restringen origen", r.includes("POL-DEVO-002#3") && r.includes("POL-DEVO-001#2") && !r.includes("POL-DEVO-003#1"), JSON.stringify(r));
r = ids(busquedaSemantica(prueba, "policy", q, { productCategory: "Hogar" }, 10));
comprobar("categoría de producto: excluye las de otra categoría", !r.includes("POL-INGR-001#1") && r.includes("POL-ENVI-001#1"), JSON.stringify(r));
comprobar("no devuelve la política sustituida", !r.includes("POL-DEVO-011#1"), JSON.stringify(r));

print("\nBúsqueda híbrida");
let h = busquedaHibrida(prueba, "faq", "reembolsan el envío", q, {}, 5).toArray();
comprobar("el primero es el que aparece en las dos búsquedas", h[0]._id === "FAQ-DEVO-009" && h[0].origen.texto > 0 && h[0].origen.semantica > 0, JSON.stringify(h.map((x) => [x._id, x.origen])));
comprobar("indica de qué búsqueda viene cada resultado", h.every((x) => x.origen && "texto" in x.origen && "semantica" in x.origen), JSON.stringify(h.map((x) => x.origen)));
comprobar("no devuelve la FAQ obsoleta", !h.map((x) => x._id).includes("FAQ-DEVO-018"), JSON.stringify(h.map((x) => x._id)));
comprobar("no devuelve el vector en los resultados", h.every((x) => !("faq_embedding" in x)), "trae el vector");
h = busquedaHibrida(prueba, "policy", "sucursal", q, { channel: "store" }, 5).toArray();
comprobar("respeta los filtros en las dos búsquedas", h[0]._id === "POL-DEVO-003#1" && !h.map((x) => x._id).includes("POL-DEVO-002#3"), JSON.stringify(h.map((x) => x._id)));

prueba.dropDatabase();
print("\n" + (fallos === 0 ? "Todas las comprobaciones pasaron." : fallos + " comprobaciones fallaron."));
print("Base de prueba borrada: " + !db.getMongo().getDBNames().includes("wellmart_prueba"));
if (fallos > 0) quit(1);
