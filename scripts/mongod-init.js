// Healthcheck de mongod que además inicializa el entorno (idempotente):
//   1. Inicia el replica set rs0 (vía localhost exception si aún no hay usuarios).
//   2. Crea el usuario root.
//   3. Crea/actualiza el usuario de mongot con el rol searchCoordinator.
//   4. Crea el administrador adicional (root + searchCoordinator) si se definió.
// Termina con código 0 solo cuando el nodo es PRIMARY y todo está listo.

const env = process.env;
const rsName = env.MONGO_REPLSET_NAME;
const rsHost = env.MONGO_REPLSET_HOST;
const rootUser = env.MONGO_ROOT_USERNAME;
const rootPwd = env.MONGO_ROOT_PASSWORD;
const mongotUser = env.MONGOT_USERNAME;
const mongotPwd = env.MONGOT_PASSWORD;

const admin = db.getSiblingDB('admin');

function tryAuth() {
  try {
    admin.auth(rootUser, rootPwd);
    return true;
  } catch (e) {
    return false;
  }
}

function waitForPrimary(seconds) {
  for (let i = 0; i < seconds; i++) {
    if (admin.runCommand({ hello: 1 }).isWritablePrimary) return true;
    sleep(1000);
  }
  return false;
}

if (!tryAuth()) {
  // Primer arranque: sin usuarios, se usa la localhost exception.
  const res = admin.runCommand({
    replSetInitiate: { _id: rsName, members: [{ _id: 0, host: rsHost }] },
  });
  if (!res.ok && res.codeName !== 'AlreadyInitialized') {
    throw new Error('replSetInitiate falló: ' + JSON.stringify(res));
  }
  if (!waitForPrimary(30)) throw new Error('rs0 aún no tiene PRIMARY');

  admin.createUser({ user: rootUser, pwd: rootPwd, roles: [{ role: 'root', db: 'admin' }] });
  print('usuario root creado');
  if (!tryAuth()) throw new Error('no se pudo autenticar como root');
}

if (!waitForPrimary(5)) throw new Error('el nodo no es PRIMARY');

if (admin.getUser(mongotUser)) {
  // Mantiene la password sincronizada con .env.
  admin.updateUser(mongotUser, { pwd: mongotPwd, roles: [{ role: 'searchCoordinator', db: 'admin' }] });
} else {
  admin.createUser({ user: mongotUser, pwd: mongotPwd, roles: [{ role: 'searchCoordinator', db: 'admin' }] });
  print('usuario de mongot creado');
}

// Administrador adicional (opcional). Solo se crea si no existe, para no
// sobrescribir cambios de password hechos a mano en la base.
const adminUser = env.MONGO_ADMIN_USERNAME;
const adminPwd = env.MONGO_ADMIN_PASSWORD;
if (adminUser && adminPwd && !admin.getUser(adminUser)) {
  admin.createUser({
    user: adminUser,
    pwd: adminPwd,
    roles: [
      { role: 'root', db: 'admin' },
      { role: 'searchCoordinator', db: 'admin' },
    ],
  });
  print('usuario ' + adminUser + ' creado');
}

print('ok');
