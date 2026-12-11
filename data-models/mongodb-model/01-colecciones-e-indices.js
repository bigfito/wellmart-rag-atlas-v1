// Colecciones, validadores e índices de la base de conocimiento de Wellmart ROC.
// Se puede ejecutar más de una vez: no borra documentos.
//
//   mongosh "<uri>" 01-colecciones-e-indices.js
//
// La base se toma de la variable de entorno WELLMART_DB (por omisión, "wellmart").
// Si los índices de búsqueda ya existen, actualiza su definición.

const NOMBRE_BASE = process.env.WELLMART_DB || "wellmart";
const base = db.getSiblingDB(NOMBRE_BASE);

// voyage-4-large con su dimensión por omisión. Si cambia, hay que volver a
// calcular todos los vectores y recrear los dos índices vectoriales.
const DIMENSIONES = 1024;
const FECHA = "^[0-9]{4}-[0-9]{2}-[0-9]{2}$";

const vector = {
  bsonType: "array",
  minItems: DIMENSIONES,
  maxItems: DIMENSIONES,
  items: { bsonType: "double" },
  description: "Vector de " + DIMENSIONES + " dimensiones calculado con Voyage AI",
};

// ---------------------------------------------------------------- faq

const validadorFaq = {
  $jsonSchema: {
    bsonType: "object",
    required: ["_id", "content", "metadata", "faq_embedding"],
    properties: {
      _id: { bsonType: "string", pattern: "^FAQ-(PROD|COMP|DEVO|DESC|FIDE)-[0-9]{3}$" },
      content: { bsonType: "string", minLength: 1 },
      faq_embedding: vector,
      metadata: {
        bsonType: "object",
        required: [
          "faq_id", "category", "subcategory", "intent", "scope", "question", "answer",
          "keywords", "source", "locale", "is_time_sensitive", "last_verified", "status",
        ],
        properties: {
          faq_id: { bsonType: "string" },
          category: { enum: ["product", "purchase", "returns", "discounts", "loyalty"] },
          subcategory: { bsonType: "string" },
          intent: { bsonType: "string", pattern: "^[a-z0-9_]+$" },
          scope: { enum: ["general", "categoría", "producto"] },
          product_name: { bsonType: "string" },
          question: { bsonType: "string", minLength: 1 },
          alt_questions: { bsonType: "array", items: { bsonType: "string" } },
          answer: { bsonType: "string", minLength: 1 },
          conditions: { bsonType: "string" },
          keywords: { bsonType: "array", minItems: 1, items: { bsonType: "string" } },
          source: { bsonType: "string", minLength: 1 },
          source_refs: { bsonType: "array", items: { bsonType: "string" } },
          locale: { enum: ["es"] },
          is_time_sensitive: { bsonType: "bool" },
          last_verified: { bsonType: "string", pattern: FECHA },
          status: { enum: ["activo", "revisión", "obsoleto"] },
        },
      },
    },
  },
};

// ---------------------------------------------------------------- policy

const validadorPolicy = {
  $jsonSchema: {
    bsonType: "object",
    required: ["_id", "content", "metadata", "policy_embedding"],
    properties: {
      _id: { bsonType: "string", pattern: "^POL-[A-Z]{3,4}-[0-9]{3}#[0-9]+$" },
      content: { bsonType: "string", minLength: 1 },
      policy_embedding: vector,
      metadata: {
        bsonType: "object",
        required: [
          "policy_id", "policy_name", "policy_type", "category", "market", "locale",
          "last_verified", "version", "source", "source_type", "authority_level",
          "is_time_sensitive", "requires_human_escalation", "status",
          "section_number", "section_title",
        ],
        properties: {
          policy_id: { bsonType: "string", pattern: "^POL-[A-Z]{3,4}-[0-9]{3}$" },
          policy_name: { bsonType: "string", minLength: 1 },
          policy_type: { enum: ["policy", "terms", "promotion", "operational"] },
          category: { bsonType: "string" },
          subcategory: { bsonType: "string" },
          market: { enum: ["global"] },
          locale: { enum: ["es"] },
          channel: { enum: ["online", "store", "all"] },
          customer_type: { bsonType: "string" },
          purchase_origin: { enum: ["online", "store", "authorized_seller"] },
          product_category: { bsonType: "string" },
          effective_date: { bsonType: "string", pattern: FECHA },
          expiration_date: { bsonType: "string", pattern: FECHA },
          last_verified: { bsonType: "string", pattern: FECHA },
          version: { bsonType: "int", minimum: 1 },
          supersedes: { bsonType: "string" },
          source: { bsonType: "string", minLength: 1 },
          source_type: { enum: ["official_policy"] },
          authority_level: { bsonType: "int", minimum: 1, maximum: 4 },
          is_time_sensitive: { bsonType: "bool" },
          requires_human_escalation: { bsonType: "bool" },
          related_policy_ids: { bsonType: "array", items: { bsonType: "string" } },
          related_faq_ids: { bsonType: "array", items: { bsonType: "string" } },
          status: { enum: ["active", "under_review", "expired", "superseded", "archived"] },
          section_number: { bsonType: "int", minimum: 1 },
          section_title: { bsonType: "string", minLength: 1 },
        },
      },
    },
  },
};

function asegurarColeccion(nombre, validador) {
  if (base.getCollectionNames().includes(nombre)) {
    base.runCommand({ collMod: nombre, validator: validador, validationLevel: "strict", validationAction: "error" });
  } else {
    base.createCollection(nombre, { validator: validador, validationLevel: "strict", validationAction: "error" });
  }
}

asegurarColeccion("faq", validadorFaq);
asegurarColeccion("policy", validadorPolicy);

// ---------------------------------------------------------------- índices normales

base.faq.createIndex({ "metadata.status": 1, "metadata.category": 1 }, { name: "faq_estado_categoria" });
base.faq.createIndex({ "metadata.source_refs": 1 }, { name: "faq_fuentes" });
base.policy.createIndex(
  { "metadata.policy_id": 1, "metadata.section_number": 1 },
  { name: "policy_seccion_unica", unique: true }
);
base.policy.createIndex({ "metadata.status": 1, "metadata.category": 1 }, { name: "policy_estado_categoria" });

// ---------------------------------------------------------------- índices de búsqueda

// Un campo de filtro del índice vectorial solo sirve para filtrar antes de comparar
// vectores. Las rutas llevan el prefijo "metadata." porque así guarda Spring AI
// los metadatos.
const vectorFaq = {
  fields: [
    { type: "vector", path: "faq_embedding", numDimensions: DIMENSIONES, similarity: "cosine" },
    { type: "filter", path: "metadata.status" },
    { type: "filter", path: "metadata.category" },
    { type: "filter", path: "metadata.product_name" },
  ],
};

const vectorPolicy = {
  fields: [
    { type: "vector", path: "policy_embedding", numDimensions: DIMENSIONES, similarity: "cosine" },
    { type: "filter", path: "metadata.status" },
    { type: "filter", path: "metadata.category" },
    { type: "filter", path: "metadata.product_category" },
    { type: "filter", path: "metadata.channel" },
    { type: "filter", path: "metadata.purchase_origin" },
  ],
};

// Texto en español: "devoluciones" encuentra "devolución". Los campos "token"
// son valores exactos, para filtrar y para buscar un identificador completo.
const textoFaq = {
  analyzer: "lucene.spanish",
  searchAnalyzer: "lucene.spanish",
  mappings: {
    dynamic: false,
    fields: {
      content: { type: "string" },
      metadata: {
        type: "document",
        fields: {
          conditions: { type: "string" },
          keywords: { type: "string" },
          faq_id: { type: "token" },
          status: { type: "token" },
          category: { type: "token" },
          product_name: { type: "token" },
        },
      },
    },
  },
};

const textoPolicy = {
  analyzer: "lucene.spanish",
  searchAnalyzer: "lucene.spanish",
  mappings: {
    dynamic: false,
    fields: {
      content: { type: "string" },
      metadata: {
        type: "document",
        fields: {
          policy_id: { type: "token" },
          status: { type: "token" },
          category: { type: "token" },
          product_category: { type: "token" },
          channel: { type: "token" },
          purchase_origin: { type: "token" },
        },
      },
    },
  },
};

function asegurarIndiceDeBusqueda(coleccion, nombre, tipo, definicion) {
  const existe = coleccion.getSearchIndexes().some((i) => i.name === nombre);
  if (existe) {
    coleccion.updateSearchIndex(nombre, definicion);
  } else {
    coleccion.createSearchIndex(nombre, tipo, definicion);
  }
}

asegurarIndiceDeBusqueda(base.faq, "faq_vector_index", "vectorSearch", vectorFaq);
asegurarIndiceDeBusqueda(base.faq, "faq_text_index", "search", textoFaq);
asegurarIndiceDeBusqueda(base.policy, "policy_vector_index", "vectorSearch", vectorPolicy);
asegurarIndiceDeBusqueda(base.policy, "policy_text_index", "search", textoPolicy);

// Los índices de búsqueda se construyen en segundo plano.
function esperarIndices(segundos) {
  for (let i = 0; i < segundos / 2; i++) {
    const todos = [...base.faq.getSearchIndexes(), ...base.policy.getSearchIndexes()];
    if (todos.length === 4 && todos.every((x) => x.queryable && x.status === "READY")) {
      return true;
    }
    sleep(2000);
  }
  return false;
}

const listos = esperarIndices(180);
print("Base: " + NOMBRE_BASE);
print("Colecciones: " + base.getCollectionNames().filter((n) => ["faq", "policy"].includes(n)).sort().join(", "));
print("Índices de búsqueda consultables: " + (listos ? "sí" : "todavía no; vuelve a revisar con getSearchIndexes()"));
