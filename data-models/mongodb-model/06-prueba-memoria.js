// Prueba de humo de la memoria: validadores, bitácora, caducidad y memoria de cliente.
// Trabaja en la base desechable "wellmart_prueba" y la borra al terminar.
// No toca la base "wellmart".
//
//   mongosh "<uri>" 06-prueba-memoria.js
//
// Tarda cerca de un minuto: espera a que MongoDB borre por sí solo un documento caducado.
// Los vectores son sintéticos; comprueban el índice y el filtro, no a Voyage AI.

process.env.WELLMART_DB = "wellmart_prueba";
db.getSiblingDB("wellmart_prueba").dropDatabase();
load(__dirname + "/04-memoria-colecciones-e-indices.js");
load(__dirname + "/05-consultas-memoria.js");

const pm = db.getSiblingDB("wellmart_prueba");
const TEMAS_M = { reembolso: 0, envio: 1, producto: 2 };

function vectorTema(tema, variante) {
  const v = [];
  let norma = 0;
  for (let i = 0; i < 1024; i++) {
    const x = (Math.floor(i / 300) === TEMAS_M[tema] ? 1 : 0) + 0.05 * Math.sin((i + 1) * (variante + 1));
    v.push(x);
    norma += x * x;
  }
  norma = Math.sqrt(norma);
  return v.map((x) => x / norma);
}

let fallosM = 0;
function comprobarM(nombre, condicion, detalle) {
  if (!condicion) fallosM++;
  print((condicion ? "  ok     " : "  FALLA  ") + nombre + (condicion ? "" : "  ->  " + detalle));
}
function codigoDe(operacion) {
  try {
    operacion();
    return 0;
  } catch (e) {
    return e.code || (e.writeErrors && e.writeErrors[0] && e.writeErrors[0].code) || -1;
  }
}
function evento(id, tipo, texto, extra) {
  return Object.assign({ id: id, messageType: tipo, text: texto, payload: { parts: [{ type: "text", text: texto }] } }, extra || {});
}

// Un documento ya caducado, para comprobar al final que MongoDB lo borra solo.
const ayer = new Date(Date.now() - 24 * 60 * 60 * 1000);
pm.session.insertOne({ _id: "s-caducada", created_at: ayer, expires_at: ayer, event_version: largo(1), last_seq: largo(1), metadata: { principal_name: "ana.operadora" } });
pm.session_event.insertOne({ _id: "e-caducado", session_id: "s-caducada", seq: largo(1), timestamp: ayer, event_type: "MESSAGE", message_type: "USER", message_content: "mensaje viejo", payload: {}, metadata: {}, expires_at: ayer });
const inicioTtl = Date.now();

print("\nValidadores");
comprobarM("rechaza una conversación sin operador", codigoDe(() => pm.session.insertOne({ _id: "s-mala", created_at: new Date(), expires_at: new Date(), event_version: largo(0), last_seq: largo(0), metadata: {} })) === 121, "la aceptó");
comprobarM("rechaza un evento con un tipo de mensaje que no existe", codigoDe(() => pm.session_event.insertOne({ _id: "e-malo", session_id: "s1", seq: largo(99), timestamp: new Date(), event_type: "MESSAGE", message_type: "ROBOT", payload: {}, metadata: {}, expires_at: new Date() })) === 121, "lo aceptó");
const base1 = { customer_id: largo(7), session_id: "s1", approved_by: "ana.operadora", approved_at: new Date(), last_used_at: new Date(), expires_at: new Date(Date.now() + 1e9) };
comprobarM("rechaza un dato de cliente sin clave", codigoDe(() => pm.customer_memory.insertOne({ _id: "m-malo-1", content: "x", metadata: Object.assign({ kind: "fact" }, base1), memory_embedding: vectorTema("envio", 1) })) === 121, "lo aceptó");
comprobarM("rechaza un resumen con clave", codigoDe(() => pm.customer_memory.insertOne({ _id: "m-malo-2", content: "x", metadata: Object.assign({ kind: "summary", key: "algo" }, base1), memory_embedding: vectorTema("envio", 1) })) === 121, "lo aceptó");
comprobarM("rechaza una memoria sin operador que la apruebe", codigoDe(() => { const m = Object.assign({ kind: "summary" }, base1); delete m.approved_by; pm.customer_memory.insertOne({ _id: "m-malo-3", content: "x", metadata: m, memory_embedding: vectorTema("envio", 1) }); }) === 121, "la aceptó");
comprobarM("rechaza un vector que no tiene 1024 dimensiones", codigoDe(() => pm.customer_memory.insertOne({ _id: "m-malo-4", content: "x", metadata: Object.assign({ kind: "summary" }, base1), memory_embedding: [0.1, 0.2] })) === 121, "lo aceptó");

print("\nConversación actual (corto plazo)");
crearSesion(pm, "s1", "ana.operadora", 7);
crearSesion(pm, "s2", "ana.operadora", 8);
crearSesion(pm, "s3", "luis.operador");
comprobarM("una consulta general no lleva cliente", !("customer_id" in pm.session.findOne({ _id: "s3" }).metadata), "tiene cliente");
let ok = agregarEventos(pm, "s1", [evento("e1", "USER", "¿Dónde está el pedido WM-0016?"), evento("e2", "ASSISTANT", "Va retrasado; la entrega estimada ya venció.", { metadata: { search_type: "hybrid", sources: ["POL-ENVI-004#1"] } })], 0);
comprobarM("agrega un turno y sube la versión", ok && Number(pm.session.findOne({ _id: "s1" }).event_version) === 1, "no escribió");
ok = agregarEventos(pm, "s1", [evento("e3", "USER", "escritura con versión vieja")], 0);
comprobarM("rechaza una escritura con versión vieja y no escribe nada", ok === false && pm.session_event.countDocuments({ session_id: "s1" }) === 2, "escribió");
ok = agregarEventos(pm, "s1", [evento("e3", "USER", "¿Y puedo pedir el reembolso?"), evento("e4", "ASSISTANT", "Sí, si la paquetería confirma el extravío.")], 1);
const orden = pm.session_event.find({ session_id: "s1" }).sort({ seq: 1 }).toArray().map((e) => Number(e.seq));
comprobarM("los eventos quedan numerados en orden", ok && JSON.stringify(orden) === "[1,2,3,4]", JSON.stringify(orden));
comprobarM("no admite dos eventos con el mismo orden", codigoDe(() => pm.session_event.insertOne({ _id: "e-dup", session_id: "s1", seq: largo(2), timestamp: new Date(), event_type: "MESSAGE", payload: {}, metadata: {}, expires_at: new Date(Date.now() + 1e9) })) === 11000, "lo aceptó");
const vista = ultimosEventos(pm, "s1", 3).map((e) => e._id);
comprobarM("devuelve los últimos eventos, del más antiguo al más reciente", JSON.stringify(vista) === '["e2","e3","e4"]', JSON.stringify(vista));
const s1 = pm.session.findOne({ _id: "s1" });
const dias = (s1.expires_at - new Date()) / 86400000;
comprobarM("la conversación caduca 30 días después del último mensaje", dias > 29.9 && dias <= 30, dias.toFixed(2) + " días");
comprobarM("todos sus eventos caducan el mismo día", pm.session_event.countDocuments({ session_id: "s1", expires_at: s1.expires_at }) === 4, "fechas distintas");
comprobarM("guarda el tipo de búsqueda y las fuentes del turno", pm.session_event.findOne({ _id: "e2" }).metadata.sources[0] === "POL-ENVI-004#1", "sin fuentes");
comprobarM("lista las conversaciones de un cliente", sesionesDeCliente(pm, 7).toArray().map((s) => s._id).join() === "s1", "otra lista");

print("\nMemoria del cliente (largo plazo)");
const m1 = guardarMemoria(pm, { id: "m1", clienteId: 7, kind: "fact", key: "refund_preference", content: "Prefiere el reembolso al método de pago original.", vector: vectorTema("reembolso", 1), sesionId: "s1", aprobadaPor: "ana.operadora" });
guardarMemoria(pm, { id: "m2", clienteId: 7, kind: "fact", key: "delivery_preference", content: "Pide que los envíos lleguen a la recepción de su edificio.", vector: vectorTema("envio", 1), sesionId: "s1", aprobadaPor: "ana.operadora" });
guardarMemoria(pm, { id: "m3", clienteId: 7, kind: "summary", content: "Reportó el retraso del pedido WM-0016; se abrió seguimiento con la paquetería.", vector: vectorTema("envio", 2), sesionId: "s1", aprobadaPor: "ana.operadora" });
guardarMemoria(pm, { id: "m4", clienteId: 8, kind: "fact", key: "refund_preference", content: "Prefiere el reembolso en tarjeta de regalo.", vector: vectorTema("reembolso", 2), sesionId: "s2", aprobadaPor: "ana.operadora" });
const m1b = guardarMemoria(pm, { id: "m5", clienteId: 7, kind: "fact", key: "refund_preference", content: "Prefiere el reembolso en tarjeta de regalo.", vector: vectorTema("reembolso", 3), sesionId: "s1", aprobadaPor: "luis.operador" });
const pref = pm.customer_memory.find({ "metadata.customer_id": largo(7), "metadata.key": "refund_preference" }).toArray();
comprobarM("un dato con la misma clave reemplaza al anterior", m1 === "m1" && m1b === "m1" && pref.length === 1 && pref[0].content.includes("tarjeta de regalo") && pref[0].metadata.approved_by === "luis.operador", JSON.stringify(pref.map((p) => p.content)));
comprobarM("no admite dos datos con la misma clave para un cliente", codigoDe(() => pm.customer_memory.insertOne({ _id: "m-dup", content: "x", metadata: Object.assign({ kind: "fact", key: "refund_preference" }, base1), memory_embedding: vectorTema("envio", 1) })) === 11000, "lo aceptó");
comprobarM("un cliente puede tener varios resúmenes", codigoDe(() => guardarMemoria(pm, { id: "m6", clienteId: 7, kind: "summary", content: "Preguntó por la crema Luna de Azahar.", vector: vectorTema("producto", 1), sesionId: "s1", aprobadaPor: "ana.operadora" })) === 0, "lo rechazó");
const meses = (pm.customer_memory.findOne({ _id: "m2" }).metadata.expires_at - new Date()) / 86400000;
comprobarM("una memoria caduca 12 meses después de su último uso", meses > 364 && meses < 367, meses.toFixed(1) + " días");

// Los documentos nuevos tardan un momento en llegar al índice vectorial.
sleep(5000);
let r = memoriasRelevantes(pm, 7, vectorTema("envio", 9), 2).toArray().map((x) => x._id);
comprobarM("recupera por significado las memorias más cercanas a la pregunta", JSON.stringify(r.slice().sort()) === '["m2","m3"]', JSON.stringify(r));
r = memoriasRelevantes(pm, 7, vectorTema("reembolso", 9), 10).toArray().map((x) => x._id);
comprobarM("nunca devuelve memorias de otro cliente", r.length === 4 && !r.includes("m4") && r[0] === "m1", JSON.stringify(r));
comprobarM("no devuelve el vector en los resultados", memoriasRelevantes(pm, 7, vectorTema("envio", 9), 1).toArray().every((x) => !("memory_embedding" in x)), "trae el vector");
const antes = pm.customer_memory.findOne({ _id: "m3" }).metadata.expires_at;
sleep(1100);
comprobarM("usar una memoria renueva su caducidad", renovarUso(pm, ["m3"]) === 1 && pm.customer_memory.findOne({ _id: "m3" }).metadata.expires_at > antes, "no cambió");

print("\nDerecho de eliminación");
const borrado = eliminarDatosDeCliente(pm, 7);
comprobarM("borra memorias, conversaciones y eventos del cliente", borrado.memorias === 4 && borrado.sesiones === 1 && borrado.eventos === 4, JSON.stringify(borrado));
comprobarM("no toca los datos de otros clientes", pm.customer_memory.countDocuments({ "metadata.customer_id": largo(8) }) === 1 && pm.session.countDocuments({ _id: { $in: ["s2", "s3"] } }) === 2, "borró de más");
sleep(4000);
comprobarM("el cliente eliminado ya no aparece en la búsqueda", memoriasRelevantes(pm, 7, vectorTema("envio", 9), 5).toArray().length === 0, "sigue apareciendo");

print("\nCaducidad automática");
let borradoSolo = false;
while (!borradoSolo && Date.now() - inicioTtl < 150000) {
  borradoSolo = pm.session.countDocuments({ _id: "s-caducada" }) === 0 && pm.session_event.countDocuments({ _id: "e-caducado" }) === 0;
  if (!borradoSolo) sleep(3000);
}
comprobarM("MongoDB borra sola una conversación caducada y sus eventos", borradoSolo, "siguen después de " + Math.round((Date.now() - inicioTtl) / 1000) + " s");

pm.dropDatabase();
print("\n" + (fallosM === 0 ? "Todas las comprobaciones pasaron." : fallosM + " comprobaciones fallaron."));
print("Base de prueba borrada: " + !db.getMongo().getDBNames().includes("wellmart_prueba"));
if (fallosM > 0) quit(1);
