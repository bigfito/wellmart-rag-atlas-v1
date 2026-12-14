package cloud.bigfito.rag.repository.busqueda;

import java.time.Clock;
import java.util.List;

import cloud.bigfito.rag.config.busqueda.BusquedaProperties;
import cloud.bigfito.rag.config.busqueda.BusquedaProperties.ModoVector;
import cloud.bigfito.rag.model.busqueda.ColeccionConocimiento;
import cloud.bigfito.rag.model.busqueda.TipoBusqueda;
import cloud.bigfito.rag.model.embeddings.ExcepcionEmbeddings;
import cloud.bigfito.rag.service.busqueda.BusquedaConocimientoService;
import cloud.bigfito.rag.service.embeddings.EmbeddingsService;
import com.mongodb.MongoCommandException;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** RF-64. Ejercita el recorrido desde el servicio hasta la agregación sin abrir conexiones. */
class BusquedaAtlasTests {

    private static final String CONSULTA = "devolucio\u0301n";
    private static final List<Double> VECTOR = List.of(0.6, 0.8);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final EmbeddingsService embeddings = mock(EmbeddingsService.class);

    private BusquedaConocimientoService servicio(ModoVector modo) {
        var propiedades = new BusquedaProperties(200, 20, 5, 50, modo);
        var repositorio = new MongoConocimientoBusquedaRepository(mongo, propiedades);
        return new BusquedaConocimientoService(repositorio, embeddings, propiedades, Clock.systemUTC());
    }

    @ParameterizedTest
    @EnumSource(TipoBusqueda.class)
    void atlasEnChatYCatalogosNuncaSolicitaVectoresLocales(TipoBusqueda tipo) {
        comprobarConsultas(tipo, ModoVector.ATLAS_AUTO_EMBED);
        verifyNoInteractions(embeddings);
    }

    @ParameterizedTest
    @EnumSource(TipoBusqueda.class)
    void localSoloCalculaUnVectorPorSolicitudSemanticaOHibrida(TipoBusqueda tipo) {
        when(embeddings.vectorizarPregunta(CONSULTA)).thenReturn(VECTOR);
        comprobarConsultas(tipo, ModoVector.LOCAL);
        verify(embeddings, times(tipo.requiereVector() ? 3 : 0)).vectorizarPregunta(CONSULTA);
    }

    private void comprobarConsultas(TipoBusqueda tipo, ModoVector modo) {
        when(mongo.aggregate(any(Aggregation.class), any(String.class), eq(Document.class)))
                .thenReturn(new AggregationResults<>(List.of(), new Document()));
        var servicio = servicio(modo);
        servicio.buscar(CONSULTA, tipo);
        servicio.buscarFaqs(" " + CONSULTA + " ", tipo, 5);
        servicio.buscarPoliticasCatalogo(CONSULTA, tipo);

        for (ColeccionConocimiento coleccion : ColeccionConocimiento.values()) {
            var captor = ArgumentCaptor.forClass(Aggregation.class);
            verify(mongo, times(2)).aggregate(captor.capture(), eq(coleccion.nombreColeccion()), eq(Document.class));
            boolean politica = coleccion == ColeccionConocimiento.POLICY;
            int limiteChat = tipo == TipoBusqueda.HIBRIDA ? 20 : politica ? 10 : 5;
            int limiteCatalogo = politica ? 300 : tipo == TipoBusqueda.HIBRIDA ? 20 : 5;
            comprobarPipeline(captor.getAllValues().getFirst(), tipo, modo, coleccion, limiteChat);
            comprobarPipeline(captor.getAllValues().getLast(), tipo, modo, coleccion, limiteCatalogo);
        }
    }

    private void comprobarPipeline(Aggregation agregacion, TipoBusqueda tipo, ModoVector modo,
                                   ColeccionConocimiento coleccion, int limite) {
        List<Document> etapas = agregacion.toPipeline(Aggregation.DEFAULT_CONTEXT);
        Document primera = etapas.getFirst();
        if (tipo == TipoBusqueda.TEXTO) {
            assertThat(primera.get("$search", Document.class).getString("index")).isEqualTo(coleccion.indiceTexto());
            assertThat(etapas.get(1)).isEqualTo(new Document("$limit", limite));
            assertThat(etapas.toString()).doesNotContain("$vectorSearch", "queryVector");
            return;
        }
        if (tipo == TipoBusqueda.HIBRIDA) {
            Document fusion = primera.get("$rankFusion", Document.class);
            assertThat(fusion.getBoolean("scoreDetails")).isTrue();
            Document ramas = fusion.get("input", Document.class).get("pipelines", Document.class);
            List<Document> texto = ramas.getList("texto", Document.class);
            assertThat(texto.getFirst()).containsKey("$search");
            assertThat(texto.getLast()).isEqualTo(new Document("$limit", limite));
            primera = ramas.getList("semantica", Document.class).getFirst();
            assertThat(etapas.get(3).get("$set", Document.class)).containsKeys("origen", "puntajeSemantico");
        }
        Document vectorial = primera.get("$vectorSearch", Document.class);
        assertThat(vectorial).containsEntry("index", coleccion.indiceVectorial())
                .containsEntry("limit", limite).containsEntry("numCandidates", Math.max(200, limite))
                .containsEntry("filter", new Document("metadata.status", coleccion.estadoVigente()));
        if (modo == ModoVector.ATLAS_AUTO_EMBED) {
            assertThat(vectorial).containsEntry("path", "content")
                    .containsEntry("query", new Document("text", "devolución")).doesNotContainKey("queryVector");
        } else {
            assertThat(vectorial).containsEntry("path", coleccion.rutaVector())
                    .containsEntry("queryVector", VECTOR).doesNotContainKey("query");
        }
    }

    @Test
    void soloTraduceErroresDelProveedorEnLasRamasAutoEmbed() {
        MongoCommandException comando = mock(MongoCommandException.class);
        when(comando.getErrorCode()).thenReturn(8);
        when(comando.getErrorMessage()).thenReturn("Embedding provider rate limit exceeded, retry later");
        var cuota = new DataAccessResourceFailureException("Agregación fallida", comando);
        var red = new DataAccessResourceFailureException("Servidor inaccesible");
        when(mongo.aggregate(any(Aggregation.class), eq("faq"), eq(Document.class)))
                .thenThrow(comando, cuota, red, cuota);

        var atlas = servicio(ModoVector.ATLAS_AUTO_EMBED);
        assertThatThrownBy(() -> atlas.buscar(CONSULTA, TipoBusqueda.SEMANTICA))
                .isInstanceOf(ExcepcionEmbeddings.class).hasCause(comando);
        assertThatThrownBy(() -> atlas.buscar(CONSULTA, TipoBusqueda.HIBRIDA))
                .isInstanceOf(ExcepcionEmbeddings.class).hasCause(cuota);
        assertThatThrownBy(() -> atlas.buscar(CONSULTA, TipoBusqueda.HIBRIDA)).isSameAs(red);
        assertThatThrownBy(() -> atlas.buscar(CONSULTA, TipoBusqueda.TEXTO)).isSameAs(cuota);
        verifyNoInteractions(embeddings);
    }
}
