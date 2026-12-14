"""Operaciones RF-64. Solo el modo aplicar con confirmación permite insertar en Atlas."""

import argparse
import json
import os
import re
import sys
from contextlib import ExitStack
from datetime import UTC, datetime
from pathlib import Path

from pymongo import MongoClient
from pymongo.database import Database
from pymongo.errors import PyMongoError

from migration.archivo_cifrado import guardar, recuperar
from migration.preparacion_traslado import Instantanea, _COLECCIONES, _OPERATIVAS, planificar
from migration.respaldo import _contenido, capturar
from migration.sincronizacion_atlas import sincronizar
from migration.verificacion_posterior import verificar, verificar_indices

_HOST = re.compile(r"(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+mongodb\.net")
_IDENTIDAD = "wellmart_migracion"
_LOCAL = "wellmart_app"


def _variable(nombre: str) -> str:
    valor = os.environ.get(nombre)
    if not valor or not valor.strip():
        raise ValueError(f"Falta {nombre}.")
    return valor


def _destinos() -> tuple[str, int]:
    host = _variable("WELLMART_ATLAS_HOST")
    if not host.isascii():
        raise ValueError("El host debe coincidir con el nombre DNS proporcionado por Atlas.")
    host = host.lower()
    puerto = int(os.environ.get("MONGO_PORT", "27017"))
    if len(host) > 253 or not _HOST.fullmatch(host) or not 1 <= puerto <= 65535:
        raise ValueError("Revisa el host SRV y el puerto local.")
    return host, puerto


def _conectar(pila: ExitStack, host: str, puerto: int) -> tuple[Database, Database]:
    comunes = dict(authSource="admin", tz_aware=True, retryWrites=False, serverSelectionTimeoutMS=10000)
    local = pila.enter_context(MongoClient(
        "127.0.0.1", puerto, directConnection=True, username=_LOCAL,
        password=_variable("WELLMART_LOCAL_PASSWORD"), **comunes
    ))
    remoto = pila.enter_context(MongoClient(
        f"mongodb+srv://{host}/wellmart", tls=True, username=_IDENTIDAD,
        password=_variable("WELLMART_MIGRACION_PASSWORD"), **comunes
    ))
    return local["wellmart"], remoto["wellmart"]


def _permisos(info: dict) -> None:
    # Una segunda asignación de roles podría ampliar el acceso de la cuenta temporal.
    esperados = {n: {"find", "listIndexes", "listSearchIndexes"} for n in _COLECCIONES}
    for nombre in _OPERATIVAS:
        esperados[nombre].add("insert")
    efectivos = {n: set() for n in _COLECCIONES}
    for linea in info.get("authenticatedUserPrivileges", []):
        recurso = linea["resource"]
        nombre = recurso.get("collection")
        if nombre not in efectivos or recurso != {"db": "wellmart", "collection": nombre}:
            raise ValueError("El alcance de la cuenta de migración excede las colecciones previstas.")
        efectivos[nombre].update(linea["actions"])
    if efectivos != esperados:
        raise ValueError("Los privilegios de la cuenta de migración no coinciden con el plan.")


def _identidades(local: Database, atlas: Database) -> None:
    for base, usuario in ((local, _LOCAL), (atlas, _IDENTIDAD)):
        info = base.command("connectionStatus", showPrivileges=base is atlas)["authInfo"]
        if info.get("authenticatedUsers") != [{"user": usuario, "db": "admin"}]:
            raise ValueError("Identidad de conexión distinta de la prevista.")
        if base is atlas:
            _permisos(info)
    if local.command("hello").get("setName") != "rs0":
        raise ValueError("Réplica de origen incorrecta.")


def _archivos(
    carpeta: Path, host: str, puerto: int, crear: bool, local: Database, atlas: Database
) -> tuple[Instantanea, Instantanea]:
    claves = [bytes.fromhex(_variable(f"WELLMART_CLAVE_{n}")) for n in ("LOCAL", "ATLAS")]
    if claves[0] == claves[1] or any(len(k) != 32 for k in claves):
        raise ValueError("Se requieren dos claves independientes de 32 bytes.")
    rutas = [carpeta / "local.bson.enc", carpeta / "atlas.bson.enc"]
    if crear and any(p.exists() for p in rutas):
        raise ValueError("Usa una carpeta nueva para el par de respaldos.")
    archivos = zip(rutas, claves, (f"local:{puerto}", f"atlas:{host}"), (local, atlas), strict=True)
    copias = []
    for ruta, clave, contexto, base in archivos:
        if crear:
            inicial = capturar(base)
            guardar(ruta, inicial, clave, contexto)
        copia = recuperar(ruta, clave, contexto)
        if crear and _contenido(inicial) != _contenido(copia):
            raise ValueError("El contenido recuperado difiere de la captura.")
        copias.append(copia)
    return copias[0], copias[1]


def ejecutar(modo: str, carpeta: Path | None, confirmar: bool = False) -> dict[str, int]:
    """Solo devuelve recuentos. Requiere suspensión de escrituras para respaldar y aplicar."""
    if modo not in ("plan", "respaldar", "aplicar", "verificar"):
        raise ValueError("Modo de operación incorrecto.")
    if type(confirmar) is not bool or (modo == "aplicar") != confirmar:
        raise ValueError("Confirmación de corte ausente o fuera de contexto.")
    if (modo in ("respaldar", "aplicar")) != (carpeta is not None):
        raise ValueError("Revisa la carpeta de los respaldos.")
    host, puerto = _destinos()
    with ExitStack() as pila:
        origen, destino = _conectar(pila, host, puerto)
        _identidades(origen, destino)
        if modo == "verificar":
            return verificar(origen, destino)
        verificar_indices(destino)
        if modo == "plan":
            altas = planificar(capturar(origen), capturar(destino), datetime.now(UTC))
            return {n: len(docs) for n, docs in altas.items()}
        local, atlas = _archivos(carpeta, host, puerto, modo == "respaldar", origen, destino)
        return sincronizar(origen, destino, local, atlas, aplicar=modo == "aplicar")


def main(argv: list[str] | None = None) -> int:
    """Lee la configuración del proceso. Las credenciales nunca son argumentos."""
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("modo", choices=("plan", "respaldar", "aplicar", "verificar"), nargs="?", default="plan")
    parser.add_argument("--carpeta", type=Path, help="Directorio privado externo de la ventana actual.")
    parser.add_argument("--confirmar-corte", action="store_true", help="Solo con el corte ya autorizado.")
    args = parser.parse_args(argv)
    if args.confirmar_corte != (args.modo == "aplicar"):
        parser.error("El modo aplicar exige --confirmar-corte. Ningún otro modo admite esa opción.")
    try:
        totales = ejecutar(args.modo, args.carpeta, args.confirmar_corte)
    except (ValueError, OSError, KeyError, TypeError, RuntimeError, PyMongoError):
        # Los errores nativos pueden incluir URI, rutas privadas o documentos completos.
        print(f"Control de {args.modo} fallido. Revisa configuración, permisos, índices y capturas.", file=sys.stderr)
        if args.modo == "aplicar":
            print("Mantén las escrituras detenidas. Concilia ambas bases antes de reintentar.", file=sys.stderr)
        return 1
    print(json.dumps({"modo": args.modo, "conteos": totales}, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
