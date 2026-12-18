# Wellmart ROC

**English** · [Español](README.es.md)

[![CI](https://github.com/bigfito/wellmart-roc/actions/workflows/ci.yml/badge.svg?branch=codex%2Fvalidacion-c)](https://github.com/bigfito/wellmart-roc/actions/runs/49963038213) ![Proposed v1.3.0](https://img.shields.io/badge/proposed-v1.3.0-294F72)

**Bought 35 days ago. Delivered 21 days ago. Can I still request a return?** Yes. The 30 calendar days start at delivery. Eligibility still depends on the item and its condition.

Wellmart ROC (Retail Operations Copilot) helps support staff at a fictional retailer check the policy and the order. **Adolfo Orozco chose PostgreSQL for orders (D1)**. The application restricts each lookup to the customer in the session. MongoDB supplies the current policy. On synthetic data, **30/30 cases passed** after the judge reassessed the original answers once.

[Case study](docs/case-study.md) · [Executive demo (ES)](guided-demo/demos.md#pieza-1--ejecutiva-117-s) · [Technical demo (ES)](guided-demo/demos.md#pieza-2--técnica-592-s--9-min-52-s) · [Quick start](#quick-start)

[Interactive architecture](docs/wellmart-roc-architecture.html) · [Technical guide (ES)](docs/guia-tecnica.md) · [Test results (ES)](docs/guia-tecnica.md#-resultados-de-pruebas) · [Atlas setup (ES)](docs/guia-tecnica.md#atlas-m10-desde-cero)

![The cited passage starts the return window at delivery](guided-demo/img/demo-01-plazo-politica.png)

## Demos in Spanish

2 silent MP4s with Spanish captions and 0 audio tracks. The [demo page (ES)](guided-demo/demos.md) includes stills and checksums. The videos are distributed separately.

[Executive text guide · 117 s (ES)](guided-demo/guia-textual-ejecutiva.md) · [Technical text guide · 592 s (ES)](guided-demo/guia-textual-tecnica.md)

[![Executive demo · the answer](guided-demo/img/miniatura-ejecutiva-respuesta.png)](guided-demo/demos.md#pieza-1--ejecutiva-117-s)

[![Technical demo · seven steps](guided-demo/img/miniatura-tecnica-siete-pasos.png)](guided-demo/demos.md#pieza-2--técnica-592-s--9-min-52-s)

<picture>
  <source media="(max-width: 720px)" srcset="docs/img/rf-66-movil.png">
  <img src="docs/img/rf-66-escritorio.png" alt="The Spanish source panel marks the cited return policy and lists related FAQs">
</picture>

[Mobile view](docs/img/rf-66-movil.png) · [How sources are selected](docs/rf-66-fuentes-consulta.md)

## How an answer is built

Text and vector search bring back current policies and FAQs. The agent can open the cited passage and inspect other matches. The application asks for operator approval before storing long-term customer memory.

[![Architecture of a support request](docs/img/arquitectura.png)](docs/img/arquitectura.png)

[Open the full diagram](docs/img/arquitectura.png) · [Read the steps (ES)](docs/guia-tecnica.md#-el-flujo-de-un-turno)

**Adolfo Orozco** made three architecture decisions.

- [D1 · PostgreSQL](docs/operacion-y-decisiones.md#d1--postgresql-como-herramienta-del-agente) keeps orders and products in relational tables. The model can request a tool. The application controls the SQL and customer scope.
- [D6 · Spring AI](docs/operacion-y-decisiones.md#d6--spring-ai-en-lugar-de-langgraph) integrates the tool loop into Java and Spring Boot. This workflow did not require multi-agent coordination with LangGraph.
- [D7 · MongoDB Atlas](docs/operacion-y-decisiones.md#d7--mongodb-atlas-para-la-memoria-y-el-conocimiento) stores documents and conversation context alongside text and vector indexes. The local lab uses its own embedding service.

<a name="-modelo-de-datos-en-mongodb"></a><a name="-el-flujo-de-un-turno"></a>[Walk through a turn (ES)](docs/guia-tecnica.md#-el-flujo-de-un-turno) · [Knowledge](data-models/mongodb-model/modelo-documental.html) · [Memory](data-models/mongodb-model/modelo-memoria.html) · [Orders](data-models/postgresql-model/modelo-relacional.html) · [68 requirements](docs/matriz-trazabilidad.md) · [MongoDB data model (ES)](docs/guia-tecnica.md#-modelo-de-datos-en-mongodb)

[Documentation audit (ES)](docs/auditoria-documental/v1.3.0/DOCUMENTATION_AUDIT_REPORT.md)

## Evidence for the proposed v1.3.0 release

- **Time display** converts timestamps to the configured time zone and preserves date-only values.
- **The setup trial** covered an isolated M10 installation without an LLM. The 32 steps included 7 permission checks and 50 SQL rules. Temporary access was removed.
- [Specification v0.61](docs/wellmart-mongodb-rag-v1.docx), 90 pages in DOCX and [PDF](docs/wellmart-mongodb-rag-v1.pdf). [68 requirements](docs/matriz-trazabilidad.md) = 64 closed + 2 merged + 2 approved as optional. The audit matched 311 forward and 311 reverse edges across an inventory of 413 paths.
- **The regression suite** recorded **1,747 local tests** on the frozen test snapshot. Another **133 PowerShell checks** used test doubles and are counted separately.
- **The validation run** recorded [6/6 CI jobs](https://github.com/bigfito/wellmart-roc/actions/runs/49963038213) on `b5b01e7`. The badge tracks the validation branch. The final revision still needs its own run.
- <a name="️-eliminar-los-datos-de-un-cliente"></a>**[Customer data deletion (ES)](docs/guia-tecnica.md#-eliminar-los-datos-de-un-cliente)** covered deletion in isolated Community and Atlas environments. Operator accounts in MongoDB's `USUARIO` collection and orders in PostgreSQL are outside its scope. Commercial access is read-only through 6 SQL views. Deleting one customer’s memory preserved the other customer’s records.
- [Top 3 retrieval (ES)](docs/guia-tecnica.md#recuperación-por-perfil) on 19 questions. Text and semantic search found the expected sources in 14/19 and 17/19 on both profiles. Hybrid search reached 19/19 on Community and 18/19 on Atlas.
- **Answer quality** · [30/30 evaluated and passed (ES)](docs/guia-tecnica.md#evaluación-vigente), 29/30 strict, 9/9 critical (Q22–Q30), 0 outdated citations and 5/5 independent reviews. Separate conversation checks (23a–23e) passed 5/5. Total LLM spend including the conversation and rejudging was 6.057800 USD.

## Quick start

Use Java 25, Docker Compose and PostgreSQL 18. Start at the repository root with the [configuration guide (ES)](docs/guia-tecnica.md#-puesta-en-marcha). Keep credentials private. Use only an authorized test environment. The application and PostgreSQL run locally.

- <a name="mongodb-atlas--entorno-operativo"></a>**Atlas** is the default. [Prepare an empty M10 (ES)](docs/guia-tecnica.md#atlas-m10-desde-cero) or [start an existing installation (ES)](docs/guia-tecnica.md#mongodb-atlas--entorno-operativo) with its indexes, operator and read-only SQL role already in place.
- <a name="-puesta-en-marcha"></a>**Community** uses the `local` profile. [Set up a fresh lab (ES)](docs/guia-tecnica.md#-puesta-en-marcha) or [resume an existing one (ES)](docs/guia-tecnica.md#mongodb-community--laboratorio-local). Setup can replace data. Check the destination first.

<a name="️-cómo-arrancar-la-aplicación"></a>[Run the tests (ES)](docs/guia-tecnica.md#-cómo-ejecutar-las-suites-de-pruebas) · [Evaluation (ES)](docs/guia-tecnica.md#-evaluación) · [Limitations and precautions (ES)](docs/guia-tecnica.md#-notas-y-limitaciones) · [Start the application (ES)](docs/guia-tecnica.md#-cómo-arrancar-la-aplicación)

On a **prepared** installation, run only the block for your profile from PowerShell. The Atlas launcher reads the private root configuration file. It prompts only when `MONGODB_ATLAS_PASSWORD` is empty and the URI template still contains `${MONGODB_ATLAS_PASSWORD}`.

**Atlas**

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\iniciar-atlas.ps1
```

**Community** · [Review the lab checks (ES)](docs/guia-tecnica.md#-comprobar-el-entorno). The smoke tests recreate the disposable database.

```powershell
docker compose up -d --wait mongod mongot postgres fechas embeddings
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local" "-Dspring-boot.run.arguments=--server.address=127.0.0.1"
```

Open `http://127.0.0.1:8081/login`. Keep the explicit loopback binding for direct starts. Stop with `Ctrl+C` and shut down only services you started. Model calls require separate approval.
