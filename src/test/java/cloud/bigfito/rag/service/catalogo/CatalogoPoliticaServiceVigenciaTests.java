package cloud.bigfito.rag.service.catalogo;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import cloud.bigfito.rag.config.busqueda.BusquedaProperties;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.catalogo.CriteriosPolitica;
import cloud.bigfito.rag.model.catalogo.DireccionCatalogo;
import cloud.bigfito.rag.model.catalogo.DocumentoPolitica;
import cloud.bigfito.rag.model.catalogo.FilaPolitica;
import cloud.bigfito.rag.model.catalogo.OrdenPolitica;
import cloud.bigfito.rag.model.catalogo.PaginaPoliticas;
import cloud.bigfito.rag.model.catalogo.TextosPolitica;
import cloud.bigfito.rag.repository.busqueda.ConocimientoBusquedaRepository;
import cloud.bigfito.rag.repository.catalogo.MongoCatalogoPoliticaRepository;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import cloud.bigfito.rag.service.embeddings.EmbeddingsService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ARQ-03. La vigencia del catálogo se evalúa en la zona del reloj inyectado
 * ({@code wellmart.zona-horaria}, RF-22). El mismo instante cae en días distintos
 * según la zona, así que cada caso fija el reloj y comprueba la fecha efectiva.
 */
class CatalogoPoliticaServiceVigenciaTests {

    private static final String INSTANTE = "2026-12-15T05:00:00Z";

    @ParameterizedTest
    @CsvSource({
            "UTC, 2026-12-15",
            "America/Mexico_City, 2026-12-14"
    })
    void leerEntregaALaBusquedaLaFechaDeLaZonaConfigurada(String zona, String fechaEsperada) {
        // given
        MongoCatalogoPoliticaRepository repositorio = mock(MongoCatalogoPoliticaRepository.class);
        BusquedaConocimientoService busqueda = mock(BusquedaConocimientoService.class);
        when(repositorio.buscarPorId("POL-DEVO-001")).thenReturn(Optional.of(documento("2020-01-01", null)));
        when(busqueda.esFuenteVigente(any(), any())).thenReturn(true);
        CatalogoPoliticaService servicio = servicio(repositorio, busqueda, zona);

        // when
        CatalogoPoliticaService.Lectura lectura = servicio.leer("POL-DEVO-001");

        // then
        assertThat(lectura).isInstanceOf(CatalogoPoliticaService.Lectura.Ok.class);
        assertThat(((CatalogoPoliticaService.Lectura.Ok) lectura).documento().motivoNoVigente()).isNull();
        verify(busqueda).esFuenteVigente(any(), eq(LocalDate.parse(fechaEsperada)));
    }

    @ParameterizedTest
    @CsvSource({
            "UTC, true",
            "America/Mexico_City, false"
    })
    void leerMarcaFueraDeFechasSegunLaZonaConfigurada(String zona, boolean vigenteEsperada) {
        // given: una política vigente solo el 15 dic, con la lógica de vigencia real
        MongoCatalogoPoliticaRepository repositorio = mock(MongoCatalogoPoliticaRepository.class);
        when(repositorio.buscarPorId("POL-DEVO-001")).thenReturn(Optional.of(documento("2026-12-15", "2026-12-15")));
        Clock reloj = Clock.fixed(Instant.parse(INSTANTE), ZoneId.of(zona));
        BusquedaConocimientoService busqueda = new BusquedaConocimientoService(
                mock(ConocimientoBusquedaRepository.class), mock(EmbeddingsService.class),
                new BusquedaProperties(400, 20, 10, 50), reloj);
        CatalogoPoliticaService servicio = new CatalogoPoliticaService(repositorio, busqueda, reloj);

        // when
        CatalogoPoliticaService.Lectura lectura = servicio.leer("POL-DEVO-001");

        // then
        assertThat(lectura).isInstanceOf(CatalogoPoliticaService.Lectura.Ok.class);
        String motivo = ((CatalogoPoliticaService.Lectura.Ok) lectura).documento().motivoNoVigente();
        if (vigenteEsperada) {
            assertThat(motivo).isNull();
        } else {
            assertThat(motivo).isEqualTo(TextosPolitica.motivoFechas());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "UTC, 2026-12-15",
            "America/Mexico_City, 2026-12-14"
    })
    void listarConsultaConLaFechaDeLaZonaConfigurada(String zona, String fechaEsperada) {
        // given
        MongoCatalogoPoliticaRepository repositorio = mock(MongoCatalogoPoliticaRepository.class);
        when(repositorio.listar(any(), any(), anyInt(), anyInt(), any()))
                .thenReturn(new PaginaPoliticas(List.of(), 0, 1, 25));
        CatalogoPoliticaService servicio = servicio(repositorio, mock(BusquedaConocimientoService.class), zona);
        CriteriosPolitica criterios = new CriteriosPolitica(null, false, TipoBusqueda.TEXTO,
                OrdenPolitica.ID, DireccionCatalogo.ASC, 25, 1);

        // when
        CatalogoPoliticaService.Resultado resultado = servicio.consultar(criterios);

        // then
        assertThat(resultado.fallo()).isNull();
        verify(repositorio).listar(OrdenPolitica.ID, DireccionCatalogo.ASC, 1, 25, LocalDate.parse(fechaEsperada));
    }

    @ParameterizedTest
    @CsvSource({
            "UTC, POL-DEVO-001",
            "America/Mexico_City, POL-DEVO-002"
    })
    void ordenPorEstadoUsaLaFechaDeLaZonaConfigurada(String zona, String primeraEsperada) {
        // given: 001 aún no empieza en México; 002 no tiene fechas y siempre está vigente
        CatalogoPoliticaService servicio = servicio(mock(MongoCatalogoPoliticaRepository.class),
                mock(BusquedaConocimientoService.class), zona);
        List<CatalogoPoliticaService.Hit> filas = List.of(
                new CatalogoPoliticaService.Hit(ficha("POL-DEVO-001", "2026-12-15", null), 1, "f", null, null, null),
                new CatalogoPoliticaService.Hit(ficha("POL-DEVO-002", null, null), 2, "f", null, null, null));
        CriteriosPolitica criterios = new CriteriosPolitica("devolver", false, TipoBusqueda.TEXTO,
                OrdenPolitica.ESTADO, DireccionCatalogo.DESC, 25, 1);

        // when
        List<CatalogoPoliticaService.Hit> ordenadas = servicio.ordenar(filas, criterios);

        // then: en UTC ambas están vigentes y desempata el id; en México 002 va primero
        assertThat(ordenadas.getFirst().ficha().id()).isEqualTo(primeraEsperada);
    }

    private static CatalogoPoliticaService servicio(MongoCatalogoPoliticaRepository repositorio,
                                                    BusquedaConocimientoService busqueda, String zona) {
        return new CatalogoPoliticaService(repositorio, busqueda, Clock.fixed(Instant.parse(INSTANTE), ZoneId.of(zona)));
    }

    private static DocumentoPolitica documento(String desde, String hasta) {
        return new DocumentoPolitica(ficha("POL-DEVO-001", desde, hasta), List.of(), List.of(), List.of(),
                null, null, null, null, null, null, null, null, null, null);
    }

    private static FilaPolitica ficha(String id, String desde, String hasta) {
        return new FilaPolitica(id, "Devoluciones", "returns", null, "policy", 3, "all",
                desde, hasta, "2026-01-01", 1, 100, "active", 1);
    }
}
