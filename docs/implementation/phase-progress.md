# Registro de fase — Reparación de hallazgos de la revisión 2026-12-23

Plan: reparar los hallazgos de `auditoria/revision-codigo-20261223.md` (1 Alta, 5 Media, 8 Baja).
Skills: `java-developer` (JavaMentor) + `autonomous-implementation-loop`. Subagentes en worktrees con propiedad exclusiva de archivos; el orquestador integra y verifica.
Base: `main` @ `5e7329a`. Registro autorizado: este archivo. Sin contacto con bases vivas salvo la verificación read-only de DOC-03 (bloqueada por DNS).

Notas fuera del JSON:
- DOC-03 (Alta) BLOCKED: la conexión MCP `preconfigured` a Atlas falló (`querySrv ENOTFOUND bigcluster-gcp.d7sxw4y.mongodb.net`); no se confirma el nombre real de la colección en el M10. Pregunta al usuario enviada (alinear a `usuario`, confirmar nombre, u omitir). No corregir a ciegas scripts/roles operativos.
- SEC-02 se resuelve como documentación (la minimización cubre datos estructurados, no el texto libre del operador), sin cambiar el comportamiento de la consulta.
- Paralelización: el aislamiento en worktree falló (árbol con cambios sin confirmar y closing-plan/ del usuario sin rastrear). Se cambió a subagentes en main con archivos disjoint, SIN builds ni git (el orquestador compila/prueba/confirma centralmente para evitar choques de builds concurrentes).
- Progreso 2026-12-23: B1 (BLD-01/CFG-01/SEC-03) terminado y verificado por diff + `docker compose --env-file .env.example config --quiet` exit 0. Docs del orquestador aplicados en ES/EN: DOC-01 (guía «v1.3.0 publicada; desarrollo 1.3.1»), DOC-02 texto (case-study + JSON + HTML del diagrama; PNG en regeneración), DOC-04 (nota CI histórica), DOC-05 (documento-base rotulado v0.33 congelado), SEC-02 (nota de minimización en guía). En curso: J1 (ARQ-01/02), J2 (ARQ-03/PRU-01/SEC-01), DOC-03 (usuario decidió alinear Atlas a `usuario`), PNG del diagrama. Verificación central integrada pendiente de que terminen J1/J2/DOC-03.

```json
{
  "project": "wellmart-roc",
  "phase": "reparacion-hallazgos-20261223",
  "revision": "r1",
  "threshold": 3,
  "stop": null,
  "tasks": [
    {"id": "T-ARQ01", "description": "Corregir canonica() para distinguir decimales de miles (VerificadorRespuesta y ResumenConversacionService) con pruebas", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "2.5/2,5/0.5 se canonizan preservando el decimal y no colisionan con 25/5; 1,250.00/1.250/1250 siguen dando 1250; WM-0016 da 16", "method": "Pruebas unitarias parametrizadas de cifras/canonica", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-ARQ02", "description": "Anclar el contenido de las frases DATO al resultado de la herramienta (no solo cifras) con pruebas", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "Una frase DATO sin cifras cuyo contenido no está respaldado por el resultado de la herramienta se descarta; las legítimas se aprueban", "method": "Pruebas unitarias del verificador de frases DATO", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-ARQ03", "description": "Inyectar ZoneId/Clock configurable en el catálogo de políticas en lugar de America/Mexico_City fijo", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "CatalogoPoliticaService y MongoCatalogoPoliticaRepository usan el bean wellmartZoneId/wellmartClock; sin zona fija en código de producción", "method": "Lectura de código + pruebas de vigencia con zona configurable", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-PRU01", "description": "Aislar WellmartRagApplicationTests del MongoDB local (doble de MongoDatabaseFactory o equivalente)", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "La prueba de contexto no abre conexiones al mongod local y sigue cargando el contexto en CI", "method": "Ejecución de WellmartRagApplicationTests sin mongod encendido", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-SEC01", "description": "Aviso visible al activar el perfil dev (logs con PII/trazas LLM, solo datos sintéticos)", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "Al arrancar con perfil dev se registra un WARN de advertencia de privacidad; el perfil por omisión no cambia", "method": "Lectura de código + prueba/log de arranque", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-SEC02", "description": "Documentar que la minimización de PII cubre datos estructurados, no el texto libre del operador", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "La guía/contratos documentan el residuo del texto libre del operador y la mitigación (prompt + filtro de memoria)", "method": "Lectura de docs", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-SEC03", "description": "Endurecer defaults de Compass Web (shell desactivado y credenciales de navegador recomendadas)", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "COMPASS_ENABLE_SHELL por omisión false y .env.example recomienda credenciales; sigue publicado solo en loopback", "method": "Lectura de docker-compose.yml/.env.example + docker compose config", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-BLD01", "description": "Corregir la verificación temprana del JRE jlink (comprobación real DNS/TLS o comentario honesto)", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "El Dockerfile ya no anuncia una verificación DNS/TLS que no realiza; comprobación real o comentario corregido", "method": "Lectura de Dockerfile + docker build (si disponible)", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-CFG01", "description": "Aclarar/condicionar el arranque de app en perfil local (depends_on mongod/mongot/embeddings o documentación)", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "Queda explícito que up --wait app es para atlas; el perfil local usa el stack completo o dependencias condicionales", "method": "Lectura de docker-compose.yml/README + docker compose config", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-DOC01", "description": "Resolver deriva de versión 1.3.1 vs v1.3.0 y 'en preparación' obsoleto (README, guía, wiki)", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "README y guía distinguen última release v1.3.0 de desarrollo 1.3.1; 'en preparación' corregido; ES/EN sincronizados", "method": "Lectura de docs + verificador de enlaces", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-DOC02", "description": "Actualizar stack obsoleto 4.2.0/2.1.0 a 4.2.1/2.1.1 en case-study y diagrama público", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "case-study ES/EN y fuente JSON/HTML del diagrama reflejan Spring Boot 4.2.1 / Spring AI 2.1.1; PNG regenerado o pendiente documentado", "method": "Lectura de docs/diagramas + comparación con pom.xml", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-DOC04", "description": "Marcar como histórica o eliminar la nota de CI que cita secciones inexistentes del README", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "integracion-continua ES/EN ya no afirma que los títulos del README se conservan; nota fechada o eliminada", "method": "Lectura de docs + verificador de enlaces", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-DOC05", "description": "Rotular auditoria/documento-base.md como copia congelada v0.33 no vigente", "depends": [], "status": "PENDING",
      "criteria": [{"criterion": "El archivo declara que es v0.33 histórico y enlaza la v0.61 vigente; no se presenta como extracción actual", "method": "Lectura de auditoria/documento-base.md", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Identificado en el plan", "attempts": [], "issues": [], "commits": []},
    {"id": "T-DOC03", "description": "Unificar nombre de colección de operadores (config/scripts/roles/docs/integridad.py) según el M10 real", "depends": [], "status": "BLOCKED",
      "criteria": [{"criterion": "Nombre real confirmado en el M10 y config+scripts+roles+docs+integridad.py alineados; prueba de perfil que lo fije", "method": "Atlas MCP list-collections (read-only) + alineación + prueba", "result": null, "evidence": "", "revision": ""}],
      "lastAction": "Verificación viva bloqueada por DNS Atlas; pregunta al usuario enviada", "attempts": [], "issues": ["Atlas preconfigured ENOTFOUND bigcluster-gcp.d7sxw4y.mongodb.net; nombre real sin confirmar"], "commits": []}
  ],
  "gates": {
    "tests": {"criterion": "Compilación y pruebas unitarias dirigidas en verde (sin contacto involuntario con bases)", "method": "mvnw -o test dirigido por clase", "result": null, "evidence": "", "revision": ""},
    "integrations": {"criterion": "Verificador de enlaces exit 0 y docker compose config válido", "method": "node scripts/ci/verificar-enlaces.mjs + docker compose config", "result": null, "evidence": "", "revision": ""},
    "documentation": {"criterion": "Docs coherentes con código/config; ES/EN sincronizados", "method": "Lectura cruzada", "result": null, "evidence": "", "revision": ""},
    "regressions": {"criterion": "Sin regresiones conocidas en el flujo RAG ni la seguridad", "method": "Pruebas dirigidas + revisión de diff", "result": null, "evidence": "", "revision": ""},
    "defects": {"criterion": "Sin defectos bloqueantes introducidos; DOC-03 pendiente de dirección", "method": "Revisión de diff y registro", "result": null, "evidence": "", "revision": ""}
  }
}
```