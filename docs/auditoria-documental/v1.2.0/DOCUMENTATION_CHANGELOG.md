# Registro de cambios de Wellmart ROC v1.2.0

[Auditoría documental](DOCUMENTATION_AUDIT_REPORT.md) · [Hallazgos](DOCUMENTATION_FINDINGS.md) · [Brechas](DOCUMENTATION_GAP_ANALYSIS.md) · [Plan de corrección](DOCUMENTATION_REMEDIATION_PLAN.md) · [Trazabilidad](DOCUMENTATION_TRACEABILITY.md) · [Registro de cambios](DOCUMENTATION_CHANGELOG.md)

Línea base `47e6052` del 15 de diciembre de 2026. Todos los cambios son de esta auditoría y se hicieron en la rama local `auditoria-documental-v1.2.0`. No había cambios previos sin confirmar. Los seis informes de esta carpeta son archivos nuevos y no figuran en la tabla. Los controles V remiten a los [resultados de validación](DOCUMENTATION_AUDIT_REPORT.md#16-resultados-de-validación).

El alcance autorizado fue el de las correcciones documentales seguras: texto demostrado por el código o la configuración. No se modificaron el código, el documento base ni los diagramas.

| Fecha y revisión | Archivo y ubicación | Situación inicial | Cambio y fundamento | Hallazgo | Autorización o alcance | Verificación y resultado |
|---|---|---|---|---|---|---|
| 15 dic 2026 · C-101 | `MODELO-DATOS-MONGODB.md` 10, 53, 71 y 79-82 | Atribuía vectores locales de títulos y memorias a ambos perfiles | Cinco pasajes separan el laboratorio del perfil `atlas`. Fundamento: `application-atlas.yml` 19-30 | H-101 | Corrección segura | V1 y V5. Conforme |
| 15 dic 2026 · C-102 | `MIGRATION-TO-ATLAS.md` 54, 135, 173, 301-316 y 413 | Presentaba la Subfase B como descartada y citaba una variable inexistente | Nota de inventario de partida, umbrales por perfil, tres filas nuevas en la tabla de configuración, variable `WELLMART_VECTOR_MODE` y paso de reversión | H-101 y H-112 | Corrección segura | V1 y V5. Conforme |
| 15 dic 2026 · C-103 | `8G-CONFIGURACION.md` 3 y 35 | Describía en presente el cálculo local del corte de 8H | Dos pasajes marcan el estado de 8H como histórico y remiten a la Subfase B | H-101 | Corrección segura | V1 y V5. Conforme |
| 15 dic 2026 · C-104 | `.env.example` 53 | El comentario atribuía los vectores al servicio local sin distinguir perfil | Comentario de dos líneas que distingue los perfiles. No cambia ninguna variable | H-101 | Corrección segura, solo comentario | V7. Las mismas 33 claves |
| 15 dic 2026 · C-105 | `knowledge-base/README.md` 129 | Pedía mantener el servicio de vectores si Atlas lo compartía | Indica que el perfil `atlas` no usa el servicio local | H-101 | Corrección segura | V5. Conforme |
| 15 dic 2026 · C-106 | `MODELO-MEMORIA-MONGODB.md` 35, 92, 347, 430 y 439-454 | Compactación «sin resumen»; índices y ejemplos sin perfil | Resumen local, marca «solo `local`» en dos índices, nota en dos ejemplos y alcance de los scripts 05 y 06 | H-112 | Corrección segura | V1 y V5. Conforme |
| 15 dic 2026 · C-107 | `SUBFASE-B-PLAN.md` 9 | Describía en presente el estado anterior a la subfase | Tiempo verbal en pasado | H-112 | Corrección segura | V5. Conforme |
| 15 dic 2026 · C-108 | `README.md` 287, 370, 1008, 1029, 1043 y tabla de recuperación | Faltaban requisitos y avisos; la orden de `rejuzgar` no admitía su límite | Aviso de que RF-33 no alcanza Atlas, ruta de Docker Desktop, límite de 2,70 USD, JDK 25, efecto de omitir el host de Atlas, orden para detener los servicios y aviso sobre el banco de la medición | H-103, H-104, H-105 y H-113 | Corrección segura | V1 y V5. Conforme. La orden no se ejecutó |
| 15 dic 2026 · C-109 | `docs/matriz-trazabilidad.md` 18 y 114 | Citaba la versión 0.59 y no recogía la revisión de RF-41 | Versión 0.60 y tres líneas sobre la causa de Q30, el cambio de Q15 y la corrida pendiente | H-110 y H-111 | Corrección segura | V1 y V5. Conforme |
| 15 dic 2026 · C-110 | `docs/revision-referencias-rf41.md` 3 | Decía que las fuentes se conservaron | Añade la ampliación de Q15 del 15 de diciembre | H-110 | Corrección segura | V5. Conforme |
| 15 dic 2026 · C-111 | `migration/RF41-SUBFASE-B.md` 34 y 42 | Definición imprecisa de MRR y métricas sin banco identificado | Definición del README y aviso sobre el banco | H-104 y H-115 | Corrección segura | V5. Conforme |
| 15 dic 2026 · C-112 | `knowledge-base/matriz-coherencia.md` 49 | La fila de `H-053` citaba `FAQ-PROD-015` | Se retira la referencia. Fundamento: búsqueda en el texto de la FAQ | H-116 | Corrección segura | V5. Conforme |
| 15 dic 2026 · C-113 | `docs/auditoria-copiloto-final.md` 9, 11, 19, 35 y 37 | Siete enlaces abrían una línea distinta de la citada | Números de línea actualizados | H-114 | Corrección segura | V3. Siete de siete |
| 15 dic 2026 · C-114 | `README.md` 163 | Enlazaba solo la auditoría de v1.1.0 | Añade el enlace a esta auditoría | Ninguno | Referencia a la entrega | V1. Conforme |
