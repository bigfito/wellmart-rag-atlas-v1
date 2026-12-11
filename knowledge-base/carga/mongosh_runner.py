#!/usr/bin/env python3
"""
Dónde se ejecuta mongosh durante la carga y la verificación.

- Por omisión, dentro del contenedor `mongod` del proyecto, con su usuario
  administrador. No lee `.env`: usa las variables que el contenedor ya tiene.
- Si la variable de entorno CARGA_MONGODB_URI está definida, contra ese clúster
  (por ejemplo MongoDB Atlas), desde un contenedor desechable con la misma imagen.
  La cadena de conexión pasa por variable de entorno: no se escribe en ningún
  archivo ni aparece en la línea de comandos.

Solo usa la biblioteca estándar de Python 3.13.
"""

from __future__ import annotations

import os
import shutil
import subprocess
import tempfile
from pathlib import Path

from extractor_pdf import PROJECT_ROOT

VARIABLE_URI = "CARGA_MONGODB_URI"
IMAGEN_MONGOSH = "mongodb/mongodb-community-server:" + os.environ.get("MONGODB_VERSION", "9.0.8") + "-ubi9"


def destino() -> str:
    """Texto corto para los mensajes: a dónde se conecta mongosh."""
    return "el clúster de CARGA_MONGODB_URI" if os.environ.get(VARIABLE_URI) else "el contenedor mongod del proyecto"


def _run(cmd: list[str], descripcion: str) -> str:
    res = subprocess.run(
        cmd,
        cwd=str(PROJECT_ROOT),
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if res.returncode != 0:
        raise RuntimeError(
            f"Fallo en '{descripcion}' (código {res.returncode}).\nSTDOUT:\n{res.stdout}\nSTDERR:\n{res.stderr}"
        )
    return res.stdout.strip()


def ejecutar_mongosh(
    archivos: list[Path],
    script: str,
    carpeta: str,
    descripcion: str,
    recuperar: dict[str, Path] | None = None,
) -> str:
    """
    Copia `archivos` a `carpeta` (ruta dentro del contenedor), ejecuta ahí `script`
    con mongosh y devuelve su salida. `recuperar` indica qué archivos escritos por el
    script hay que traer de vuelta: nombre en la carpeta -> ruta local de destino.
    """
    if os.environ.get(VARIABLE_URI):
        return _en_contenedor_desechable(archivos, script, carpeta, descripcion, recuperar or {})
    return _en_mongod_del_proyecto(archivos, script, carpeta, descripcion, recuperar or {})


def _en_mongod_del_proyecto(archivos, script, carpeta, descripcion, recuperar) -> str:
    try:
        _run(
            ["docker", "compose", "exec", "-T", "mongod", "sh", "-c", f"rm -rf {carpeta} && mkdir -p {carpeta}"],
            "preparar la carpeta temporal en mongod",
        )
        for archivo in archivos:
            _run(
                ["docker", "compose", "cp", str(archivo), f"mongod:{carpeta}/{archivo.name}"],
                f"copiar {archivo.name} a mongod",
            )
        salida = _run(
            [
                "docker", "compose", "exec", "-T", "mongod", "sh", "-c",
                f'cd {carpeta} && mongosh --quiet -u "$MONGO_ROOT_USERNAME" -p "$MONGO_ROOT_PASSWORD" '
                f"--authenticationDatabase admin {script}",
            ],
            descripcion,
        )
        for nombre, local in recuperar.items():
            _run(["docker", "compose", "cp", f"mongod:{carpeta}/{nombre}", str(local)], f"recuperar {nombre}")
        return salida
    finally:
        subprocess.run(
            ["docker", "compose", "exec", "-T", "mongod", "sh", "-c", f"rm -rf {carpeta}"],
            cwd=str(PROJECT_ROOT),
            capture_output=True,
        )


def _en_contenedor_desechable(archivos, script, carpeta, descripcion, recuperar) -> str:
    temporal = Path(tempfile.mkdtemp(prefix="wellmart_mongosh_"))
    try:
        for archivo in archivos:
            shutil.copy2(archivo, temporal / archivo.name)
        salida = _run(
            [
                "docker", "run", "--rm",
                "-e", VARIABLE_URI,
                "-v", f"{temporal}:{carpeta}",
                "--entrypoint", "sh",
                IMAGEN_MONGOSH,
                "-c", f'cd {carpeta} && mongosh --quiet "${VARIABLE_URI}" {script}',
            ],
            descripcion,
        )
        for nombre, local in recuperar.items():
            shutil.copy2(temporal / nombre, local)
        return salida
    finally:
        for resto in temporal.iterdir():
            resto.unlink(missing_ok=True)
        try:
            temporal.rmdir()
        except OSError:
            pass
