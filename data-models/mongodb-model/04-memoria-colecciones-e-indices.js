// Colecciones, validadores e índices de la memoria de Wellmart ROC.
// Se puede ejecutar más de una vez: no borra documentos.
//
//   mongosh "<uri>" 04-memoria-colecciones-e-indices.js
//
// La base se toma de la variable de entorno WELLMART_DB (por omisión, "wellmart").
//
//   session          una conversación (corto plazo, RF-03)
//   session_event    la bitácora de esa conversación: solo se agregan eventos
//   customer_memory  lo que se recuerda de un cliente entre conversaciones (RF-04)

const NOMBRE_BASE_MEMORIA = process.env.WELLMART_DB || "wellmart";
const baseMemoria = db.getSiblingDB(NOMBRE_BASE_MEMORIA);

// El mismo modelo y la misma dimensión que faq y policy.
const DIMENSIONES_MEMORIA = 1024;

// ---------------------------------------------------------------- session

const validadorSession = {
  $jsonSchema: {
    bsonType: "object",
    required: ["_id", "created_at", "expires_at", "event_version", "last_seq", "metadata"],
    properties: {
      _id: { bsonType: "string", minLength: 1 },
      created_at: { bsonType: "date" },
      expires_at: { bsonType: "date", description: "30 días después del último mensaje" },
      event_version: { bsonType: "long", minimum: 0, description: "Sube en cada escritura a la bitácora" },
      last_seq: { bsonType: "long", minimum: 0, description: "Último número de orden entregado" },
      metadata: {
        bsonType: "object",
        required: ["principal_name"],
        properties: {
          principal_name: { bsonType: "string", minLength: 1, description: "Operador dueño de la conversación" },
          customer_id: { bsonType: "long", description: "cliente_id de PostgreSQL, si la conversación es de un cliente" },
          title: { bsonType: "string" },
        },
      },
    },
  },
};

// ---------------------------------------------------------------- session_event

const validadorSessionEvent = {
  $jsonSchema: {
    bsonType: "object",
    required: ["_id", "session_id", "seq", "timestamp", "event_type", "payload", "metadata", "expires_at"],
    properties: {
      _id: { bsonType: "string", minLength: 1 },
      session_id: { bsonType: "string", minLength: 1 },
      seq: { bsonType: "long", minimum: 1, description: "Orden del evento dentro de su conversación" },
      timestamp: { bsonType: "date" },
      event_type: { bsonType: "string", minLength: 1, description: "MESSAGE, COMPACTION u otro tipo de Spring AI" },
      message_type: { enum: ["USER", "ASSISTANT", "SYSTEM", "TOOL"] },
      message_content: { bsonType: "string", description: "Texto del mensaje, aparte para poder buscarlo" },
      payload: { bsonType: "object", description: "Partes del mensaje, llamadas a herramientas y sus resultados" },
      metadata: {
        bsonType: "object",
        properties: {
          search_type: { enum: ["text", "semantic", "hybrid"] },
          sources: { bsonType: "array", items: { bsonType: "string" } },
          memory_ids: { bsonType: "array", items: { bsonType: "string" } },
        },
      },
      expires_at: { bsonType: "date", description: "Igual que el de su conversación" },
    },
  },
};

// ---------------------------------------------------------------- customer_memory

const validadorCustomerMemory = {
  $jsonSchema: {
    bsonType: "object",
    required: ["_id", "content", "metadata", "memory_embedding"],
    properties: {
      _id: { bsonType: "string", minLength: 1 },
      content: { bsonType: "string", minLength: 1, description: "Lo que se recuerda, en una frase" },
      memory_embedding: {
        bsonType: "array",
        minItems: DIMENSIONES_MEMORIA,
        maxItems: DIMENSIONES_MEMORIA,
        items: { bsonType: "double" },
      },
      metadata: {
        bsonType: "object",
        required: ["customer_id", "kind", "session_id", "approved_by", "approved_at", "last_used_at", "expires_at"],
        properties: {
          customer_id: { bsonType: "long", description: "cliente_id de PostgreSQL" },
          kind: { enum: ["fact", "summary"] },
          key: { bsonType: "string", pattern: "^[a-z0-9_]+$", description: "Solo en los datos: una por cliente" },
          session_id: { bsonType: "string", description: "Conversación en la que se propuso" },
          approved_by: { bsonType: "string", minLength: 1, description: "Operador que aprobó guardarla" },
          approved_at: { bsonType: "date" },
          last_used_at: { bsonType: "date" },
          expires_at: { bsonType: "date", description: "12 meses después del último uso" },
        },
        // Un dato (fact) siempre lleva clave. Un resumen (summary) no la lleva.
        oneOf: [
          { properties: { kind: { enum: ["fact"] } }, required: ["key"] },
          { properties: { kind: { enum: ["summary"] } }, not: { required: ["key"] } },
        ],
      },
    },
  },
};

function asegurarColeccionDeMemoria(nombre, validador) {
  if (baseMemoria.getCollectionNames().includes(nombre)) {
    baseMemoria.runCommand({ collMod: nombre, validator: validador, validationLevel: "strict", validationAction: "error" });
  } else {
    baseMemoria.createCollection(nombre, { validator: validador, validationLevel: "strict", validationAction: "error" });
  }
}

asegurarColeccionDeMemoria("session", validadorSession);
asegurarColeccionDeMemoria("session_event", validadorSessionEvent);
asegurarColeccionDeMemoria("customer_memory", validadorCustomerMemory);

// ---------------------------------------------------------------- índices

// TTL: MongoDB borra el documento cuando llega la fecha del campo.
baseMemoria.session.createIndex({ expires_at: 1 }, { name: "session_caducidad", expireAfterSeconds: 0 });
baseMemoria.session.createIndex(
  { "metadata.customer_id": 1, created_at: -1 },
  { name: "session_cliente", partialFilterExpression: { "metadata.customer_id": { $exists: true } } }
);
baseMemoria.session.createIndex({ "metadata.principal_name": 1, created_at: -1 }, { name: "session_operador" });

baseMemoria.session_event.createIndex({ session_id: 1, seq: 1 }, { name: "evento_orden", unique: true });
baseMemoria.session_event.createIndex({ expires_at: 1 }, { name: "evento_caducidad", expireAfterSeconds: 0 });

baseMemoria.customer_memory.createIndex(
  { "metadata.expires_at": 1 },
  { name: "memoria_caducidad", expireAfterSeconds: 0 }
);
baseMemoria.customer_memory.createIndex(
  { "metadata.customer_id": 1, "metadata.key": 1 },
  { name: "memoria_dato_unico", unique: true, partialFilterExpression: { "metadata.kind": "fact" } }
);
baseMemoria.customer_memory.createIndex(
  { "metadata.customer_id": 1, "metadata.kind": 1, "metadata.approved_at": -1 },
  { name: "memoria_cliente" }
);

// La búsqueda por significado siempre filtra por cliente.
const vectorMemoria = {
  fields: [
    { type: "vector", path: "memory_embedding", numDimensions: DIMENSIONES_MEMORIA, similarity: "cosine" },
    { type: "filter", path: "metadata.customer_id" },
    { type: "filter", path: "metadata.kind" },
  ],
};

if (baseMemoria.customer_memory.getSearchIndexes().some((i) => i.name === "memory_vector_index")) {
  baseMemoria.customer_memory.updateSearchIndex("memory_vector_index", vectorMemoria);
} else {
  baseMemoria.customer_memory.createSearchIndex("memory_vector_index", "vectorSearch", vectorMemoria);
}

let indiceDeMemoriaListo = false;
for (let i = 0; i < 90 && !indiceDeMemoriaListo; i++) {
  const ix = baseMemoria.customer_memory.getSearchIndexes().filter((x) => x.name === "memory_vector_index");
  indiceDeMemoriaListo = ix.length === 1 && ix[0].queryable && ix[0].status === "READY";
  if (!indiceDeMemoriaListo) sleep(2000);
}

print("Base: " + NOMBRE_BASE_MEMORIA);
print("Colecciones de memoria: " + baseMemoria.getCollectionNames().filter((n) => ["session", "session_event", "customer_memory"].includes(n)).sort().join(", "));
print("Índice vectorial de memoria consultable: " + (indiceDeMemoriaListo ? "sí" : "todavía no"));
