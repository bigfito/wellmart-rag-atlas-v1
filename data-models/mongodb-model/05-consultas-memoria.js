// Operaciones de memoria de Wellmart ROC. Es una biblioteca: define funciones y no
// ejecuta nada.
//
//   load("05-consultas-memoria.js")
//   const base = db.getSiblingDB("wellmart")
//
// Corto plazo (RF-03): son las operaciones que debe ofrecer el almacén de Session
// Memory de Spring AI sobre MongoDB.
// Largo plazo (RF-04): memorias aprobadas por un operador, recuperadas por significado.

// Entero de 64 bits, como el cliente_id de PostgreSQL.
function largo(n) {
  return NumberLong(String(n));
}

const DIAS_DE_SESION = 30;
const MESES_DE_MEMORIA = 12;

function caducidadDeSesion(desde) {
  return new Date(desde.getTime() + DIAS_DE_SESION * 24 * 60 * 60 * 1000);
}

function caducidadDeMemoria(desde) {
  const d = new Date(desde.getTime());
  d.setUTCMonth(d.getUTCMonth() + MESES_DE_MEMORIA);
  return d;
}

// ---------------------------------------------------------------- corto plazo

// Crea la conversación. clienteId es opcional: una consulta general no tiene cliente.
function crearSesion(base, sesionId, operador, clienteId) {
  const ahora = new Date();
  const metadata = { principal_name: operador };
  if (clienteId !== undefined && clienteId !== null) metadata.customer_id = largo(clienteId);
  base.session.insertOne({
    _id: sesionId,
    created_at: ahora,
    expires_at: caducidadDeSesion(ahora),
    event_version: largo(0),
    last_seq: largo(0),
    metadata: metadata,
  });
}

// Agrega eventos a la bitácora solo si nadie escribió desde que se leyó la versión.
// Devuelve false, sin escribir nada, cuando la versión ya cambió.
// La aplicación ejecuta los tres pasos dentro de una transacción.
function agregarEventos(base, sesionId, eventos, versionEsperada) {
  const ahora = new Date();
  const caduca = caducidadDeSesion(ahora);
  const sesion = base.session.findOneAndUpdate(
    { _id: sesionId, event_version: largo(versionEsperada) },
    { $inc: { event_version: largo(1), last_seq: largo(eventos.length) }, $set: { expires_at: caduca } },
    { returnDocument: "after" }
  );
  if (!sesion) return false;

  const primero = Number(sesion.last_seq) - eventos.length + 1;
  base.session_event.insertMany(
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
  base.session_event.updateMany({ session_id: sesionId, expires_at: { $ne: caduca } }, { $set: { expires_at: caduca } });
  return true;
}

// Los últimos eventos de la conversación, del más antiguo al más reciente.
function ultimosEventos(base, sesionId, cuantos) {
  return base.session_event
    .find({ session_id: sesionId })
    .sort({ seq: -1 })
    .limit(cuantos)
    .toArray()
    .reverse();
}

// Conversaciones de un cliente, de la más reciente a la más antigua.
function sesionesDeCliente(base, clienteId) {
  return base.session.find({ "metadata.customer_id": largo(clienteId) }).sort({ created_at: -1 });
}

// ---------------------------------------------------------------- largo plazo

// Guarda una memoria que un operador ya aprobó.
//   memoria = { id, clienteId, kind: "fact" | "summary", key, content, vector, sesionId, aprobadaPor }
// Un dato (fact) con la misma clave reemplaza al anterior del mismo cliente.
function guardarMemoria(base, memoria) {
  const ahora = new Date();
  const metadata = {
    customer_id: largo(memoria.clienteId),
    kind: memoria.kind,
    session_id: memoria.sesionId,
    approved_by: memoria.aprobadaPor,
    approved_at: ahora,
    last_used_at: ahora,
    expires_at: caducidadDeMemoria(ahora),
  };
  if (memoria.kind === "fact") {
    metadata.key = memoria.key;
    const anterior = base.customer_memory.findOne(
      { "metadata.customer_id": metadata.customer_id, "metadata.kind": "fact", "metadata.key": memoria.key },
      { _id: 1 }
    );
    if (anterior) {
      base.customer_memory.updateOne(
        { _id: anterior._id },
        { $set: { content: memoria.content, memory_embedding: memoria.vector, metadata: metadata } }
      );
      return anterior._id;
    }
  }
  base.customer_memory.insertOne({ _id: memoria.id, content: memoria.content, metadata: metadata, memory_embedding: memoria.vector });
  return memoria.id;
}

// Las memorias de un cliente más cercanas a la pregunta. Búsqueda exacta: un cliente
// tiene pocas memorias y el filtro deja muy pocos candidatos.
function memoriasRelevantes(base, clienteId, vectorConsulta, limite) {
  return base.customer_memory.aggregate([
    {
      $vectorSearch: {
        index: "memory_vector_index",
        path: "memory_embedding",
        queryVector: vectorConsulta,
        exact: true,
        limit: limite || 5,
        filter: { "metadata.customer_id": largo(clienteId) },
      },
    },
    { $set: { score: { $meta: "vectorSearchScore" } } },
    { $project: { memory_embedding: 0 } },
  ]);
}

// Una memoria que se usó en una respuesta vive 12 meses más.
function renovarUso(base, ids) {
  const ahora = new Date();
  return base.customer_memory.updateMany(
    { _id: { $in: ids } },
    { $set: { "metadata.last_used_at": ahora, "metadata.expires_at": caducidadDeMemoria(ahora) } }
  ).modifiedCount;
}

// Derecho de eliminación (POL-PRIV-003): borra todo lo que MongoDB guarda de un cliente.
function eliminarDatosDeCliente(base, clienteId) {
  const id = largo(clienteId);
  const sesiones = base.session.find({ "metadata.customer_id": id }, { _id: 1 }).toArray().map((s) => s._id);
  return {
    memorias: base.customer_memory.deleteMany({ "metadata.customer_id": id }).deletedCount,
    eventos: base.session_event.deleteMany({ session_id: { $in: sesiones } }).deletedCount,
    sesiones: base.session.deleteMany({ _id: { $in: sesiones } }).deletedCount,
  };
}
