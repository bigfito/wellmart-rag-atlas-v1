# Corpus documental sintético — Wellmart ROC (`knowledge-base/`)

Este directorio contiene la especificación factual maestra, las fuentes editables en texto plano, los scripts deterministas de generación y verificación con **Apache PDFBox 3.0.4** y la matriz de coherencia numérica del corpus RAG de **Wellmart Care Stores**.

## Estructura

- `hechos-wellmart.md`: fuente única de verdad con todos los hechos comerciales y operativos numerados (`H-001` a `H-061`), la fecha única de referencia del corpus (`2026-12-10`) y el glosario de valores internos de `01-esquema.sql` al lenguaje del cliente.
- `fichas-producto.md`: fichas ampliadas de los 4 productos citados en `faq-producto.pdf` (`WM-CC-2401`, `WM-CC-2403`, `WM-FR-3101` y `WM-HG-4201`), alineadas con `02-datos-sinteticos.sql`.
- `fuentes/policies/*.txt`: 55 archivos fuente editables de políticas (52 activas del catálogo + 3 políticas de prueba: `pol-devo-011.txt` en `superseded`, `pol-prom-006.txt` en `expired` y `pol-envi-006.txt` en `under_review`).
- `fuentes/faqs/*.txt`: 5 archivos fuente editables de preguntas frecuentes (`faq-producto.txt`, `faq-proceso-de-compra.txt`, `faq-devoluciones.txt`, `faq-descuentos.txt` y `faq-programa-de-fidelidad.txt`).
- `tools/PdfBoxHelper.java`: herramienta Java que utiliza Apache PDFBox 3.0.4 para renderizar PDF de una sola columna con tipografía Unicode libre incrustada (**Liberation Sans**, **Noto Sans** o **DejaVu Sans**), sin ligaduras tipográficas, sin división silábica, sin rutas ni usuarios locales en metadatos, y para extraer el texto exacto con `PDFTextStripper`.
- `generar_pdfs.py`: script que compila `PdfBoxHelper.java` y regenera de forma determinista todos los PDF en `src/main/resources/policies/` y `src/main/resources/faqs/`.
- `verificar_corpus.py`: script que extrae el texto y los metadatos directamente de cada PDF generado con Apache PDFBox (sin leer `fuentes/`) y ejecuta todas las validaciones estructurales, referenciales y de contenido.
- `matriz-coherencia.md`: trazabilidad de cada hecho numérico hacia las secciones de política y FAQs donde aparece.
- `.gitignore`: excluye el entorno local de herramientas descargadas/compiladas (`.tools/`).

## Requisitos

- **Java 25** (`java` y `javac` disponibles en `PATH`).
- **Python 3.13** (`python` disponible en `PATH`; solo utiliza la biblioteca estándar).
- Una tipografía TrueType Unicode de licencia libre instalada en el sistema (`LiberationSans-Regular.ttf`, `NotoSans-Regular.ttf` o `DejaVuSans.ttf`).
- En la primera ejecución, si `knowledge-base/.tools/pdfbox-app.jar` no existe, los scripts descargan automáticamente `pdfbox-app-3.0.4.jar` desde Maven Central dentro de `knowledge-base/.tools/`.

## Cómo regenerar los PDF

Desde la raíz del proyecto:

```powershell
python knowledge-base\generar_pdfs.py
```

El generador limpia cualquier PDF huérfano en `src/main/resources/policies/` y `src/main/resources/faqs/` (conservando `.gitkeep`) y produce salidas binarias deterministas a partir de `knowledge-base/fuentes/`.

## Cómo ejecutar la verificación del corpus

Desde la raíz del proyecto:

```powershell
python knowledge-base\verificar_corpus.py
```

Opciones adicionales útiles:

```powershell
# Imprimir en consola el texto íntegro devuelto por Apache PDFBox para uno o más PDF:
python knowledge-base\verificar_corpus.py --print-extracted src\main\resources\policies\pol-devo-001.pdf

# Evaluar el corpus contra una fecha de referencia distinta sin editar código:
python knowledge-base\verificar_corpus.py --reference-date 2026-12-10
```

El script termina con código de salida `0` únicamente cuando los **55 PDF de políticas** y los **5 PDF de FAQs** superan todos los controles de conteo, nombres de archivo, orden y presencia de etiquetas, tipos y niveles de autoridad, vigencias, conteo de palabras por sección (60 a 150), integridad de citas hacia políticas `active` y hacia `02-datos-sinteticos.sql`, tipografía libre incrustada, ausencia de ligaduras o división silábica, dominios bajo `wellmart.example`, ausencia de marcas reales prohibidas (con excepción de PayPal) y conteo exacto de estados documentales de prueba.
