package cloud.bigfito.rag.config;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-01. El arranque avisa en WARN cuando el perfil {@code dev} está activo, porque
 * sus niveles de depuración registran PII y trazas completas del LLM. Se prueba con un
 * {@link MockEnvironment}, sin contexto de Spring ni bases de datos.
 */
class StartupLoggerTests {

    private static final String AVISO_DEV = "Perfil dev activo: los logs incluyen PII y trazas completas del LLM; "
            + "usar solo con datos sintéticos y no publicar estos logs";

    private final Logger logger = (Logger) LoggerFactory.getLogger(StartupLogger.class);
    private final ListAppender<ILoggingEvent> registros = new ListAppender<>();

    @BeforeEach
    void capturar() {
        registros.start();
        logger.addAppender(registros);
    }

    @AfterEach
    void terminar() {
        logger.detachAppender(registros);
        registros.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"dev", "local,dev", "dev,seed"})
    void avisaEnWarnCuandoElPerfilDevEstaActivo(String perfiles) {
        // given
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(perfiles.split(","));

        // when
        new StartupLogger(env).logStartup();

        // then
        assertThat(registros.list).anySatisfy(evento -> {
            assertThat(evento.getLevel()).isEqualTo(Level.WARN);
            assertThat(evento.getFormattedMessage()).isEqualTo(AVISO_DEV);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"atlas", "local", "seed"})
    void noAvisaCuandoDevNoEstaActivo(String perfiles) {
        // given
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(perfiles.split(","));

        // when
        new StartupLogger(env).logStartup();

        // then
        assertThat(registros.list)
                .noneMatch(evento -> evento.getFormattedMessage().contains("Perfil dev activo"));
    }

    @Test
    void sinPerfilesActivosNoAvisa() {
        // given: el entorno por omisión no activa dev
        MockEnvironment env = new MockEnvironment();

        // when
        new StartupLogger(env).logStartup();

        // then
        assertThat(registros.list)
                .noneMatch(evento -> evento.getFormattedMessage().contains("Perfil dev activo"));
    }
}
