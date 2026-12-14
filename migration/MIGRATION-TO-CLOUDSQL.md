# Plan de migración de PostgreSQL 18 local a Cloud SQL para PostgreSQL 18

**RF-68 · Ola 9 · Requerimiento funcional obligatorio · Aprobado el 14 de diciembre de 2026**

**Estado de implementación.** En `02c8b83` el perfil `cloudsql`, el procedimiento programado y los archivos Terraform son propuestas. Los ejemplos requieren validación en un destino de prueba autorizado. Confirmar compatibilidad de edición, versión, región, extensiones, parámetros, permisos y costos antes de aprovisionar. Las cifras incluidas son estimaciones.

La [ficha de RF-68](../docs/rf-68-postgresql-cloud-sql.md) define los criterios de cierre. La [estabilización local v1.0.2](../docs/estabilizacion-v1.0.2/README.md) proporciona los planes de consulta y las mediciones previas al piloto. La aplicación y MongoDB Community Server permanecen en local. La ola 9 puede ejecutarse en paralelo con [RF-64](../docs/rf-64-mongodb-atlas.md). El despliegue de la aplicación en Cloud Run y los escenarios de producción se documentan como posibles ampliaciones fuera de esta ola.

**Proyecto GCP** definido en `GOOGLE_CLOUD_PROJECT` · **Motor origen:** PostgreSQL `18.7` (Docker Compose) · **Motor destino:** Cloud SQL para PostgreSQL 18 (`POSTGRES_18`) · **Región recomendada:** `us-central1` · **Alcance:** Piloto / Demo controlado con ruta explícita de endurecimiento hacia producción.

**Documentos y artefactos de referencia:**
- [MODELO-DATOS-POSTGRESQL.md](../data-models/postgresql-model/MODELO-DATOS-POSTGRESQL.md) y [modelo-relacional.html](../data-models/postgresql-model/modelo-relacional.html) — diseño, reglas de negocio y planes `EXPLAIN` del modelo relacional.
- [01-esquema.sql](../data-models/postgresql-model/01-esquema.sql) — esquema `retail`, 12 tablas, restricciones, función `fn_devolucion_no_excede()`, disparador y 6 vistas (`security_invoker = false`).
- [02-datos-sinteticos.sql](../data-models/postgresql-model/02-datos-sinteticos.sql) y [02b-datos-volumen.sql](../data-models/postgresql-model/02b-datos-volumen.sql) — catálogos, 35 casos curados (`WM-0001` a `WM-0035`) y 965 pedidos deterministas de volumen (`WM-0036` a `WM-1000`).
- [03-rol-solo-lectura.sql](../data-models/postgresql-model/03-rol-solo-lectura.sql) — rol `wellmart_copilot` de solo lectura sobre las 6 vistas.
- [04-consultas-copiloto.sql](../data-models/postgresql-model/04-consultas-copiloto.sql) — separación estricta `pan_*` (pantalla con datos personales) vs `cop_*` (herramientas del modelo sin datos personales).
- [05-verificar-datos.sql](../data-models/postgresql-model/05-verificar-datos.sql) — suite de 50 reglas de coherencia (`0` violaciones exigidas).
- [06-actualizar-fechas.sql](../data-models/postgresql-model/06-actualizar-fechas.sql) — actualización horaria de fechas recientes en `America/Mexico_City`.
- [application.yml](../src/main/resources/application.yml), [pom.xml](../pom.xml) y [docker-compose.yml](../docker-compose.yml) — integración local de Spring Boot y HikariCP.

---

## Resumen ejecutivo

Este plan define la migración controlada de la base de datos relacional **Wellmart ROC** (`wellmart`, esquema `retail`) desde el contenedor local **PostgreSQL 18.7** hacia **Google Cloud SQL para PostgreSQL 18 (`POSTGRES_18`)** dentro del proyecto de destino autorizado.

La propuesta preserva íntegramente el contrato relacional y de seguridad actual:
1. **Integridad y separación de datos personales (`RF-28`, `PG-03`):** Se conservan las 12 tablas del esquema `retail`, las > 20 restricciones `CHECK`/`UNIQUE`/`FOREIGN KEY`, el disparador `devolucion_no_excede` (`fn_devolucion_no_excede` con `FOR NO KEY UPDATE`), las 6 vistas con `security_invoker = false` y la frontera entre consultas `pan_*` y `cop_*`.
2. **Menor privilegio estricto (`wellmart_copilot`):** El rol de la aplicación conserva únicamente `CONNECT`, `USAGE ON SCHEMA retail`, `SELECT` sobre las 6 vistas, `search_path = retail`, `default_transaction_read_only = on` y `statement_timeout = '10s'`, revocando explícitamente `cloudsqlsuperuser` y el acceso a `retail.control_fechas`.
3. **Zona horaria y mantenimiento automático (`RF-22`):** La sesión de HikariCP mantiene `SET TIME ZONE 'America/Mexico_City'`, y el servicio Docker `fechas` se reemplaza en la nube por **`pg_cron`** nativo en Cloud SQL (`06-actualizar-fechas.sql` encapsulado en un procedimiento programado cada hora).
4. **Etiquetado explícito Piloto vs. Producción:** El plan recomienda un despliegue inicial de **Piloto/Demo** (`Enterprise`, `db-g1-small` zonal + Cloud SQL Auth Proxy desde la estación local, ~$32 USD/mes 24×7 o ~$8–10 USD/mes bajo demanda) y documenta explícitamente la deuda técnica y arquitectónica requerida para pasar a **Producción** (`Enterprise`, `db-custom-1-3840` Regional HA 99.95 % SLA, IP privada/PSC, JDBC Socket Factory, CMEK y observabilidad avanzada).

---

## 1. Línea base del modelo relacional y preparación del proyecto en GCP

### 1.1 Inventario completo del modelo local (`wellmart`, esquema `retail`, PostgreSQL `18.7`)

El conjunto de datos completo ocupa menos de **5 MB lógicos** (~5,773 filas totales) tras ejecutar `01`, `02` y `02b`:

| Objeto / Tabla | Filas esperadas | Claves, índices y reglas críticas a preservar |
|---|---:|---|
| `retail.pais` | 7 | PK `codigo` (`^[A-Z]{2}$`), `UNIQUE (codigo, moneda)` (`pais_codigo_moneda_uk`). MX, CO, PE, CL, AR, ES, PT. |
| `retail.tienda` | 5 | `bigint GENERATED BY DEFAULT AS IDENTITY`, `UNIQUE (codigo)`, `UNIQUE (tienda_id, pais)` (`tienda_id_pais_uk`). |
| `retail.categoria` | 3 | `UNIQUE (nombre)` (`Cuidado corporal`, `Fragancia`, `Hogar`). |
| `retail.producto` | 15 | `UNIQUE (sku)` (`producto_sku_uk`), `CHECK (peso_gramos > 0)` (`producto_peso_ck`). |
| `retail.precio_producto` | 105 | PK `(producto_id, pais)`, `numeric(12,2) >= 0`. |
| `retail.cliente` | 200 | Índice único funcional `cliente_correo_lower_uk` sobre `lower(correo)` e índice parcial `cliente_telefono_idx` (`WHERE telefono IS NOT NULL`). Datos personales. |
| `retail.direccion` | 391 | `UNIQUE (direccion_id, cliente_id)`, índice `direccion_cliente_idx` e índice único parcial `direccion_una_predeterminada_uk` (`WHERE es_predeterminada`). Datos personales. |
| `retail.orden` | 1,000 | 35 curadas (`WM-0001`–`WM-0035`) + 965 volumen (`WM-0036`–`WM-1000`). `UNIQUE (numero_orden)` (`orden_numero_uk`), índices `orden_cliente_fecha_idx (cliente_id, fecha_orden DESC)`, `orden_tienda_idx`, `orden_direccion_idx`, FKs compuestas `MATCH SIMPLE` (`orden_tienda_pais_fk`, `orden_direccion_cliente_fk`) y 14 restricciones `CHECK` sobre dominios, estados, importes y entrega. |
| `retail.detalle_orden` | 2,895 | `UNIQUE (orden_id, producto_id)` (`detalle_orden_producto_uk`), `ON DELETE RESTRICT`, `detalle_producto_idx`. |
| `retail.pago` | 1,097 | Índice `pago_orden_idx (orden_id)`, `CHECK` `pago_forma_ck`, `pago_estado_ck`, `pago_monto_ck`, `pago_fecha_ck`. Sin PAN/CVV. |
| `retail.devolucion` | 54 | Índice `devolucion_detalle_idx (detalle_orden_id)`, trigger `BEFORE INSERT OR UPDATE` `devolucion_no_excede` → `retail.fn_devolucion_no_excede()` con `FOR NO KEY UPDATE` y `SET search_path = retail`. |
| `retail.control_fechas` | 1 | Tabla interna (`id boolean PRIMARY KEY DEFAULT true CHECK (id)`). `REVOKE ALL` a `PUBLIC` y a `wellmart_copilot`. |
| **6 Vistas** | — | `v_cliente`, `v_orden_resumen` (con `LEFT JOIN LATERAL`), `v_detalle_orden`, `v_pago`, `v_devolucion`, `v_precio_producto`. Todas con `WITH (security_invoker = false)`. |
| **Rol de aplicación** | — | `wellmart_copilot`: `SELECT` únicamente en las 6 vistas; `search_path = retail`, `default_transaction_read_only = on`, `statement_timeout = '10s'`. |
| **Mantenimiento horario** | — | Servicio `fechas` (`06-actualizar-fechas.sql`): avanza pedidos de los últimos 60 días en `America/Mexico_City` con tope `2027-05-31`. |

### 1.2 Comprobaciones previas en el proyecto de destino

Verificar los siguientes puntos en el entorno privado antes de aprovisionar recursos.

| Verificación | Acción previa | Implicación operativa |
|---|---|---|
| **Instancias Cloud SQL** | Revisar las instancias existentes en el proyecto elegido. | Evitar conflictos de nombres y comprobar las cuotas. |
| **Herramientas** | Confirmar la disponibilidad de `gcloud`, Docker, `psql` y Terraform según la ruta elegida. | Comprobar las versiones antes del piloto. |
| **Autenticación** | Validar la sesión de `gcloud` y las credenciales predeterminadas de aplicación (ADC). | Comprobar la facturación y las APIs `sqladmin.googleapis.com` y `secretmanager.googleapis.com` antes de la fase 1. |

---

## 2. Arquitectura destino y decisiones por pilares

### 2.1 Diagrama de arquitectura (`Piloto` y evolución a `Cloud Run`)

```mermaid
flowchart LR
    subgraph Local["Estación Local / Entorno Aplicación"]
        APP["Spring Boot 4.2 + HikariCP\n(rol wellmart_copilot | TZ America/Mexico_City)"]
        PROXY["Cloud SQL Auth Proxy v2\n(127.0.0.1:5433 | mTLS)"]
        APP -->|"Piloto: JDBC localhost:5433"| PROXY
    end

    subgraph GCP["Google Cloud · proyecto de destino (us-central1)"]
        CSQL["Cloud SQL for PostgreSQL 18\n(POSTGRES_18 · Enterprise · DB wellmart)"]
        RETAIL["Esquema retail\n(12 tablas + 6 vistas security_invoker=false\n+ trigger fn_devolucion_no_excede)"]
        CRON["Extensión pg_cron\n(0 * * * * -> sp_actualizar_fechas)"]
        SM["Secret Manager\n(wellmart_copilot y admin)"]
        OBS["Cloud Logging y Cloud Monitoring\n(logs lentos > 1 s y alertas)"]
        CSQL --- RETAIL
        CSQL --- CRON
        CSQL --- OBS
    end

    subgraph CloudTarget["Evolución Cloud Run (Producción)"]
        CRUN["Spring Boot en Cloud Run\n(JDBC Socket Factory 1.31.2)"]
    end

    subgraph External["Otros servicios de Wellmart ROC"]
        MONGO["MongoDB Community Server local"]
        CLAUDE["Anthropic API\n(Claude Opus 5.5)"]
    end

    PROXY -->|"Túnel TLS cifrado (Puerto 3307)"| CSQL
    CRUN -.->|"Producción: IP Privada / PSC"| CSQL
    CRUN -.-> SM
    APP -->|"Conocimiento, memoria e historial"| MONGO
    APP -->|"Orquestación RAG"| CLAUDE
```

### 2.2 Decisiones arquitectónicas, alternativas descartadas y compensaciones

Siguiendo el **Google Cloud Architecture Framework**, se documenta qué pilar se prioriza y qué se sacrifica en cada decisión:

| Decisión | Opción recomendada | Alternativa descartada | Compensación explícita (Pilares) |
|---|---|---|---|
| **1. Región** | **`us-central1` (Iowa)** | `us-east1` o `southamerica-east1` | Comparar el costo y la latencia de Cloud SQL desde la aplicación local antes de elegir la región. |
| **2. Edición y dimensionamiento** | **Piloto:** `ENTERPRISE`, `db-g1-small` (1 vCPU compartido, 1.7 GiB RAM, zonal). **Producción:** `ENTERPRISE`, `db-custom-1-3840` (1 vCPU dedicado, 3.75 GiB RAM, Regional HA) | **Enterprise Plus** (`db-perf-optimized-N-2`+) y **`db-f1-micro`** (0.6 GiB RAM) | En Piloto se prioriza **Optimización de costos** sobre Confiabilidad (sin HA ni SLA financiero). Se descarta `db-f1-micro` por riesgo de presión de memoria con `pg_cron` + CTEs de `05-verificar-datos.sql`. Nota crítica: en Cloud SQL **`POSTGRES_18` usa `ENTERPRISE_PLUS` por defecto**, por lo que debe indicarse explícitamente `--edition=ENTERPRISE` para evitar ~30 % de sobrecosto y mínimo de 2 vCPU. |
| **3. Conectividad** | **Piloto local:** **Cloud SQL Auth Proxy v2** en Docker (`127.0.0.1:5433`). **Producción:** **Cloud SQL JDBC Socket Factory** (`1.31.2`) + **IP Privada / PSC** | Redes autorizadas abiertas (`0.0.0.0/0`) o SSL desactivado | Prioriza **Seguridad (*Zero Trust*)** y **Excelencia operativa**: el Auth Proxy autentica por IAM/OAuth y cifra con mTLS efímero sin abrir puertos de firewall ni modificar código Java durante el piloto. |
| **4. Reemplazo del servicio `fechas`** | **`pg_cron` nativo** en Cloud SQL (`cloudsql.enable_pg_cron=on`) ejecutando `retail.sp_actualizar_fechas()` cada hora | Cloud Scheduler + Cloud Run Job con `psql` | Prioriza **Optimización de costos** ($0 adicional) y **Diseño simple**: la actualización transaccional ocurre dentro del mismo motor en `America/Mexico_City`. Se sacrifica trazabilidad externa en Cloud Workflows (mitigado leyendo `cron.job_run_details`). |
| **5. Método de migración inicial** | **`psql`** vía Auth Proxy para `01` → `02` → `02b` → `03` → `05` (o `pg_dump`/`pg_restore` formato `custom` con `postgres:18.7` si hay cambios vivos) | **`gcloud sql import sql`** y **Database Migration Service (DMS)** | `gcloud sql import sql` **falla** porque no procesa metacomandos de `psql` (`\if :{?recrear_esquema}`, `\gset`, `:'copilot_password'`, `\quit`) presentes en `01` y `03`. DMS es innecesario para < 5 MB deterministas y sin escrituras continuas de producción. |

---

## 3. Estimación de costos mensuales (`us-central1`, FinOps)

Estimación referencial bajo tarifas estándar *on-demand* de [Google Cloud SQL Pricing](https://cloud.google.com/sql/pricing) en **`us-central1`** (Edición **Enterprise**):

| Componente | Escenario A · Piloto / Demo (`db-g1-small` zonal) | Escenario B · Producción HA (`db-custom-1-3840` regional) | Notas de facturación |
|---|---:|---:|---|
| Cómputo (vCPU + RAM, 730 h/mes) | ~$26.00 USD | ~$98.63 USD (1 vCPU ~$60.30 + 3.75 GiB ~$38.33) | En HA el cómputo se factura ×2 por la réplica síncrona zonal. |
| Almacenamiento SSD (`10 GiB` / `20 GiB`) | ~$1.70 USD | ~$6.80 USD (SSD HA ~$0.34/GiB-mes) | Activar `storage-auto-increase` para evitar llenado por logs/WAL. |
| Backups automáticos + PITR (~5 GiB) | ~$0.40 USD | ~$1.60 USD | ~$0.08/GiB-mes sobre espacio usado; `pg_cron` tiene costo $0. |
| IPv4 pública / Auth Proxy | ~$3.65 USD (o $0 con IP privada) | $0.00 USD (con IP Privada / PSC) | Una IPv4 pública inactiva o activa en instancia zonal puede generar cargo por hora (~$0.005/h). |
| **Total mensual estimado (24×7)** | **~$31.75 USD/mes** | **~$107.03 USD/mes** | Si la instancia piloto se detiene fuera de horarios de prueba (`--activation-policy=NEVER`), baja a **~$6–10 USD/mes**. |

**Tres principales generadores de costo (FinOps):**
1. **Horas de encendido y multiplicador ×2 de HA regional** (detener el piloto fuera de sesiones reduce > 70 % el gasto de cómputo).
2. **Edición por omisión de `POSTGRES_18` (`Enterprise Plus`):** no olvidar `--edition=ENTERPRISE` al aprovisionar.
3. **Egress de red y retención prolongada de backups:** co-ubicar en `us-central1` y limitar backups del piloto a 7 días. Se recomienda crear una alerta de presupuesto en el proyecto de destino (umbral 50 % / 80 % / 100 % de $35 USD/mes).

---

## 4. Diseño técnico de seguridad, roles, esquema y aplicación

### 4.1 Modelo de roles y mitigación crítica de `cloudsqlsuperuser` (`03-rol-solo-lectura.sql`)

Para el piloto, inspeccionar los privilegios efectivos del propietario y de la cuenta de aplicación en el destino. Un rol creado desde la consola o la CLI puede tener privilegios adicionales. Verificar siempre sus atributos, pertenencias y acceso a datos con las pruebas de la fase 3.

Para preservar la seguridad estricta de [03-rol-solo-lectura.sql](../data-models/postgresql-model/03-rol-solo-lectura.sql):
1. **Propietario del esquema (`wellmart_owner` o `postgres`):** Ejecuta `01-esquema.sql`, `02`, `02b` y posee las 12 tablas, la función `fn_devolucion_no_excede()` y las 6 vistas `WITH (security_invoker = false)`. Gracias a `security_invoker = false`, cuando `wellmart_copilot` consulta una vista, PostgreSQL evalúa permisos de tabla usando al **propietario de la vista**, no al invocador.
2. **Aislamiento de `wellmart_copilot`:** Se ejecuta `03-rol-solo-lectura.sql` mediante `psql` con `\getenv copilot_password PG_COPILOT_PWD` y se refuerza explícitamente en Cloud SQL:
   ```sql
   -- Garantizar que wellmart_copilot nunca herede privilegios de cloudsqlsuperuser
   REVOKE cloudsqlsuperuser FROM wellmart_copilot;
   REVOKE ALL ON TABLE retail.control_fechas FROM PUBLIC, wellmart_copilot;

   -- Verificación obligatoria (ambas columnas deben devolver false)
   SELECT rolname, rolsuper, pg_has_role(rolname, 'cloudsqlsuperuser', 'member') AS es_cloudsqlsuperuser
     FROM pg_roles
    WHERE rolname = 'wellmart_copilot';
   ```
3. **Gestión de secretos:** Las contraseñas de `postgres`/`wellmart_owner` y `wellmart_copilot` se almacenan en **Google Cloud Secret Manager** y nunca se escriben en archivos del repositorio ni en Terraform. Está prohibido generar llaves JSON descargables de cuentas de servicio: el Auth Proxy local usa las credenciales efímeras de `gcloud auth application-default login` (WIF/OAuth del usuario) y en Cloud Run se usa la identidad adjunta del servicio.

### 4.2 Compatibilidad de los scripts `01`–`06` y migración de `06-actualizar-fechas.sql` a `pg_cron`

| Script | Comportamiento por validar en Cloud SQL `POSTGRES_18` | Ajuste requerido |
|---|---|---|
| `01-esquema.sql` | Compatibilidad prevista al ejecutarlo con `psql` como propietario (`postgres` / `wellmart_owner`). | Ejecutar vía Auth Proxy (no usar `gcloud sql import sql` por los metacomandos `\if` y `\gset`). |
| `02-datos-sinteticos.sql` y `02b-datos-volumen.sql` | Compatibilidad prevista (`SET LOCAL TIME ZONE 'America/Mexico_City'`, `hashtext`, `TRUNCATE ... RESTART IDENTITY CASCADE`). | Ninguno. |
| `03-rol-solo-lectura.sql` | Compatible ejecutado con `psql` con `\getenv copilot_password PG_COPILOT_PWD`. | Añadir `REVOKE cloudsqlsuperuser FROM wellmart_copilot;` tras la creación del rol. |
| `04-consultas-copiloto.sql` | Compatibilidad prevista para `PREPARE` y `EXPLAIN`. | Verificar planes indexados (`orden_numero_uk`, `orden_cliente_fecha_idx`, `detalle_orden_producto_uk`). |
| `05-verificar-datos.sql` | Compatibilidad prevista al ejecutarlo con el propietario de la base (`0` violaciones en 50 reglas). | Ejecutar como `postgres` / `wellmart_owner`, nunca como `wellmart_copilot`. |
| `06-actualizar-fechas.sql` | El bloque `DO $fechas$` se adapta para PostgreSQL 18. | Habilitar bandera `cloudsql.enable_pg_cron=on` y `cron.database_name=wellmart`, crear la extensión `pg_cron` como `postgres` (`cloudsqlsuperuser`) y encapsular el bloque en `retail.sp_actualizar_fechas()` programada con `cron.schedule`. |

**SQL de configuración de `pg_cron` en la base `wellmart` (ejecutado como `postgres`):**

```sql
CREATE EXTENSION IF NOT EXISTS pg_cron;

CREATE OR REPLACE PROCEDURE retail.sp_actualizar_fechas()
LANGUAGE plpgsql
SET TIME ZONE 'America/Mexico_City'
AS $proc$
-- Misma lógica transaccional de data-models/postgresql-model/06-actualizar-fechas.sql
-- (ventana de 60 días y tope 2027-05-31 en America/Mexico_City)
DECLARE
    c_limite constant date := DATE '2027-05-31';
    v_ahora timestamptz;
    v_hoy date;
    v_destino date;
    v_ref date;
    v_dias integer;
BEGIN
    IF to_regnamespace('retail') IS NULL OR to_regclass('retail.orden') IS NULL THEN
        RETURN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM retail.orden LIMIT 1) THEN
        RETURN;
    END IF;

    LOCK TABLE retail.control_fechas IN EXCLUSIVE MODE;
    v_ahora := now();
    v_hoy := current_date;

    SELECT cf.fecha_referencia INTO v_ref FROM retail.control_fechas cf WHERE cf.id;
    IF NOT FOUND THEN
        SELECT MAX(o.fecha_orden::date) INTO v_ref FROM retail.orden o;
        INSERT INTO retail.control_fechas (id, fecha_referencia, actualizado_en)
        VALUES (true, v_ref, v_ahora);
    END IF;

    v_destino := LEAST(v_hoy, c_limite);
    v_dias := v_destino - v_ref;
    IF v_dias <= 0 THEN
        RETURN;
    END IF;

    CREATE TEMP TABLE tmp_movimiento_fechas (orden_id bigint PRIMARY KEY, dias integer NOT NULL) ON COMMIT DROP;
    INSERT INTO tmp_movimiento_fechas (orden_id, dias)
    SELECT o.orden_id,
           CASE
               WHEN o.fecha_orden + make_interval(days => v_dias) > v_ahora
                    OR COALESCE(o.fecha_envio + v_dias > v_hoy, false)
                    OR COALESCE(o.fecha_entrega + v_dias > v_hoy, false)
               THEN v_dias - 1
               ELSE v_dias
           END
      FROM retail.orden o
     WHERE o.fecha_orden::date >= v_ref - 60;

    UPDATE retail.orden o
       SET fecha_orden = o.fecha_orden + make_interval(days => m.dias),
           fecha_envio = o.fecha_envio + m.dias,
           fecha_entrega_estimada = o.fecha_entrega_estimada + m.dias,
           fecha_entrega = o.fecha_entrega + m.dias
      FROM tmp_movimiento_fechas m
     WHERE o.orden_id = m.orden_id AND m.dias > 0;

    UPDATE retail.pago p
       SET pagado_en = p.pagado_en + make_interval(days => m.dias)
      FROM tmp_movimiento_fechas m
     WHERE p.orden_id = m.orden_id AND m.dias > 0 AND p.pagado_en IS NOT NULL;

    UPDATE retail.devolucion dv
       SET fecha_solicitud = dv.fecha_solicitud + make_interval(days => m.dias),
           fecha_resolucion = dv.fecha_resolucion + make_interval(days => m.dias)
      FROM retail.detalle_orden d
      JOIN tmp_movimiento_fechas m ON m.orden_id = d.orden_id
     WHERE dv.detalle_orden_id = d.detalle_orden_id AND m.dias > 0;

    UPDATE retail.control_fechas
       SET fecha_referencia = v_destino, actualizado_en = v_ahora
     WHERE id;
END;
$proc$;

REVOKE ALL ON PROCEDURE retail.sp_actualizar_fechas() FROM PUBLIC, wellmart_copilot;

-- Ejecutar una vez de inmediato y programar cada hora (en el minuto 0)
CALL retail.sp_actualizar_fechas();
SELECT cron.schedule('wellmart-actualizar-fechas', '0 * * * *', 'CALL retail.sp_actualizar_fechas();');
```

### 4.3 Adaptación de Spring Boot (`application.yml`, `application-cloudsql.yml` y `pom.xml`)

Actualmente [application.yml](../src/main/resources/application.yml) fija:
- `spring.datasource.url: jdbc:postgresql://localhost:${POSTGRES_PORT:5432}/${POSTGRES_DB:wellmart}`
- `spring.datasource.hikari.connection-timeout: 3000` (3 segundos)
- `spring.datasource.hikari.connection-init-sql: SET TIME ZONE '${wellmart.zona-horaria}'` (`America/Mexico_City`)

**Ajustes mínimos propuestos (sin modificar los repositorios `PantallaClienteRepository`, `PantallaPedidoRepository`, `CopilotoPedidoRepository` ni `CronometroJdbc`):**

1. **Para el piloto con Cloud SQL Auth Proxy (cero cambios en `pom.xml`):**
   - Crear el perfil propuesto `src/main/resources/application-cloudsql.yml` con el puerto del proxy separado del puerto local. Para la ola 9, pasar `POSTGRES_JDBC_URL` solo al proceso de la aplicación cuando se necesite otra URL. Mantener `POSTGRES_PORT` local (5432 por omisión). [Docker Compose](../docker-compose.yml) publica PostgreSQL mediante esa misma variable y entraría en conflicto con el proxy si ambos usan 5433.
     ```yaml
     spring:
       datasource:
         url: ${POSTGRES_JDBC_URL:jdbc:postgresql://127.0.0.1:5433/${POSTGRES_DB:wellmart}}
         hikari:
           # Absorbe latencia WAN (~55 ms RTT) + handshake mTLS del Auth Proxy
           connection-timeout: 10000
           maximum-pool-size: 10
     ```
   - El rol `wellmart_copilot` sigue aplicando `statement_timeout = 10s` y `default_transaction_read_only = on` en el servidor, y HikariCP mantiene `SET TIME ZONE 'America/Mexico_City'`.
2. **Para evolución futura en Cloud Run / GKE (Cloud SQL JDBC Socket Factory):**
   - Añadir en [pom.xml](../pom.xml):
     ```xml
     <dependency>
         <groupId>com.google.cloud.sql</groupId>
         <artifactId>postgres-socket-factory</artifactId>
         <version>1.31.2</version>
     </dependency>
     ```
   - Configurar `spring.datasource.url: jdbc:postgresql:///${POSTGRES_DB:wellmart}?socketFactory=com.google.cloud.sql.postgres.SocketFactory&cloudSqlInstance=${GOOGLE_CLOUD_PROJECT}:us-central1:wellmart-pg18-pilot&ipTypes=PRIVATE`.
3. **Comportamiento de RF-49.** Verificar el aviso al operador en un máximo de 10 segundos desde la petición, tanto al interrumpir el proxy como al perder el servicio. El límite de adquisición de una conexión en HikariCP no garantiza por sí solo el tiempo de respuesta de la aplicación. Medir el recorrido completo, ajustar los tiempos si es necesario y comprobar que el chat y las consultas locales de políticas y FAQ siguen disponibles.

---

## 5. Infraestructura reproducible (`gcloud` y Terraform)

### 5.1 Comandos `gcloud` para el piloto

Los ejemplos usan PowerShell en Windows. Comprobar cada comando y su código de salida antes de seguir. Confirmar el proyecto y presupuesto, y usar una sola vía de aprovisionamiento. En la ruta de Terraform, comprobar el nombre efectivo de la instancia y del secreto antes de configurar el proxy.

```powershell
$projectId = $env:GOOGLE_CLOUD_PROJECT
if ([string]::IsNullOrWhiteSpace($projectId)) { throw "Define GOOGLE_CLOUD_PROJECT en tu sesión." }

# 0. Autenticación interactiva inicial (una vez en la estación Windows)
gcloud.cmd auth login
gcloud.cmd auth application-default login

# 1. Habilitar APIs requeridas (no interactivo, proyecto explícito)
gcloud.cmd services enable sqladmin.googleapis.com secretmanager.googleapis.com `
  --project="$projectId" --quiet

# 2. Crear instancia Cloud SQL PostgreSQL 18 (Edición ENTERPRISE explícita)
#    Sin --authorized-networks=0.0.0.0/0: el acceso será exclusivamente vía Auth Proxy mTLS
gcloud.cmd sql instances create wellmart-pg18-pilot `
  --project="$projectId" `
  --region=us-central1 `
  --database-version=POSTGRES_18 `
  --edition=ENTERPRISE `
  --tier=db-g1-small `
  --storage-type=SSD `
  --storage-size=10GB `
  --storage-auto-increase `
  --availability-type=zonal `
  --require-ssl `
  --database-flags=cloudsql.enable_pg_cron=on,cron.database_name=wellmart,log_min_duration_statement=1000 `
  --backup-start-time=09:00 `
  --enable-point-in-time-recovery `
  --labels=app=wellmart-roc,env=pilot,owner=arquitectura `
  --format=json `
  --quiet

# 3. Crear base de datos wellmart
gcloud.cmd sql databases create wellmart `
  --instance=wellmart-pg18-pilot `
  --project="$projectId" `
  --charset=UTF8 `
  --collation=en_US.UTF8 `
  --quiet

# 4. Configurar la contraseña de postgres desde la consola de Cloud SQL.
#    Crear el secreto wellmart-pg-copilot-password en Secret Manager.
#    Inyectar los valores en memoria solo para el proceso que los necesita.

# 5. Levantar Cloud SQL Auth Proxy v2 en Docker enlazado solo a loopback 127.0.0.1:5433
docker run -d --name wellmart-cloudsql-proxy `
  -p 127.0.0.1:5433:5433 `
  -v "$env:APPDATA\gcloud\application_default_credentials.json:/config/adc.json:ro" `
  -e GOOGLE_APPLICATION_CREDENTIALS=/config/adc.json `
  gcr.io/cloud-sql-connectors/cloud-sql-proxy:2 `
  --address=0.0.0.0 --port=5433 `
  "${projectId}:us-central1:wellmart-pg18-pilot"
```

### 5.2 Plantilla modular base de Terraform (`infra/cloudsql/`)

```hcl
terraform {
  required_version = ">= 1.9.0"
  required_providers {
    google = {
      source  = "hashicorp/google"
      version = "~> 6.14"
    }
  }
  # En producción, habilitar estado remoto en GCS con versionado y bloqueo:
  # backend "gcs" {
  #   bucket = "<BUCKET_DE_ESTADO>"
  #   prefix = "wellmart-roc/cloudsql"
  # }
}

variable "project_id" {
  type        = string
  description = "ID del proyecto GCP destino."
  # Proporcionar el valor mediante TF_VAR_project_id.
}

variable "region" {
  type        = string
  description = "Región de Google Cloud para el piloto de Cloud SQL."
  default     = "us-central1"
}

variable "environment" {
  type        = string
  description = "Entorno de despliegue: pilot o prod."
  default     = "pilot"
}

variable "tier" {
  type        = string
  description = "Máquina Cloud SQL: db-g1-small (piloto) o db-custom-1-3840 (producción)."
  default     = "db-g1-small"
}

variable "availability_type" {
  type        = string
  description = "ZONAL para piloto o REGIONAL (HA) para producción."
  default     = "ZONAL"
}

resource "google_sql_database_instance" "wellmart" {
  project             = var.project_id
  name                = "wellmart-pg18-${var.environment}"
  region              = var.region
  database_version    = "POSTGRES_18"
  edition             = "ENTERPRISE"
  deletion_protection = var.environment == "prod"

  settings {
    tier              = var.tier
    availability_type = var.availability_type
    disk_type         = "PD_SSD"
    disk_size         = var.environment == "prod" ? 20 : 10
    disk_autoresize   = true

    ip_configuration {
      ipv4_enabled = true
      ssl_mode     = "ENCRYPTED_ONLY"
      # Sin authorized_networks: acceso exclusivo vía Cloud SQL Auth Proxy / Socket Factory
    }

    backup_configuration {
      enabled                        = true
      start_time                     = "09:00" # 03:00 America/Mexico_City
      point_in_time_recovery_enabled = true
    }

    database_flags {
      name  = "cloudsql.enable_pg_cron"
      value = "on"
    }
    database_flags {
      name  = "cron.database_name"
      value = "wellmart"
    }
    database_flags {
      name  = "log_min_duration_statement"
      value = "1000"
    }

    user_labels = {
      app   = "wellmart-roc"
      env   = var.environment
      owner = "arquitectura"
    }
  }
}

resource "google_sql_database" "wellmart_db" {
  project   = var.project_id
  instance  = google_sql_database_instance.wellmart.name
  name      = "wellmart"
  charset   = "UTF8"
  collation = "en_US.UTF8"
}

resource "google_secret_manager_secret" "copilot_password" {
  project   = var.project_id
  secret_id = "wellmart-pg-copilot-password-${var.environment}"
  replication {
    auto {}
  }
  labels = {
    app   = "wellmart-roc"
    env   = var.environment
    owner = "arquitectura"
  }
}
```

---

## 6. Plan de migración por fases, validación y reversión

### Fase 0 — Congelación de línea base local y precondiciones
1. Reservar una instancia local aislada para la ola 9 y conservar una copia verificable del origen. Congelar un commit de Git en local verificando que `05-verificar-datos.sql` reporta `0` violaciones en las 50 reglas y `.\mvnw.cmd -Pintegracion verify` pasa sin fallos (`RF-45`).
2. Capturar como referencia los planes `EXPLAIN (COSTS OFF)` de `04-consultas-copiloto.sql` en el contenedor local `postgres:18.7`.
3. Ejecutar `gcloud.cmd auth login`, confirmar facturación activa y configurar alerta de presupuesto en el proyecto de destino.

### Fase 1 — Aprovisionamiento en el proyecto de destino
1. Ejecutar los comandos de la sección 5.1 (o `terraform apply` tras validar `terraform plan`) para crear `wellmart-pg18-pilot` (`POSTGRES_18`, `ENTERPRISE`, `us-central1`, `pg_cron` activo) y la base `wellmart`.
2. Guardar la contraseña de `wellmart_copilot` en Secret Manager y levantar `wellmart-cloudsql-proxy` en `127.0.0.1:5433`.

### Fase 2 — Migración de esquema, datos, rol de solo lectura y `pg_cron`
Detener las escrituras y el actualizador de fechas de la copia origen. Comparar los datos con una instantánea tomada en ese momento. Preparar un destino vacío y aislado. Detenerse si ya existe el esquema `retail` y verificar el destino antes de continuar.

Usar la ruta A solo para reconstruir el corpus sintético. Los scripts de carga reemplazan datos y calculan fechas. Si deben conservarse fechas o cambios del origen, utilizar la ruta B. En ambas rutas, comprobar el código de salida después de cada comando y detenerse ante cualquier error.

- **Ruta A — Carga limpia determinista por `psql` vía Auth Proxy:**
  ```powershell
  # Obtener la credencial del propietario desde el gestor de secretos para este proceso.
  psql -h 127.0.0.1 -p 5433 -U postgres -d wellmart -v ON_ERROR_STOP=1 -f data-models/postgresql-model/01-esquema.sql
  psql -h 127.0.0.1 -p 5433 -U postgres -d wellmart -v ON_ERROR_STOP=1 -f data-models/postgresql-model/02-datos-sinteticos.sql
  psql -h 127.0.0.1 -p 5433 -U postgres -d wellmart -v ON_ERROR_STOP=1 -f data-models/postgresql-model/02b-datos-volumen.sql
  ```

- **Ruta B — Respaldo lógico de la copia local y restauración en el destino vacío.** Usar herramientas cliente PostgreSQL 18 compatibles en el equipo donde se publica el proxy. Elegir una carpeta privada y cifrada fuera del repositorio. Inyectar por separado la credencial del propietario de origen y la de destino. Confirmar antes los puertos, los usuarios y las bases efectivas. El ejemplo usa el puerto 5432 y la base `wellmart`. Proporcionar el usuario propietario del origen en la variable de proceso `POSTGRES_USER`.

  ```powershell
  $dumpDir = $env:WELLMART_BACKUP_DIR
  if ([string]::IsNullOrWhiteSpace($dumpDir)) { throw "Define WELLMART_BACKUP_DIR fuera del repositorio." }
  $dump = Join-Path $dumpDir "wellmart_retail_18_7.dump"
  if (Test-Path -LiteralPath $dump) { throw "El respaldo ya existe. Usa otra carpeta." }
  if ([string]::IsNullOrWhiteSpace($env:POSTGRES_USER)) { throw "Falta el usuario de origen." }
  pg_dump -h 127.0.0.1 -p 5432 -U "$env:POSTGRES_USER" -d wellmart --format=custom --no-owner --no-privileges --schema=retail --file="$dump"
  if ($LASTEXITCODE) { throw "Falló el respaldo de origen." }
  pg_restore --list "$dump"
  if ($LASTEXITCODE) { throw "Respaldo ilegible." }
  # Cambiar a la identidad de destino y verificar que retail no exista en la base de destino.
  pg_restore -h 127.0.0.1 -p 5433 -U postgres -d wellmart --no-owner --no-privileges --exit-on-error "$dump"
  if ($LASTEXITCODE) { throw "Falló la restauración. Revisar el destino antes de reintentar." }
  ```

- **Paso común a ambas rutas.** Aplicar los permisos después de crear las vistas, también al restaurar con `--no-privileges`. Obtener `PG_COPILOT_PWD` desde el gestor de secretos solo para el proceso y retirarla al terminar. Ejecutar las comprobaciones de la sección 4.1.

  ```powershell
  if ([string]::IsNullOrWhiteSpace($env:PG_COPILOT_PWD)) { throw "Falta la credencial del rol de consulta." }
  psql -h 127.0.0.1 -p 5433 -U postgres -d wellmart -v ON_ERROR_STOP=1 -c '\getenv copilot_password PG_COPILOT_PWD' -f data-models/postgresql-model/03-rol-solo-lectura.sql
  if ($LASTEXITCODE) { throw "Falló la configuración del rol." }
  psql -h 127.0.0.1 -p 5433 -U postgres -d wellmart -v ON_ERROR_STOP=1 -c "REVOKE cloudsqlsuperuser FROM wellmart_copilot;"
  if ($LASTEXITCODE) { throw "Revisar los privilegios del rol antes de continuar." }
  ```

- **Conciliar antes de mover las fechas.** Comparar los recuentos, identificadores, secuencias y contenido de las 12 tablas contra el origen antes de ejecutar el procedimiento. En la ruta A, revisar las diferencias por regeneración y repetir con la ruta B si no se preserva el estado requerido.
- **Configurar `pg_cron`:** Ejecutar el bloque SQL de la sección 4.2 como `postgres` y verificar en `cron.job` y `cron.job_run_details` que la primera corrida de `retail.sp_actualizar_fechas()` finalizó con `status = 'succeeded'` y actualizó `retail.control_fechas`.

### Fase 3 — Validación exhaustiva de integridad, seguridad, planes y aplicación
1. **Conteos del corpus canónico (12 tablas).** Para una copia con cambios usar los recuentos registrados al corte. En la carga canónica confirmar `pais=7`, `tienda=5`, `categoria=3`, `producto=15`, `precio_producto=105`, `cliente=200`, `direccion=391`, `orden=1000`, `detalle_orden=2895`, `pago=1097`, `devolucion=54`, `control_fechas=1`.
2. **50 reglas de negocio (`05-verificar-datos.sql`):** Ejecutar como `postgres` → exigir **`0` violaciones** en las 50 filas.
3. **Pruebas negativas de seguridad con `wellmart_copilot`:**
   - `SELECT * FROM retail.orden LIMIT 1;`, `SELECT * FROM retail.cliente LIMIT 1;` y `SELECT * FROM retail.control_fechas;` deben fallar con `permission denied`.
   - `INSERT`/`UPDATE`/`DELETE` sobre vistas o tablas deben fallar (`cannot execute ... in a read-only transaction` o `permission denied`).
   - `SHOW search_path;` = `retail`, `SHOW default_transaction_read_only;` = `on`, `SHOW statement_timeout;` = `10s`, `pg_has_role('wellmart_copilot', 'cloudsqlsuperuser', 'member')` = `false`.
   - Aislamiento `PG-03`: consultar `WM-0002` con `cliente_id = 1` devuelve `0` filas.
4. **Planes `EXPLAIN (COSTS OFF)` de `04-consultas-copiloto.sql`:** Confirmar uso de `orden_numero_uk`, `orden_cliente_fecha_idx`, `detalle_orden_producto_uk`, `pago_orden_idx`, `devolucion_detalle_idx` y `producto_sku_uk`.
5. **Validación desde Spring Boot:** Levantar la app con `--spring.profiles.active=cloudsql` y MongoDB Community Server local, verificar `SET TIME ZONE 'America/Mexico_City'` en HikariCP, correr las pruebas de integración (`RF-45`, `RF-28`), las preguntas de pedidos/productos de `RF-41` (`Q10`–`Q19`, `Q29`–`Q30`) y la prueba de fallo `RF-49` deteniendo temporalmente `wellmart-cloudsql-proxy` (aviso claro en <= 10 s sin perder el chat ni afectar consultas de políticas en MongoDB).

### Fase 4 — Corte operativo y plan de reversión a PostgreSQL local
- **Corte.** Pausar la aplicación y las escrituras de la copia de la ola 9. Verificar la sincronización final. Iniciar la aplicación con el perfil propuesto `cloudsql` y el proxy en 5433, sin editar el puerto de Docker Compose. Mantener intacto el volumen local. Repetir los controles de la fase 3 antes de aceptar el cambio.
- **Retorno sin cambios en destino.** Confirmar que no hubo escrituras, incluidas las de `pg_cron`. Detener la aplicación, retirar el perfil y la URL del piloto, restablecer la conexión al origen local y verificarla antes de reactivar el servicio de fechas. Medir el tiempo real frente al objetivo de dos minutos.
- **Retorno con cambios en destino.** Suspender la tarea de fechas y las escrituras en Cloud SQL. Respaldar el estado final y restaurar en una base local vacía, conservando el volumen anterior. Revisar la compatibilidad de los objetos específicos de la nube, aplicar `03-rol-solo-lectura.sql` y `05-verificar-datos.sql`, y cotejar los datos, secuencias y permisos antes de cambiar de conexión. Activar un único actualizador de fechas y volver a probar la aplicación. Si falla alguna verificación, mantener la pausa y conservar ambas copias.

### Fase 5 — Brechas explícitas para pasar de Piloto a Producción (Deuda documentada)

> **Etiqueta de prototipo/piloto:** La configuración de Escenario A (`db-g1-small` zonal con Auth Proxy desde estación local) es **exclusiva de piloto y demostración**. Antes de promover a producción se deben cerrar obligatoriamente estas 5 brechas:

1. **Alta Disponibilidad (SLA 99.95 %):** Escalar de `db-g1-small` zonal a `db-custom-1-3840` (o superior) con `availability_type = "REGIONAL"`.
2. **Red privada cero exposición:** Deshabilitar IPv4 pública (`ipv4_enabled = false`), configurar **Private Service Connect / Private IP** en VPC, desplegar Spring Boot en **Cloud Run** con conector VPC y usar `postgres-socket-factory` (`1.31.2`).
3. **Cifrado y auditoría de datos personales (`PII`):** Habilitar **Cloud KMS (CMEK)** en la instancia y `pgaudit` + **Data Access Audit Logs** para auditar lecturas sobre `cliente`, `direccion` y `orden.envio_*`.
4. **Observabilidad y pruebas DR:** Configurar alertas en Cloud Monitoring (CPU > 80 %, memoria > 85 %, disco > 80 %, conexiones activas, fallos en `cron.job_run_details`) y realizar simulacro periódico de restauración PITR.
5. **Rotación e identidad:** Migrar la rotación periódica de credenciales en Secret Manager (o adoptar autenticación IAM de Cloud SQL donde el flujo lo soporte) manteniendo siempre separado el rol `wellmart_copilot`.

---

## 7. Matriz de riesgos y lista de comprobación de aceptación

### 7.1 Matriz de riesgos técnicos

| Riesgo | Impacto | Probabilidad | Mitigación |
|---|---|---|---|
| Usuario `wellmart_copilot` creado vía consola/CLI hereda `cloudsqlsuperuser` | Rompe menor privilegio y permite leer `control_fechas` y tablas base | Alta si se omite | Crear `wellmart_copilot` con `03-rol-solo-lectura.sql`, ejecutar `REVOKE cloudsqlsuperuser FROM wellmart_copilot;` y validar `pg_has_role(...) = false`. |
| `POSTGRES_18` aprovisionado por defecto en edición `ENTERPRISE_PLUS` | Sobrecosto (~+30 %) e imposibilidad de usar `db-g1-small` | Alta en consola/CLI | Fijar explícitamente `--edition=ENTERPRISE` en `gcloud` y `edition = "ENTERPRISE"` en Terraform. |
| Uso de `gcloud sql import sql` con `01-esquema.sql` o `03-rol-solo-lectura.sql` | Fallo de sintaxis por metacomandos `\if`, `\gset`, `\quit` | Segura | Ejecutar los scripts mediante `psql` por el túnel de Cloud SQL Auth Proxy. |
| Desajuste entre `pg_dump` v19 local (Windows) y servidor `18.7` | Advertencias o incompatibilidades de dump/restore | Media | Ejecutar `pg_dump`/`pg_restore` desde la imagen Docker `postgres:18.7`. |
| `pg_cron` no encuentra la base `wellmart` tras habilitar el flag | El job de fechas no corre o apunta a `postgres` | Alta si falta flag | Configurar `cron.database_name=wellmart` junto a `cloudsql.enable_pg_cron=on` (reinicio único al crear instancia). |
| OOM / lentitud en `db-f1-micro` (0.6 GiB RAM) | Caídas durante `05-verificar-datos.sql` o concurrencia | Media | Usar `db-g1-small` (1.7 GiB RAM) como mínimo en piloto. |
| Timeout de HikariCP (`3000 ms`) sobre enlace WAN | Errores intermitentes de conexión al abrir pool (`RF-49`) | Media | Subir `hikari.connection-timeout` a `10000` en `application-cloudsql.yml`, manteniendo `statement_timeout = 10s`. |
| Tope `2027-05-31` de `06-actualizar-fechas.sql` | Las fechas de demostración dejan de avanzar pasada esa fecha | Segura tras mayo 2027 | Documentado por diseño para preservar vigencia de `TRIO3X2`; supervisar avisos en `cron.job_run_details`. |

### 7.2 Lista de comprobación de aceptación

- [ ] Sesión `gcloud` autenticada, facturación verificada y APIs (`sqladmin`, `secretmanager`) activas en el proyecto de destino.
- [ ] Instancia `wellmart-pg18-pilot` (`POSTGRES_18`, `ENTERPRISE`, `us-central1`, `pg_cron` activo, SSL obligatorio, sin `0.0.0.0/0`) y base `wellmart` operativas.
- [ ] Esquema `retail`, datos por la ruta A o B y permisos del rol `wellmart_copilot` verificados a través del proxy; `pg_has_role('wellmart_copilot', 'cloudsqlsuperuser', 'member')` = `false`.
- [ ] `05-verificar-datos.sql` superado con **`0` violaciones** en las 50 reglas y conteos exactos en las 12 tablas.
- [ ] `pg_cron` activo en `wellmart` con `retail.sp_actualizar_fechas()` ejecutándose cada hora y `retail.control_fechas` al día en `America/Mexico_City`.
- [ ] Spring Boot validado contra Cloud SQL (`RF-45`, `RF-28`, `RF-49`, consultas `Q10`–`Q19` y `Q29`–`Q30` de `RF-41`) y ensayo de reversión local verificado.
- [ ] Brechas de Paso a Producción (Sección 6, Fase 5) revisadas antes de habilitar tráfico real.
