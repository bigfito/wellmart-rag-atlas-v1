package cloud.bigfito.rag.repository.acceso;

import java.util.Optional;

import cloud.bigfito.rag.model.acceso.NormalizadorOperador;
import cloud.bigfito.rag.model.acceso.OperadorRegistrado;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

/**
 * Implementación sobre {@link MongoTemplate} que ejecuta una sola lectura indexada sobre la
 * colección configurada para los operadores usando el usuario de solo lectura {@code wellmart_app} (RF-29).
 */
@Repository
public class MongoOperadorLecturaRepository implements OperadorLecturaRepository {

    public static final String COLECCION_USUARIO = "USUARIO";

    private final MongoTemplate mongoTemplate;
    private final String coleccion;

    public MongoOperadorLecturaRepository(MongoTemplate mongoTemplate) {
        this(mongoTemplate, COLECCION_USUARIO);
    }

    @Autowired
    public MongoOperadorLecturaRepository(
            MongoTemplate mongoTemplate,
            @Value("${wellmart.acceso.coleccion:USUARIO}") String coleccion
    ) {
        this.mongoTemplate = mongoTemplate;
        this.coleccion = coleccion;
    }

    @Override
    public Optional<OperadorRegistrado> buscarPorUsername(String usernameNormalizado) {
        String limpio = NormalizadorOperador.normalizarUsername(usernameNormalizado);
        if (limpio.isEmpty()) {
            return Optional.empty();
        }

        Query consulta = Query.query(Criteria.where("username").is(limpio));
        consulta.fields()
                .include("username")
                .include("passwordHash")
                .include("displayName");

        Document doc = mongoTemplate.findOne(consulta, Document.class, coleccion);
        if (doc == null) {
            return Optional.empty();
        }

        String username = doc.getString("username");
        String passwordHash = doc.getString("passwordHash");
        String displayName = doc.getString("displayName");
        if (username == null || passwordHash == null || displayName == null) {
            return Optional.empty();
        }

        return Optional.of(new OperadorRegistrado(username, passwordHash, displayName));
    }
}
