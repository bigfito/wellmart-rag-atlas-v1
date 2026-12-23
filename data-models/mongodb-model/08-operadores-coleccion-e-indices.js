// Colección, validador e índice de los operadores que inician sesión en Wellmart ROC
// (RF-29 y RF-38). Se puede ejecutar más de una vez: no borra documentos.
//
//   mongosh "<uri de administrador>" 08-operadores-coleccion-e-indices.js
//
// La base se toma de la variable de entorno WELLMART_DB (por omisión, "wellmart").
// El nombre de la colección se toma de WELLMART_COLECCION_OPERADORES, la misma
// variable que lee la aplicación (wellmart.acceso.coleccion). Por omisión es
// "USUARIO", que se conserva para la base, el seed y la toolchain de migración.
// El laboratorio local (Community) se construye con WELLMART_COLECCION_OPERADORES=usuario
// (colección "usuario", la que fija application-local.yml). El perfil atlas también usa
// "usuario" en minúscula: en Atlas ejecuta este script con
// WELLMART_COLECCION_OPERADORES=usuario.
// MongoDB distingue mayúsculas en los nombres de colección: el nombre creado aquí
// debe coincidir con el que lee la aplicación y con los roles de 07-usuarios-y-roles.js.
//
//   USUARIO / usuario  Un operador. Son los usuarios de la aplicación, no los de
//                      MongoDB: esos los crea 07-usuarios-y-roles.js.
//
// La prueba de humo 09-prueba-operadores.js carga este script sobre la base
// desechable y toma el nombre de la misma variable WELLMART_COLECCION_OPERADORES
// (por omisión "USUARIO"): ejecútala con el mismo valor que este script
// (WELLMART_COLECCION_OPERADORES=usuario en el laboratorio local).
//
// Este script no da de alta a nadie: MongoDB no calcula hashes BCrypt. De eso se
// encarga la aplicación, con el perfil seed.
//
// El validador es cerrado: rechaza cualquier campo que no esté en la lista. Así, una
// contraseña en texto plano no cabe ni en passwordHash ni en un campo aparte.
// Los patrones terminan en \z y no en $, que admite un salto de línea al final.

const NOMBRE_BASE_OPERADORES = process.env.WELLMART_DB || "wellmart";
const NOMBRE_COLECCION_OPERADORES = process.env.WELLMART_COLECCION_OPERADORES || "USUARIO";
if (["faq", "policy", "session", "session_event", "customer_memory"].includes(NOMBRE_COLECCION_OPERADORES)) {
  throw new Error("WELLMART_COLECCION_OPERADORES no puede coincidir con otra colección de Wellmart.");
}
const baseOperadores = db.getSiblingDB(NOMBRE_BASE_OPERADORES);

const validadorUsuario = {
  $jsonSchema: {
    bsonType: "object",
    required: ["_id", "username", "passwordHash", "displayName"],
    additionalProperties: false,
    properties: {
      _id: { bsonType: "objectId" },
      username: {
        bsonType: "string",
        pattern: "^[a-z0-9][a-z0-9._-]{2,63}\\z",
        description: "Ya normalizado: en minúsculas y sin espacios. Es el principal_name de session",
      },
      passwordHash: {
        bsonType: "string",
        pattern: "^\\$2[aby]\\$12\\$[./A-Za-z0-9]{53}\\z",
        description: "Hash BCrypt con factor de costo 12. Nunca la contraseña",
      },
      displayName: {
        bsonType: "string",
        pattern: "\\S",
        description: "Nombre que se muestra en pantalla",
      },
    },
  },
};

if (baseOperadores.getCollectionNames().includes(NOMBRE_COLECCION_OPERADORES)) {
  baseOperadores.runCommand({ collMod: NOMBRE_COLECCION_OPERADORES, validator: validadorUsuario, validationLevel: "strict", validationAction: "error" });
} else {
  baseOperadores.createCollection(NOMBRE_COLECCION_OPERADORES, { validator: validadorUsuario, validationLevel: "strict", validationAction: "error" });
}

// El índice conserva el nombre usuario_username con cualquier nombre de colección.
baseOperadores.getCollection(NOMBRE_COLECCION_OPERADORES).createIndex({ username: 1 }, { name: "usuario_username", unique: true });

print("Base: " + NOMBRE_BASE_OPERADORES);
print("Colección " + NOMBRE_COLECCION_OPERADORES + " lista, con " + baseOperadores.getCollection(NOMBRE_COLECCION_OPERADORES).countDocuments({}) + " operadores.");
