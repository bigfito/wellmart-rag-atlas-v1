"""Respaldo BSON autenticado de las seis colecciones de Wellmart para 8G.

Cada archivo contiene cabecera versionada, nonce, texto cifrado y etiqueta.
La clave de 32 bytes y la etiqueta de procedencia se suministran por separado.
El piloto cabe en memoria. El directorio externo debe ser privado y de confianza.
"""

import logging
import os
from datetime import UTC
from pathlib import Path
from tempfile import NamedTemporaryFile

from bson import BSON
from bson.codec_options import CodecOptions
from bson.errors import BSONError
from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from migration.respaldo import _COLECCIONES, _indexar

_LOG = logging.getLogger(__name__)
_CABECERA = b"Wellmart-BSON\x01"
_NONCE = 12
_UTC = CodecOptions(tz_aware=True, tzinfo=UTC)
_ERRORES = (OSError, BSONError, OverflowError, TypeError, ValueError, RecursionError)


def _preparar(ruta: Path | str, clave: bytes, contexto: str) -> tuple[Path, bytes]:
    if not isinstance(clave, bytes) or len(clave) != 32:
        raise ValueError("Clave inválida.")
    if not isinstance(contexto, str) or not contexto.strip():
        raise ValueError("Falta la procedencia.")
    archivo = Path(ruta)
    directorio = archivo.parent.resolve(strict=True)
    destino = directorio / archivo.name
    if not archivo.name or ":" in archivo.name or destino.is_symlink():
        raise ValueError("Ruta inválida.")
    if any((p / ".git").exists() for p in destino.parents):
        raise ValueError("El respaldo debe estar fuera de Git.")
    return destino, _CABECERA + contexto.encode("utf-8")


def _validar(datos: dict[str, list[dict]]) -> None:
    if not isinstance(datos, dict) or set(datos) != set(_COLECCIONES):
        raise ValueError("Inventario incompleto.")
    for documentos in datos.values():
        _indexar(documentos)


def _publicar(destino: Path, contenido: bytes) -> None:
    # Solo se escribe material cifrado. El enlace publica el archivo completo en
    # el mismo volumen y falla si otro proceso ya creó el nombre de destino.
    with NamedTemporaryFile(dir=destino.parent, delete_on_close=False) as temporal:
        if temporal.write(contenido) != len(contenido):
            raise OSError("Escritura incompleta.")
        temporal.flush()
        os.fsync(temporal.fileno())
        temporal.close()
        os.link(temporal.name, destino)


def guardar(ruta: Path | str, datos: dict[str, list[dict]], clave: bytes, contexto: str) -> None:
    """Crea un respaldo exclusivo. El llamador aporta una clave aleatoria y un contexto único."""
    try:
        destino, asociado = _preparar(ruta, clave, contexto)
        _validar(datos)
        nonce = os.urandom(_NONCE)
        cifrado = AESGCM(clave).encrypt(nonce, BSON.encode(datos), asociado)
        _publicar(destino, _CABECERA + nonce + cifrado)
    except _ERRORES:
        raise ValueError("No se pudo crear el respaldo cifrado de Wellmart.") from None
    _LOG.info("Respaldo cifrado de seis colecciones publicado.")


def recuperar(ruta: Path | str, clave: bytes, contexto: str) -> dict[str, list[dict]]:
    """Autentica la procedencia y el contenido antes de interpretar el BSON con fechas UTC."""
    try:
        archivo, asociado = _preparar(ruta, clave, contexto)
        contenido = archivo.read_bytes()
        inicio = len(_CABECERA)
        fin = inicio + _NONCE
        if not contenido.startswith(_CABECERA) or len(contenido) < fin + 16:
            raise ValueError("Formato inválido.")
        bson = AESGCM(clave).decrypt(contenido[inicio:fin], contenido[fin:], asociado)
        datos = BSON(bson).decode(codec_options=_UTC)
        _validar(datos)
    except (*_ERRORES, InvalidTag):
        raise ValueError("No se pudo verificar el respaldo cifrado de Wellmart.") from None
    _LOG.info("Respaldo autenticado y verificado en memoria.")
    return datos
