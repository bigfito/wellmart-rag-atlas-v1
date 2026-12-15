"""8G. Dos fuentes de lectura solo en el plan, con los controles de índices de 8H."""

import io
import json
import os
import unittest
from contextlib import redirect_stderr, redirect_stdout
from copy import deepcopy
from datetime import UTC, datetime, timedelta
from unittest.mock import patch

from pymongo.errors import OperationFailure

from migration import traslado
from migration.tests.test_aceptacion_traslado import _destino
from migration.tests.test_integridad import AHORA, _muestra
from migration.tests.test_traslado import _HOST, _permisos
from migration.tests.test_verificacion_posterior import _base, _indices
from migration.verificacion_posterior import verificar_indices_plan

_OPCION = "--indices-atlas-stdin"


class PlanConectorTests(unittest.TestCase):
    def setUp(self):
        datos = _muestra()
        self.local = _base(datos)
        destino = _destino(datos)
        for nombre in ("USUARIO", "session", "session_event", "customer_memory"):
            destino[nombre] = []
        self.atlas = _base(destino)
        self.local.command.side_effect = lambda cmd, **kwargs: (
            {"setName": "rs0"} if cmd == "hello" else
            {"authInfo": {"authenticatedUsers": [{"user": "wellmart_app", "db": "admin"}]}}
        )
        self.info = {"authenticatedUsers": [{"user": "wellmart_migracion", "db": "admin"}],
                     "authenticatedUserPrivileges": _permisos()}
        self.atlas.command.return_value = {"authInfo": self.info}
        self.lectura = {"host": _HOST, "database": "wellmart",
                        "inicioUtc": datetime.now(UTC).isoformat(), "colecciones": {}}
        for nombre in datos:
            indices = _indices(nombre)
            self.lectura["colecciones"][nombre] = {"searchIndexes": indices, "searchIndexesCount": len(indices)}
            self.atlas[nombre].list_search_indexes.side_effect = OperationFailure("dato privado", 13)
        self.enterContext(patch.dict(os.environ, {"WELLMART_ATLAS_HOST": _HOST}))
        self.conectar = self.enterContext(patch.object(
            traslado, "_conectar", return_value=(self.local, self.atlas)))
        self.enterContext(patch("migration.sincronizacion_atlas.datetime")).now.return_value = AHORA

    def test_plan_real_con_dobles_sin_escrituras(self):
        salida = io.StringIO()
        with patch("sys.stdin", io.StringIO(json.dumps(self.lectura))), redirect_stdout(salida):
            self.assertEqual(traslado.main(["plan", _OPCION]), 0)
        self.assertEqual(json.loads(salida.getvalue()), {
            "modo": "plan", "indicesBusqueda": "conector-atlas",
            "conteos": {"USUARIO": 1, "session": 1, "session_event": 2, "customer_memory": 1}})
        for nombre in self.lectura["colecciones"]:
            self.atlas[nombre].index_information.assert_called_once()
            self.atlas[nombre].list_search_indexes.assert_not_called()
            for base in (self.atlas, self.local):
                self.assertEqual(base[nombre].find.call_count, 2)
                base.client.start_session.assert_not_called()

    def test_opcion_prohibida_fuera_de_plan_incluso_con_confirmacion(self):
        for modo, opciones in (("aplicar", ["--confirmar-corte"]), ("verificar", [])):
            with redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                traslado.main([modo, *opciones, _OPCION])
            with self.assertRaises(ValueError):
                traslado.ejecutar(modo, confirmar=bool(opciones), indices_atlas=self.lectura)
        self.conectar.assert_not_called()

    def test_denegacion_directa_detiene_todos_los_modos_sin_fallback(self):
        for args in (["plan"], ["aplicar", "--confirmar-corte"], ["verificar"]):
            salida = io.StringIO()
            with redirect_stderr(salida), patch.object(traslado, "sincronizar") as sincronizar:
                self.assertEqual(traslado.main(args), 1)
                sincronizar.assert_not_called()
            self.assertIn("$listSearchIndexes (13)", salida.getvalue())
            self.assertNotIn("dato privado", salida.getvalue())
            self.assertEqual(_OPCION in salida.getvalue(), args == ["plan"])

    def test_rechaza_destino_erroneo_lectura_vencida_futura_o_sin_zona(self):
        ahora = datetime.now(UTC)
        for cambio in ({"host": "otro.mongodb.net"}, {"database": "otra"},
                       {"inicioUtc": (ahora - timedelta(minutes=6)).isoformat()},
                       {"inicioUtc": (ahora + timedelta(minutes=1)).isoformat()},
                       {"inicioUtc": "2026-12-14T12:00:00"}):
            with self.subTest(cambio=cambio), self.assertRaises(ValueError):
                verificar_indices_plan(self.atlas, _HOST, self.lectura | cambio)

    def test_exige_seis_colecciones_y_recuentos_exactos(self):
        for caso in ("falta", "extra", "recuento", "nulo"):
            lectura = deepcopy(self.lectura)
            colecciones = lectura["colecciones"]
            match caso:
                case "falta":
                    del colecciones["USUARIO"]
                case "extra":
                    colecciones["otra"] = colecciones["USUARIO"]
                case "recuento":
                    colecciones["faq"]["searchIndexesCount"] = 1
                case "nulo":
                    colecciones["session_event"]["searchIndexes"] = None
            with self.subTest(caso=caso), self.assertRaises(ValueError):
                verificar_indices_plan(self.atlas, _HOST, lectura)

    def test_no_admite_indices_degradados_ni_modelo_distinto(self):
        for campo in ("status", "queryable", "model", "duplicado"):
            lectura = deepcopy(self.lectura)
            indices = lectura["colecciones"]["faq"]["searchIndexes"]
            if campo == "model":
                indices[0]["latestDefinition"]["fields"][0]["model"] = "otro"
            elif campo == "duplicado":
                indices[1] = indices[0]
            else:
                indices[0][campo] = False
            with self.subTest(campo=campo), self.assertRaises(ValueError):
                verificar_indices_plan(self.atlas, _HOST, lectura)

    def test_no_reemplaza_ttl_ni_privilegios(self):
        with patch.object(traslado, "sincronizar") as sincronizar:
            self.atlas["session"].index_information.return_value["session_caducidad"]["expireAfterSeconds"] = 1
            with self.assertRaises(ValueError):
                traslado.ejecutar("plan", indices_atlas=self.lectura)
            self.atlas["session"].index_information.return_value["session_caducidad"]["expireAfterSeconds"] = 0
            self.info["authenticatedUserPrivileges"][0]["actions"].append("remove")
            with self.assertRaises(ValueError):
                traslado.ejecutar("plan", indices_atlas=self.lectura)
            sincronizar.assert_not_called()

    def test_json_invalido_o_ambiguo_no_conecta_ni_expone_valores(self):
        for texto in ("", "null", "[]", '{"host":"privado","host":"otro"}', '{"a":"privado"'):
            salida = io.StringIO()
            with patch("sys.stdin", io.StringIO(texto)), redirect_stderr(salida):
                self.assertEqual(traslado.main(["plan", _OPCION]), 1)
            self.assertNotIn("privado", salida.getvalue())
        self.conectar.assert_not_called()
