// Operaciones de memoria de Wellmart ROC. Es una biblioteca: define funciones y no
// ejecuta nada.
//
//   load("05-consultas-memoria.js")
//   const base = db.getSiblingDB("wellmart")
//
// Corto plazo (RF-03): son las operaciones que debe ofrecer el almacén de Session
// Memory de Spring AI sobre MongoDB.
// Largo plazo (RF-04): memorias aprobadas por un operador, recuperadas por significado.
//
// Vigencia (MDB-07): el borrado físico por TTL en MongoDB no es instantáneo (corre cada
// ~60 s). Todas las lecturas y actualizaciones filtran además expires_at > ahora para
// impedir leer o resucitar registros ya vencidos.
// Aislamiento (MDB-06): toda operación sobre datos de cliente valida que clienteId sea
// un entero positivo y restringe la consulta o escritura a ese customer_id.

// Entero de 64 bits, como el cliente_id de PostgreSQL.
function largo(n) {
  return NumberLong(String(n));
}

// Valida que clienteId sea un entero positivo escalar antes de convertirlo a Long.
function idClienteValido(clienteId) {
  if (clienteId === undefined || clienteId === null || typeof clienteId === "boolean") {
    throw new Error("Se requiere un clienteId entero positivo.");
  }
  if (typeof clienteId === "object") {
    const tipoBson = clienteId._bsontype || (clienteId.constructor && clienteId.constructor.name);
    if (tipoBson !== "Long" && tipoBson !== "Int32") {
      throw new Error("clienteId inválido: debe ser un entero positivo.");
    }
  }
  const texto = String(clienteId).trim();
  if (!/^[1-9][0-9]*$/.test(texto)) {
    throw new Error("clienteId inválido: debe ser un entero positivo.");
  }
  return NumberLong(texto);
}

const DIAS_DE_SESION = 30;
const MESES_DE_MEMORIA = 12;
// Tamaños de página del historial de conversaciones de un cliente.
const TAMANOS_DE_PAGINA = [50, 75, 100];

function caducidadDeSesion(desde) {
  return new Date(desde.getTime() + DIAS_DE_SESION * 24 * 60 * 60 * 1000);
}

function caducidadDeMemoria(desde) {
  const d = new Date(desde.getTime());
  d.setUTCMonth(d.getUTCMonth() + MESES_DE_MEMORIA);
  return d;
}

// Ejecuta "operacion" dentro de una transacción: o se escribe todo o no se escribe nada.
function enTransaccion(base, operacion) {
  const sesionDeBase = base.getMongo().startSession();
  try {
    let resultado;
    sesionDeBase.withTransaction(() => {
      resultado = operacion(sesionDeBase.getDatabase(base.getName()));
    });
    return resultado;
  } finally {
    sesionDeBase.endSession();
  }
}

function sesionVigente(base, sesionId, ahora) {
  return base.session.countDocuments({ _id: sesionId, expires_at: { $gt: ahora } }, { limit: 1 }) === 1;
}

// ---------------------------------------------------------------- corto plazo

// Crea la conversación. clienteId es opcional: una consulta general no tiene cliente.
function crearSesion(base, sesionId, operador, clienteId) {
  const ahora = new Date();
  const metadata = { principal_name: operador };
  if (clienteId !== undefined && clienteId !== null) metadata.customer_id = idClienteValido(clienteId);
  base.session.insertOne({
    _id: sesionId,
    created_at: ahora,
    expires_at: caducidadDeSesion(ahora),
    event_version: largo(0),
    last_seq: largo(0),
    metadata: metadata,
  });
}

// Agrega eventos a la bitácora solo si la conversación sigue vigente y nadie escribió
// desde que se leyó la versión. Devuelve false, sin escribir nada, cuando la versión
// ya cambió o cuando la conversación ya caducó.
// Son tres pasos dentro de una transacción:
//   1. Sube la versión de la conversación vigente, reserva los números de orden y mueve su caducidad.
//   2. Inserta los eventos nuevos.
//   3. Mueve la caducidad de los eventos anteriores a la misma fecha.
// El paso 3 solo toca expires_at. El contenido de un evento ya escrito no cambia nunca.
function agregarEventos(base, sesionId, eventos, versionEsperada) {
  return enTransaccion(base, (b) => {
    const ahora = new Date();
    const caduca = caducidadDeSesion(ahora);
    const sesion = b.session.findOneAndUpdate(
      { _id: sesionId, event_version: largo(versionEsperada), expires_at: { $gt: ahora } },
      { $inc: { event_version: largo(1), last_seq: largo(eventos.length) }, $set: { expires_at: caduca } },
      { returnDocument: "after" }
    );
    if (!sesion) return false;

    const primero = Number(sesion.last_seq) - eventos.length + 1;
    b.session_event.insertMany(
      eventos.map((e, i) => {
        const doc = {
          _id: e.id,
          session_id: sesionId,
          seq: largo(primero + i),
          timestamp: ahora,
          event_type: e.eventType || "MESSAGE",
          payload: e.payload || {},
          metadata: e.metadata || {},
          expires_at: caduca,
        };
        if (e.messageType) doc.message_type = e.messageType;
        if (e.text) doc.message_content = e.text;
        return doc;
      })
    );
    // Toda la conversación caduca junta: 30 días después del último mensaje.
    b.session_event.updateMany({ session_id: sesionId, expires_at: { $ne: caduca } }, { $set: { expires_at: caduca } });
    return true;
  });
}

// Los últimos eventos del registro completo de una conversación vigente, del más antiguo
// al más reciente. No tiene en cuenta las compactaciones: para lo que se envía al modelo,
// usar vistaActiva.
function ultimosEventos(base, sesionId, cuantos) {
  const ahora = new Date();
  if (!sesionVigente(base, sesionId, ahora)) return [];
  return base.session_event
    .find({ session_id: sesionId, expires_at: { $gt: ahora } })
    .sort({ seq: -1 })
    .limit(cuantos)
    .toArray()
    .reverse();
}

// La compactación más reciente de una conversación vigente, o null si no hay ninguna.
function ultimaCompactacion(base, sesionId, instante) {
  const ahora = instante || new Date();
  if (!sesionVigente(base, sesionId, ahora)) return null;
  return (
    base.session_event
      .find({ session_id: sesionId, event_type: "COMPACTION", expires_at: { $gt: ahora } })
      .sort({ seq: -1 })
      .limit(1)
      .toArray()[0] || null
  );
}

// La vista activa: lo que se envía al modelo. Sin compactación es el registro completo.
// Con compactación son los eventos que nombra la más reciente, en ese orden, y después
// todo lo agregado desde ella. idsNombrados son esos identificadores: Spring AI los
// guarda en el payload del evento COMPACTION y el almacén los lee con su códec.
function vistaActiva(base, sesionId, idsNombrados) {
  const ahora = new Date();
  if (!sesionVigente(base, sesionId, ahora)) return [];
  const frontera = ultimaCompactacion(base, sesionId, ahora);
  if (!frontera) {
    return base.session_event.find({ session_id: sesionId, expires_at: { $gt: ahora } }).sort({ seq: 1 }).toArray();
  }
  const ids = idsNombrados || [];
  const porId = {};
  base.session_event.find({ session_id: sesionId, _id: { $in: ids }, expires_at: { $gt: ahora } }).forEach((e) => {
    porId[e._id] = e;
  });
  const nombrados = ids.filter((id) => porId[id]).map((id) => porId[id]);
  const posteriores = base.session_event
    .find({ session_id: sesionId, seq: { $gt: frontera.seq }, _id: { $nin: ids }, expires_at: { $gt: ahora } })
    .sort({ seq: 1 })
    .toArray();
  return nombrados.concat(posteriores);
}

// Los eventos de un turno de una conversación vigente, en orden. Con ellos se arma el
// rastro de la respuesta (RF-10).
function eventosDeTurno(base, sesionId, turnoId) {
  const ahora = new Date();
  if (!sesionVigente(base, sesionId, ahora)) return [];
  return base.session_event
    .find({ session_id: sesionId, "metadata.turn_id": turnoId, expires_at: { $gt: ahora } })
    .sort({ seq: 1 })
    .toArray();
}

// Historial de conversaciones vigentes de un cliente, una página.
//   opciones = { orden: "desc" | "asc", pagina: 1, 2, 3..., tamano: 50 | 75 | 100 }
// Por omisión: de la más reciente a la más antigua, primera página, 50 por página.
function sesionesDeCliente(base, clienteId, opciones) {
  const idCliente = idClienteValido(clienteId);
  const o = opciones || {};
  const tamano = o.tamano || TAMANOS_DE_PAGINA[0];
  if (!TAMANOS_DE_PAGINA.includes(tamano)) throw new Error("El tamaño de página debe ser 50, 75 o 100.");
  const pagina = Math.max(1, o.pagina || 1);
  const ahora = new Date();
  const filtro = { "metadata.customer_id": idCliente, expires_at: { $gt: ahora } };
  return {
    total: base.session.countDocuments(filtro),
    pagina: pagina,
    tamano: tamano,
    sesiones: base.session
      .find(filtro)
      .sort({ created_at: o.orden === "asc" ? 1 : -1, _id: 1 })
      .skip((pagina - 1) * tamano)
      .limit(tamano)
      .toArray(),
  };
}

// ---------------------------------------------------------------- largo plazo

// Guarda una memoria que un operador ya aprobó.
//   memoria = { id, clienteId, kind: "fact" | "summary", key, content, vector, sesionId, aprobadaPor }
// Un dato (fact) con la misma clave reemplaza al anterior del mismo cliente, en una
// sola operación. Si dos operadores guardan la misma clave a la vez, el índice único
// rechaza a uno y este reintenta: entonces reemplaza al otro.
function guardarMemoria(base, memoria) {
  const idCliente = idClienteValido(memoria.clienteId);
  const ahora = new Date();
  const metadata = {
    customer_id: idCliente,
    kind: memoria.kind,
    session_id: memoria.sesionId,
    approved_by: memoria.aprobadaPor,
    approved_at: ahora,
    last_used_at: ahora,
    expires_at: caducidadDeMemoria(ahora),
  };
  if (memoria.kind !== "fact") {
    base.customer_memory.insertOne({ _id: memoria.id, content: memoria.content, metadata: metadata, memory_embedding: memoria.vector });
    return memoria.id;
  }
  metadata.key = memoria.key;
  const filtro = { "metadata.customer_id": metadata.customer_id, "metadata.kind": "fact", "metadata.key": memoria.key };
  const cambio = {
    $set: { content: memoria.content, memory_embedding: memoria.vector, metadata: metadata },
    $setOnInsert: { _id: memoria.id },
  };
  for (let intento = 0; ; intento++) {
    try {
      return base.customer_memory.findOneAndUpdate(filtro, cambio, { upsert: true, returnDocument: "after", projection: { _id: 1 } })._id;
    } catch (e) {
      if (e.code !== 11000 || intento > 0) throw e;
    }
  }
}

// Las memorias vigentes de un cliente más cercanas a la pregunta. Búsqueda exacta: un
// cliente tiene pocas memorias y el filtro deja muy pocos candidatos.
// Recuperar una memoria no renueva su caducidad. Solo se renuevan, con renovarUso, las
// que la respuesta usó: las que quedan en metadata.memory_ids del evento de la respuesta.
function memoriasRelevantes(base, clienteId, vectorConsulta, limite) {
  const idCliente = idClienteValido(clienteId);
  const ahora = new Date();
  return base.customer_memory.aggregate([
    {
      $vectorSearch: {
        index: "memory_vector_index",
        path: "memory_embedding",
        queryVector: vectorConsulta,
        exact: true,
        limit: limite || 5,
        filter: {
          $and: [
            { "metadata.customer_id": idCliente },
            { "metadata.expires_at": { $gt: ahora } },
          ],
        },
      },
    },
    { $match: { "metadata.customer_id": idCliente, "metadata.expires_at": { $gt: ahora } } },
    { $set: { score: { $meta: "vectorSearchScore" } } },
    { $project: { memory_embedding: 0 } },
  ]);
}

// Una memoria vigente del cliente que se usó en una respuesta vive 12 meses más.
// Restringe la escritura al customer_id indicado (MDB-06) y a memorias no vencidas (MDB-07).
function renovarUso(base, clienteId, ids) {
  const idCliente = idClienteValido(clienteId);
  if (!Array.isArray(ids) || ids.length === 0) return 0;
  const ahora = new Date();
  return base.customer_memory.updateMany(
    {
      _id: { $in: ids },
      "metadata.customer_id": idCliente,
      "metadata.expires_at": { $gt: ahora },
    },
    { $set: { "metadata.last_used_at": ahora, "metadata.expires_at": caducidadDeMemoria(ahora) } }
  ).modifiedCount;
}

// Derecho de eliminación (POL-PRIV-003): borra todo lo que MongoDB guarda de un cliente,
// en una transacción. Si algo falla, no se borra nada.
function eliminarDatosDeCliente(base, clienteId) {
  const id = idClienteValido(clienteId);
  return enTransaccion(base, (b) => {
    const sesiones = b.session.find({ "metadata.customer_id": id }, { _id: 1 }).toArray().map((s) => s._id);
    return {
      memorias: b.customer_memory.deleteMany({ "metadata.customer_id": id }).deletedCount,
      eventos: b.session_event.deleteMany({ session_id: { $in: sesiones } }).deletedCount,
      sesiones: b.session.deleteMany({ _id: { $in: sesiones } }).deletedCount,
    };
  });
}
