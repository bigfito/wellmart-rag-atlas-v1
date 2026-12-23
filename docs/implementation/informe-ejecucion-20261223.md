# Informe de ejecución — Reparación de hallazgos de la revisión 2026-12-23

- **Proyecto:** wellmart-roc · **Fase:** reparacion-hallazgos-20261223
- **Revisión de salida:** `357bf52` (base `5e7329a`; 4 commits de reparación + este registro)
- **Estado de fase:** **PARTIALLY_COMPLETED** — los 13 hallazgos quedaron reparados y verificados; quedan follow-ups no bloqueantes documentados (ver Continuación).
- **Registro:** `docs/implementation/phase-progress.md`
- **Skills:** `java-developer` (JavaMentor) + `autonomous-implementation-loop`. Subagentes con archivos disjoint; verificación central del orquestador.

| Tarea | Criterio | Cambio / commit | Verificación y resultado | Evidencia |
|---|---|---|---|---|
| ARQ-01 | Canonización distingue decimales de miles | `CanonNumeros` + delegación en verificador/resumen · `eac6b57` | PASS | CanonNumerosTests 24/24; VerificadorRespuestaTests 112/112; ResumenConversacion 7/7 |
| ARQ-02 | Ancla de contenido DATO | `VerificadorRespuesta` (palabras respaldadas + camelCase/acentos) · `eac6b57` | PASS | VerificadorDatoTests 17/17 |
| ARQ-03 | Zona configurable en catálogo | `Clock` inyectado en servicio/repositorio · `95d6585` | PASS | CatalogoPoliticaServiceVigenciaTests 8/8; MongoCatalogoPoliticaRepositoryTests 6/6 |
| PRU-01 | Aislar prueba de contexto del Mongo local | `@MockitoBean MongoClient` (fábrica real sobre cliente simulado) · `95d6585` | PASS | WellmartRagApplicationTests 1/1 con mongod apagado |
| SEC-01 | Aviso de perfil dev | WARN en `StartupLogger` · `95d6585` | PASS | StartupLoggerTests 7/7 |
| SEC-02 | Documentar residuo de texto libre | Nota en guía ES/EN · `357bf52` | PASS | Lectura cruzada |
| SEC-03 | Defaults seguros de Compass | `COMPASS_ENABLE_SHELL:-false` + credenciales en `.env.example` · `2d3777d` | PASS | compose config exit 0; interpolado `CW_ENABLE_SHELL:"false"` |
| BLD-01 | Verificación jlink honesta | `--list-modules` + grep de módulos DNS/TLS · `2d3777d` | PASS (lectura) | RUN honesto; build de imagen pendiente |
| CFG-01 | Arranque atlas/local explícito | Comentarios en compose · `2d3777d` | PASS | compose config exit 0 |
| DOC-01 | Versión 1.3.1 vs v1.3.0 | Guía «v1.3.0 publicada; desarrollo 1.3.1» + TOC · `357bf52` | PASS | enlaces exit 0 |
| DOC-02 | Stack 4.2.1/2.1.1 | case-study + JSON + HTML + PNG regenerado · `357bf52` | PASS | PNG sha256 `056af47b…`; diff píxel solo en la caja de versiones |
| DOC-04 | Nota CI histórica | integracion-continua ES/EN · `357bf52` | PASS | enlaces exit 0 |
| DOC-05 | documento-base v0.33 congelado | Rotulado + enlace a v0.61 · local | PASS | `auditoria/` excluido de Git |
| DOC-03 | Colección usuario/USUARIO por perfil | Scripts 07/08 parametrizados, integridad.py configurable, roles/docs, prueba de perfil · `357bf52` | PASS | ColeccionOperadoresPerfilTests 7/7; Python migracion 107 OK |

## Cierre

- **Pruebas:** Java dirigido **189/189** `BUILD SUCCESS` (9 clases); `main` compila (208 fuentes). Python `migracion` **107 OK** (entorno efímero `uv`, `pymongo==4.20.3`). `WellmartRagApplicationTests` pasa **sin mongod**. No se ejecutó la suite completa ni integración (requieren bases/lock); no se contactaron bases vivas.
- **Integraciones:** verificador de enlaces **exit 0** (182 docs, 3898 enlaces, 24 imágenes, 676 anclas, 0 rotos); `docker compose --env-file .env.example config --quiet` **exit 0**.
- **Documentación:** ES/EN sincronizados en versión, stack, notas y colección por perfil; diagrama JSON/HTML/PNG coherente con el `pom.xml`. Follow-up: drift residual en `data-backup/`, `wiki/` y toolchain de migración.
- **Regresiones:** `VerificadorRespuestaTests` 112/112 (guardián RF-08 intacto); migración 107/107; scoping por cliente y seguridad sin cambios de comportamiento.
- **Defectos:** sin defectos bloqueantes introducidos.
- **Límites de la verificación:** no se verificó el M10 vivo (DNS Atlas caído); no se ejecutó `docker build` de la imagen ni la suite completa/IT; los conteos históricos de pruebas no se reprodujeron (solo consistencia). La imagen embebida del DOCX no se regeneró.

## Continuación

- **Fallos y correcciones:** (1) el mock plano de `MongoDatabaseFactory` rompía el contexto (`ExceptionTranslator must not be null`); J2 lo sustituyó por `@MockitoBean MongoClient` dejando que Boot construya la fábrica real sobre el cliente simulado. (2) renombrar el encabezado de la guía rompió 2 anclas del TOC; corregidas. (3) la prueba nueva sin rastrear fallaba el verificador de enlaces; resuelto al confirmar.
- **Pendientes (follow-ups no bloqueantes):**
  1. Confirmar el nombre real de la colección de operadores en el M10 cuando Atlas sea alcanzable (MCP read-only) y conciliar si difiere de `usuario`.
  2. Alinear el drift residual a `usuario`/`USUARIO` por perfil: `data-backup/README*`, `data-backup/ATLAS-MIGRATION-GUIDE*`, `wiki/*` y la toolchain de migración (`inventario.py`, `preparacion_traslado.py`, `traslado.py`, `sincronizacion_atlas.py`, `verificacion_posterior.py`) antes de la próxima ventana de migración.
  3. Regenerar la imagen embebida del DOCX v0.61 en el paso de publicación.
  4. Validar el nuevo `RUN` del Dockerfile en el próximo `docker build` de la imagen.
- **Impedimento concreto:** la verificación viva del M10 sigue bloqueada por DNS (`querySrv ENOTFOUND bigcluster-gcp.d7sxw4y.mongodb.net`); el usuario aceptó alinear a `usuario` sin ella.
- **Última acción:** verificación central integrada en verde y 4 commits locales de reparación; registro e informe actualizados.
- **Siguiente paso seguro:** revisar el diff de los 4 commits (`git show eac6b57 95d6585 2d3777d 357bf52`); decidir el push y abordar los follow-ups cuando Atlas esté alcanzable. No se hizo push.