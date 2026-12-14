"""Interfaz de 8G. Todas las conexiones son dobles sin red."""

import io
import os
import secrets
import unittest
from contextlib import ExitStack, redirect_stderr, redirect_stdout
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import MagicMock, patch

from pymongo.errors import OperationFailure

from migration import traslado
from migration.tests.test_integridad import _muestra

_HOST = "piloto.ejemplo.mongodb.net"


def _permisos():
    return [
        {
            "resource": {"db": "wellmart", "collection": n},
            "actions": ["find", "listIndexes", "listSearchIndexes"]
            + ([] if n in ("faq", "policy") else ["insert"]),
        }
        for n in ("USUARIO", "session", "customer_memory", "session_event", "faq", "policy")
    ]


class InterfazTests(unittest.TestCase):
    def setUp(self):
        entorno = {
            "WELLMART_ATLAS_HOST": _HOST,
            "MONGO_PORT": "27187",
            "WELLMART_LOCAL_PASSWORD": secrets.token_hex(),
            "WELLMART_MIGRACION_PASSWORD": secrets.token_hex(),
            "WELLMART_CLAVE_LOCAL": secrets.token_hex(32),
            "WELLMART_CLAVE_ATLAS": secrets.token_hex(32),
        }
        self.enterContext(patch.dict(os.environ, entorno))
        self.crear = self.enterContext(patch.object(traslado, "MongoClient"))

    def test_omision_es_solo_plan_sin_archivos(self):
        with patch.object(traslado, "ejecutar", return_value={"session": 0}) as llamada:
            with redirect_stdout(io.StringIO()):
                self.assertEqual(traslado.main([]), 0)
            llamada.assert_called_once_with("plan", None, False)

    def test_aplicar_requiere_confirmacion_completa_y_carpeta(self):
        for args in (["aplicar"], ["plan", "--confirmar-corte"], ["aplicar", "--confirmar"]):
            with redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                traslado.main(args)
        with self.assertRaises(ValueError):
            traslado.ejecutar("aplicar", None, True)
        with self.assertRaises(ValueError):
            traslado.ejecutar("aplicar", Path("ejemplo"), 1)
        self.crear.assert_not_called()

    def test_no_admite_uri_ni_otro_dominio_como_host(self):
        for host in ("", "localhost", "db.mongodb.net.ejemplo", "foo@db.mongodb.net",
                     "db.mongodb.net:27017", "db.mongodb.net/?tls=false", "mongodb+srv://db.mongodb.net",
                     "db..mongodb.net", "db.mongodb.net.", "-db.mongodb.net"):
            with self.subTest(host=host), patch.dict(os.environ, WELLMART_ATLAS_HOST=host):
                with self.assertRaises(ValueError):
                    traslado.ejecutar("plan", None)
        self.crear.assert_not_called()

    def test_conecta_con_cuentas_independientes_y_tls(self):
        with ExitStack() as pila:
            traslado._conectar(pila, *traslado._destinos())
        origen, destino = self.crear.call_args_list
        self.assertEqual(origen.args, ("127.0.0.1", 27187))
        self.assertTrue(origen.kwargs["directConnection"])
        self.assertEqual(origen.kwargs["username"], "wellmart_app")
        self.assertEqual(destino.args, (f"mongodb+srv://{_HOST}/wellmart",))
        self.assertTrue(destino.kwargs["tls"])
        self.assertFalse(destino.kwargs["retryWrites"])
        self.assertEqual(destino.kwargs["username"], "wellmart_migracion")

    def test_permisos_incompletos_o_excesivos(self):
        reglas = _permisos()
        traslado._permisos({"authenticatedUserPrivileges": reglas})
        for extra in ({"resource": {"cluster": True}, "actions": ["serverStatus"]},
                      {"resource": {"db": "wellmart", "collection": "faq"}, "actions": ["insert"]},
                      {"resource": {"db": "wellmart", "collection": ""}, "actions": ["find"]}):
            with self.assertRaises(ValueError):
                traslado._permisos({"authenticatedUserPrivileges": reglas + [extra]})
        with self.assertRaises(ValueError):
            traslado._permisos({"authenticatedUserPrivileges": reglas[1:]})

    def test_rechaza_cuenta_distinta_antes_de_leer(self):
        base = MagicMock()
        base.command.return_value = {"authInfo": {"authenticatedUsers": [{"db": "admin", "user": "otra"}]}}
        with patch.object(traslado, "_conectar", return_value=(base, MagicMock())), \
             patch.object(traslado, "capturar") as leer, self.assertRaises(ValueError):
            traslado.ejecutar("plan", None)
        leer.assert_not_called()

    def test_archivos_vinculados_a_host_y_puerto(self):
        datos = _muestra()
        with TemporaryDirectory() as tmp, patch.object(traslado, "capturar", return_value=datos):
            args = (Path(tmp), _HOST, 27187)
            traslado._archivos(*args, True, None, None)
            self.assertEqual(traslado._archivos(*args, False, None, None), (datos, datos))
            with self.assertRaises(ValueError):
                traslado._archivos(*args, True, None, None)
            for host, puerto in (("otro.mongodb.net", 27187), (_HOST, 27017)):
                with self.assertRaises(ValueError):
                    traslado._archivos(Path(tmp), host, puerto, False, None, None)

    def test_rechaza_claves_repetidas_antes_de_crear_copias(self):
        with TemporaryDirectory() as tmp, patch.dict(os.environ,
                WELLMART_CLAVE_ATLAS=os.environ["WELLMART_CLAVE_LOCAL"]), self.assertRaises(ValueError):
            traslado._archivos(Path(tmp), _HOST, 27187, True, None, None)

    def test_verificacion_no_invoca_sincronizacion(self):
        with patch.object(traslado, "_conectar", return_value=(MagicMock(), MagicMock())), \
             patch.object(traslado, "_identidades"), patch.object(traslado, "verificar", return_value={}), \
             patch.object(traslado, "sincronizar") as escribir:
            self.assertEqual(traslado.ejecutar("verificar", None), {})
            escribir.assert_not_called()

    def test_fallo_de_driver_no_expone_mensajes(self):
        salida = io.StringIO()
        self.crear.side_effect = OperationFailure("contenido privado")
        with redirect_stderr(salida):
            self.assertEqual(traslado.main(["aplicar", "--carpeta", "externa", "--confirmar-corte"]), 1)
        self.assertNotIn("privado", salida.getvalue())
        self.assertIn("detenidas", salida.getvalue())
