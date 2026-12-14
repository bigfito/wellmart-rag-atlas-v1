"""Controles de 8G con archivos temporales externos y claves efímeras."""

import os
import unittest
from datetime import UTC, datetime
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

from bson import BSON, Binary, Decimal128, Int64, ObjectId

from migration.archivo_cifrado import guardar, recuperar


class ArchivoCifradoTests(unittest.TestCase):
    def setUp(self):
        carpeta = TemporaryDirectory()
        self.addCleanup(carpeta.cleanup)
        self.ruta = Path(carpeta.name) / "privado.bson.enc"
        self.clave = os.urandom(32)
        self.datos = {
            "faq": [{"_id": "f", "content": "privado", "faq_embedding": [0.25, 0.75]}],
            "policy": [{"_id": "p", "metadata": {"version": 4, "dato": Decimal128("17.00")}}],
            "USUARIO": [{"_id": ObjectId(), "extra": Binary(b"privado", subtype=128)}],
            "session": [{"_id": "s", "event_version": Int64(1)}],
            "session_event": [{
                "_id": "e", "seq": Int64(1),
                "timestamp": datetime(2026, 12, 14, 3, 4, 5, 789000, tzinfo=UTC),
            }],
            "customer_memory": [],
        }

    def test_preserva_bson_y_fechas_utc_sin_publicar_datos(self):
        antes = BSON.encode(self.datos)
        with self.assertLogs("migration.archivo_cifrado", level="INFO") as registros:
            guardar(self.ruta, self.datos, self.clave, "local")
            vuelta = recuperar(self.ruta, self.clave, "local")
        self.assertNotIn("privado", str(registros.output))
        self.assertNotIn(b"privado", self.ruta.read_bytes())
        self.assertNotIn(self.clave, self.ruta.read_bytes())
        self.assertEqual(antes, BSON.encode(vuelta))
        self.assertIsInstance(vuelta["session_event"][0]["seq"], Int64)
        self.assertIs(vuelta["session_event"][0]["timestamp"].tzinfo, UTC)
        self.assertEqual(vuelta["customer_memory"], [])

    def test_dos_guardados_usan_nonces_distintos(self):
        otra = self.ruta.with_name("otra.enc")
        for ruta in (self.ruta, otra):
            guardar(ruta, self.datos, self.clave, "atlas")
        self.assertNotEqual(self.ruta.read_bytes(), otra.read_bytes())

    def test_una_segunda_escritura_no_sustituye_el_archivo(self):
        guardar(self.ruta, self.datos, self.clave, "local")
        original = self.ruta.read_bytes()
        with self.assertRaises(ValueError) as error:
            guardar(self.ruta, self.datos, os.urandom(32), "atlas")
        self.assertNotIn("privado", str(error.exception))
        self.assertEqual(original, self.ruta.read_bytes())
        self.assertEqual(list(self.ruta.parent.iterdir()), [self.ruta])

    def test_un_fallo_de_disco_no_deja_restos(self):
        with patch("migration.archivo_cifrado.os.fsync", side_effect=OSError("privado")):
            with self.assertRaises(ValueError) as error:
                guardar(self.ruta, self.datos, self.clave, "local")
        self.assertNotIn("privado", str(error.exception))
        self.assertEqual(list(self.ruta.parent.iterdir()), [])

    def test_clave_distinta_o_intercambio_de_origen_y_destino(self):
        guardar(self.ruta, self.datos, self.clave, "local")
        for clave, contexto in ((os.urandom(32), "local"), (self.clave, "atlas")):
            with self.assertRaises(ValueError) as error:
                recuperar(self.ruta, clave, contexto)
            self.assertNotIn("privado", str(error.exception))
            self.assertTrue(error.exception.__suppress_context__)

    def test_rechaza_archivo_truncado_corrupto_o_con_anexos(self):
        guardar(self.ruta, self.datos, self.clave, "local")
        original = self.ruta.read_bytes()
        variantes = [b"", original[:19], original[:-1], original + b"x"]
        for i in (0, 13, 15, len(original) // 2, len(original) - 1):
            variantes.append(original[:i] + bytes([original[i] ^ 1]) + original[i + 1:])
        for i, contenido in enumerate(variantes):
            with self.subTest(caso=i), self.assertRaises(ValueError):
                self.ruta.write_bytes(contenido)
                recuperar(self.ruta, self.clave, "local")

    def test_no_admite_repositorio_ni_rutas_internas(self):
        for tipo in ("archivo", "directorio"):
            base = self.ruta.parent / tipo
            carpeta = base / "migration"
            carpeta.mkdir(parents=True)
            if tipo == "directorio":
                (base / ".git").mkdir()
            else:
                (base / ".git").touch()
            with self.subTest(tipo=tipo), self.assertRaises(ValueError):
                guardar(carpeta / "respaldo", self.datos, self.clave, "local")
            self.assertEqual(list(carpeta.iterdir()), [])

    def test_solo_acepta_clave_de_32_bytes_y_contexto_no_vacio(self):
        for clave, etiqueta in ((os.urandom(16), "local"), (self.clave, "  ")):
            with self.assertRaises(ValueError):
                guardar(self.ruta, self.datos, clave, etiqueta)
        self.assertEqual(list(self.ruta.parent.iterdir()), [])

    def test_rechaza_inventario_truncado_duplicados_y_bson_invalido(self):
        sin_faq = self.datos.copy()
        del sin_faq["faq"]
        for datos in (
            sin_faq,
            dict(self.datos, extra=[]),
            dict(self.datos, faq=self.datos["faq"] * 2),
            dict(self.datos, faq=[{"_id": "privado", "campo": object()}]),
        ):
            with self.assertRaises(ValueError) as error:
                guardar(self.ruta, datos, self.clave, "atlas")
            self.assertNotIn("privado", str(error.exception))
        self.assertEqual(list(self.ruta.parent.iterdir()), [])
