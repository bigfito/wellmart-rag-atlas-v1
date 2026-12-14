# Seguimiento de 7A

**7A.1 · Las tres correcciones pasaron la [repetición dirigida con Claude Opus 5.5](informe-7A.1-real-01.md).** C08 sigue pendiente por falta de voz verificable. La tabla conserva el resultado del [ensayo inicial 7A-b5e9204-01](informe-7A-b5e9204-01.md) del 14 de diciembre de 2026 sobre `b5e9204`.

| Bloque | Pasan | Fallan | Bloqueados |
|---|---:|---:|---:|
| Preparación | 4 | 0 | 0 |
| Conversación general | 9 | 1 | 0 |
| Cliente, pedidos y memoria | 9 | 1 | 0 |
| Interfaz y catálogos | 7 | 0 | 1 |
| Comprobaciones exclusivas y cierre | 5 | 1 | 0 |
| **Total** | **34** | **3** | **1** |

## Verificación de 7A.1 · 14 de diciembre de 2026

Los mismos subagentes de conversación, clientes e interfaz corrigieron [INC-004, INC-005 e INC-006](../../incidencias.md), respectivamente. Coordinación revisó el código y comprobó que los once archivos de código y pruebas cambiados coincidieran con la copia ensayada.

| Control | Resultado |
|---|---|
| Surefire | 1 020 de 1 020 |
| Failsafe | 131 de 131 en 17 clases. Misma exclusión de alta de operadores que en 7A |
| Node | 42 de 42 |
| Chromium con plantillas MVC y transporte simulado | 14 de 14 a 320 y 1440 px. Se reprodujo el defecto anterior y se comprobó el rechazo de una respuesta alterada |
| Chromium conectado a Spring Boot con modelo simulado | Inicio de sesión, identificación, escalamiento, capacidades, fallo inducido de vectores, alternativa por texto, recuperación híbrida y recarga sin duplicados |

La primera ejecución de Java reveló dos pruebas dependientes de números de evento fijos y una sesión sin revalidación de cliente. Los dobles ahora generan eventos controlados y la prueba exige rechazo del cliente ausente. Se repuso el documento de preguntas que faltaba en la copia. La primera pasada de integración tuvo un fallo de preparación por las cuatro cuentas de demostración ausentes. Se crearon cuentas sintéticas y se repitió el bloque completo.

Se usaron bases de prueba independientes y el servicio local de embeddings para las consultas normales. El fallo se indujo en la aplicación de prueba. Se retiraron los recursos temporales y se mantuvo el proceso habitual de 8081. Se hicieron **cero llamadas adicionales a Claude**.

## Repetición dirigida con modelo real

En la corrida posterior `7A.1-real-01` se usaron las 10 solicitudes adicionales autorizadas. A05, B07 y S04 pasaron. El balance acumulado de ambas versiones es de 37 casos con resultado favorable y C08 bloqueado. La validación final requiere la escucha con lector de pantalla y los controles de la versión de cierre.

[Instrucciones y registro](../README.md) · [Matriz de casos](../CASOS.md) · [Plantilla](./_PLANTILLA.md)
