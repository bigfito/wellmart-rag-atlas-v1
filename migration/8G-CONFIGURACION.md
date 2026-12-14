# RF-64 · 8G · Preparación de la configuración de Spring Boot

La opción B mantiene el cálculo local de vectores de títulos y memorias. Atlas genera los de las FAQ y las políticas. Este control se ejecuta antes de solicitar el corte. No activa la aplicación ni modifica el clúster.

## Comprobación sin conexión

Desde la raíz, con el repositorio local de Maven preparado, ejecutar en PowerShell

```powershell
.\mvnw.cmd -o "-Dtest=PreparacionTrasladoAtlasTests,ValidacionAtlasTests,WellmartPropertiesTests" test
```

Las [cinco pruebas de preparación](../src/test/java/cloud/bigfito/rag/config/PreparacionTrasladoAtlasTests.java) cargan los YAML base y Atlas en contextos de prueba sin importar archivos de credenciales ni consultar DNS. Comprueban el enlace de las propiedades, la separación de las URI de aplicación y alta, la ausencia de los componentes de alta en el perfil normal y el rechazo de una URI insegura o de una URI de alta ausente con `seed`. El resultado conjunto fue **28/28**. El ejercicio no verifica las cuentas del M10.

## Comprobación del destino antes del corte

El responsable técnico debe contrastar estos valores con la configuración efectiva de despliegue, incluidas las sobrescrituras externas. Registrar únicamente el resultado de cada control.

| Control | Criterio para continuar |
|---|---|
| Aplicación | El perfil previsto es `atlas` sin `seed`. La variable `MONGODB_URI` corresponde a `wellmart_app` en el M10 acordado. La base efectiva es `wellmart`, el esquema es `mongodb+srv` y TLS está activado con comprobación de certificado y nombre. |
| Alta de operadores | Mantener `MONGODB_ALTA_URI` fuera del proceso normal. Si se autoriza un alta, suministrarla solo al proceso independiente con `atlas,seed`. Debe usar `wellmart_alta` en el mismo clúster y base. Restaurar operadores existentes no requiere ejecutar el alta. |
| Permisos | Comparar usuarios, roles efectivos y restricción al M10 con [RF-09](MIGRATION-TO-ATLAS.md#34-seguridad-roles-mínimos-y-usuarios-en-atlas-07-usuarios-y-rolesjs). Mantener fuera de la aplicación cualquier cuenta administrativa o de migración. |
| Conocimiento | `wellmart.busqueda.modo-vector=atlas-auto-embed` y los índices de `faq` y `policy` usan `voyage-4` sobre `content`. |
| Servicios locales | PostgreSQL permanece local con `wellmart_copilot`. El proveedor de historial y memoria es `voyage-4-nano` con 1024 dimensiones y URL de bucle local. |

[ValidacionAtlas](../src/main/java/cloud/bigfito/rag/config/ValidacionAtlas.java) comprueba el formato de destino, la base y las opciones de seguridad de las URI. No identifica el M10 concreto, no acredita los privilegios y no bloquea todas las sobrescrituras externas del modo vectorial o de SSL. El [repositorio de alta](../src/main/java/cloud/bigfito/rag/repository/acceso/MongoOperadorAltaRepository.java) rechaza explícitamente `wellmart_app`, pero esa comprobación no acredita que otra identidad sea `wellmart_alta`. Ante discrepancias, detener la preparación del corte y corregir la configuración sin publicar URI, contraseñas ni registros de conexión.
