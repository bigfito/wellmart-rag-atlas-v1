# RF-64 · 8G · Preparación de la configuración de Spring Boot

La opción B mantiene el cálculo local de vectores de títulos y memorias. Atlas genera los de las FAQ y las políticas. El [corte de 8H](8H-VERIFICACION.md#resultado-del-corte) se completó. Este control permite repetir la validación de perfiles. No activa la aplicación ni modifica el clúster.

## Comprobación sin conexión

Desde la raíz, con el repositorio local de Maven preparado, ejecutar en PowerShell

```powershell
.\mvnw.cmd -o "-Dtest=PerfilesMongoTests,PreparacionTrasladoAtlasTests,ValidacionAtlasTests,WellmartPropertiesTests" test
```

Las [diez pruebas de preparación](../src/test/java/cloud/bigfito/rag/config/PreparacionTrasladoAtlasTests.java) cargan los YAML base y Atlas en contextos de prueba sin importar archivos de credenciales ni consultar DNS. Comprueban el enlace de las propiedades, la separación de las URI de aplicación y alta, la ausencia de los componentes de alta en el perfil normal y el rechazo de una URI insegura o de una URI de alta ausente con `seed`. Con los siete casos de [selección de perfil](../src/test/java/cloud/bigfito/rag/config/PerfilesMongoTests.java), el resultado conjunto fue **40/40**. Incluye casos de host vacío o mal formado, sufijos DNS engañosos, cuentas cruzadas, URI de alta heredada y sobrescrituras de TLS, base de datos y modo vectorial. El ejercicio no verifica las cuentas del M10.

## Perfiles de ejecución

El [lanzador](../scripts/iniciar-atlas.ps1) selecciona `atlas` y pide la contraseña de `wellmart_app` en cada inicio. El perfil `local` usa Community en el laboratorio y se activa por omisión si se inicia la aplicación sin elegir un perfil. Rechaza servidores remotos. Activar ambos perfiles a la vez detiene el arranque. Consulta las [instrucciones de arranque](../README.md#️-cómo-arrancar-la-aplicación).

Para la ejecución autorizada exigir `WELLMART_ATLAS_HOST` en el entorno del proceso. El valor se obtiene del M10 confirmado por el responsable. Solo se admite el nombre DNS del servidor SRV, sin esquema, usuario, puerto, ruta ni parámetros. No publicarlo en el repositorio. El perfil `atlas` valida el nombre exacto sin distinguir mayúsculas, exige `wellmart_app` en la URI principal y verifica la base, TLS y el modo de búsqueda. Un host vacío o mal formado detiene el arranque. Si se omite la variable, se mantiene el comportamiento del piloto, por lo que su ausencia impide dar el visto bueno al corte. El perfil local conserva su comportamiento.

El archivo [application.yml](../src/main/resources/application.yml) importa de forma opcional el archivo `.env` del directorio de trabajo. Para conservar la configuración actual y aislar el proceso de Atlas, ejecutar el JAR por ruta absoluta desde un directorio de trabajo privado sin `.env` y suministrar solo las propiedades necesarias al proceso. No pasar URI ni contraseñas en argumentos. Comprobar también que no se hereden variables del proceso padre o sobrescrituras externas. Una URI de alta local heredada de `.env` bloquea el arranque estricto. En las pruebas se comprobó que sobrescribir `MONGODB_ALTA_URI` con un valor vacío en una fuente de mayor precedencia neutraliza la URI local para el perfil normal. No depender de que la consola conserve una variable vacía. Preferir el directorio aislado.

Si se solicita un alta por separado, el proceso `atlas,seed` debe recibir las dos URI con las cuentas previstas y el mismo `WELLMART_ATLAS_HOST`. No reutilizar ese entorno al iniciar el servicio normal. Los mensajes de rechazo identifican la propiedad que se debe corregir sin incluir las URI ni sus valores.

## Comprobación del destino antes del corte

El responsable técnico debe contrastar estos valores con la configuración efectiva de despliegue, incluidas las sobrescrituras externas. Registrar únicamente el resultado de cada control.

| Control | Criterio para continuar |
|---|---|
| Aplicación | El perfil previsto es `atlas` sin `seed`. La variable `MONGODB_URI` corresponde a `wellmart_app` en el M10 acordado. La base efectiva es `wellmart`, el esquema es `mongodb+srv` y TLS está activado con comprobación de certificado y nombre. |
| Alta de operadores | Mantener `MONGODB_ALTA_URI` fuera del proceso normal. Si se autoriza un alta, suministrarla solo al proceso independiente con `atlas,seed`. Debe usar `wellmart_alta` en el mismo clúster y base. Restaurar operadores existentes no requiere ejecutar el alta. |
| Permisos | Comparar usuarios, roles efectivos y restricción al M10 con [RF-09](MIGRATION-TO-ATLAS.md#34-seguridad-roles-mínimos-y-usuarios-en-atlas-07-usuarios-y-rolesjs). Mantener fuera de la aplicación cualquier cuenta administrativa o de migración. |
| Conocimiento | `wellmart.busqueda.modo-vector=atlas-auto-embed` y los índices de `faq` y `policy` usan `voyage-4` sobre `content`. |
| Servicios locales | PostgreSQL permanece local con `wellmart_copilot`. El proveedor de historial y memoria es `voyage-4-nano` con 1024 dimensiones y URL de bucle local. |

[ValidacionAtlas](../src/main/java/cloud/bigfito/rag/config/ValidacionAtlas.java) coteja el destino y las cuentas declaradas con la configuración esperada. El nombre DNS debe proceder de una fuente confirmada de forma independiente. Los controles de arranque no comprueban las asignaciones de roles en Atlas ni la disponibilidad de los índices. Verificarlo en el M10 antes del cambio y detenerse ante discrepancias sin publicar URI, contraseñas ni registros de conexión.
