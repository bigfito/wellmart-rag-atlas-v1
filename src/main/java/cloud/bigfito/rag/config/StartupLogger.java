package cloud.bigfito.rag.config;

import com.mongodb.ConnectionString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Registra en el log con qué configuración arrancó la aplicación.
 * Nunca escribe credenciales: de MongoDB solo toma servidores y base de datos.
 */
@Component
class StartupLogger {

    private static final Logger log = LoggerFactory.getLogger(StartupLogger.class);

    private final Environment env;

    StartupLogger(Environment env) {
        this.env = env;
    }

    @EventListener(ApplicationReadyEvent.class)
    void logStartup() {
        log.info("Wellmart ROC listo. Puerto: {}. Modelo LLM: {}.",
                env.getProperty("local.server.port", env.getProperty("server.port", "8080")),
                env.getProperty("spring.ai.anthropic.chat.model"));
        log.debug("MongoDB: {}. PostgreSQL: {}. Vector store: {}.",
                mongoTarget(),
                env.getProperty("spring.datasource.url"),
                env.getProperty("spring.ai.vectorstore.type", "activo"));
        if (env.getProperty("spring.ai.anthropic.api-key", "").isBlank()) {
            log.warn("ANTHROPIC_API_KEY no está definida: las llamadas al LLM fallarán.");
        }
    }

    private String mongoTarget() {
        String uri = env.getProperty("spring.mongodb.uri");
        if (uri == null) {
            return "sin configurar";
        }
        ConnectionString cs = new ConnectionString(uri);
        return cs.getHosts() + "/" + cs.getDatabase();
    }
}
