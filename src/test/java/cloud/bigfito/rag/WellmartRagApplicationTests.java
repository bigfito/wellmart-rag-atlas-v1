package cloud.bigfito.rag;

import com.mongodb.client.MongoClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Carga el contexto completo sin tocar el MongoDB local: el doble de {@link MongoClient}
 * sustituye al cliente real del driver (la autoconfiguración se retira ante él), de modo
 * que nada abre conexiones ni monitorea {@code localhost:27017}.
 * <p>
 * La fábrica y el {@link MongoTemplate} que Boot construye sobre ese cliente son reales:
 * {@code SimpleMongoClientDatabaseFactory} aporta el traductor de excepciones verdadero
 * ({@code MongoExceptionTranslator.DEFAULT_EXCEPTION_TRANSLATOR}) que exige
 * {@code DefaultDbRefResolver} al crear el convertidor, y ni el template ni el
 * {@code GridFsTemplate} (perezoso) llaman a {@code getMongoDatabase()} durante el
 * arranque. Así el contexto carga igual que en producción, pero sin conexión, y la
 * prueba pasa con mongod apagado o encendido.
 */
@SpringBootTest
class WellmartRagApplicationTests {

    @MockitoBean
    private MongoClient mongoClient;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Test
    void contextLoads() {
        assertThat(mongoTemplate).isNotNull();
        assertThat(mongoTemplate.getMongoDatabaseFactory()).isInstanceOf(SimpleMongoClientDatabaseFactory.class);
        SimpleMongoClientDatabaseFactory fabrica =
                (SimpleMongoClientDatabaseFactory) mongoTemplate.getMongoDatabaseFactory();
        // La fábrica real descansa sobre el cliente simulado: ningún driver real existe.
        assertThat(fabrica.getMongoCluster()).isSameAs(mongoClient);
        // Traductor no nulo: requisito de DefaultDbRefResolver al crear mappingMongoConverter.
        assertThat(fabrica.getExceptionTranslator()).isNotNull();
    }
}
