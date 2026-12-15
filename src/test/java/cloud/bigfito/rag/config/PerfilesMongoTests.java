package cloud.bigfito.rag.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class PerfilesMongoTests {

    private static final String LOCAL = "mongodb://localhost:27017/wellmart?directConnection=true";
    private static final String REMOTO = "mongodb+srv://wellmart_app:marcador-privado@ejemplo.mongodb.net/wellmart";

    private final ApplicationContextRunner contexto = new ApplicationContextRunner()
            .withInitializer(ctx -> {
                var fuentes = ctx.getEnvironment().getPropertySources();
                fuentes.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                fuentes.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                new ConfigDataApplicationContextInitializer().initialize(ctx);
            })
            .withUserConfiguration(ValidacionLocal.class, ValidacionAtlas.class)
            .withPropertyValues("MONGODB_URI=" + LOCAL, "MONGODB_ALTA_URI=");

    @Test
    void porOmisionArrancaLocal() {
        contexto.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getEnvironment().matchesProfiles("local")).isTrue();
            assertThat(ctx.getEnvironment().getProperty("wellmart.busqueda.modo-vector")).isEqualTo("local");
            assertThat(ctx.getEnvironment().getProperty("spring.mongodb.uri")).isEqualTo(LOCAL);
        });
    }

    @Test
    void localExplicitoAdmitePuertoAlternativo() {
        contexto.withPropertyValues("spring.profiles.active=local", "MONGODB_URI=mongodb://127.0.0.1:27187/wellmart")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getEnvironment().getProperty("wellmart.busqueda.modo-vector")).isEqualTo("local");
                    assertThat(ctx.getEnvironment().getProperty("spring.mongodb.uri")).contains("27187");
                });
    }

    @Test
    void atlasExplicitoCargaAutoEmbedYTls() {
        contexto.withPropertyValues("spring.profiles.active=atlas", "MONGODB_URI=" + REMOTO,
                "WELLMART_ATLAS_HOST=ejemplo.mongodb.net").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            var env = ctx.getEnvironment();
            assertThat(env.matchesProfiles("local")).isFalse();
            assertThat(env.getProperty("spring.mongodb.ssl.enabled")).isEqualTo("true");
            assertThat(env.getProperty("wellmart.busqueda.modo-vector")).isEqualTo("atlas-auto-embed");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"local,atlas", "atlas,local", "local,seed,atlas"})
    void noMezclaPerfiles(String perfiles) {
        rechazar("excluyentes", "spring.profiles.active=" + perfiles);
    }

    @Test
    void localRechazaDestinoRemotoInclusoEnAlta() {
        rechazar("MONGODB_URI", "spring.profiles.active=local", "MONGODB_URI=" + REMOTO);
        rechazar("MONGODB_URI", "MONGODB_URI=mongodb://remoto.invalid/wellmart");
        rechazar("MONGODB_ALTA_URI", "spring.profiles.active=local,seed", "MONGODB_ALTA_URI=" + REMOTO);
        rechazar("modo-vector", "spring.profiles.active=local", "wellmart.busqueda.modo-vector=atlas-auto-embed");
    }

    private void rechazar(String motivo, String... valores) {
        contexto.withPropertyValues(valores).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(ctx.getStartupFailure()).hasMessageContaining(motivo).hasNoCause();
            assertThat(ctx.getStartupFailure().getMessage()).doesNotContain("marcador-privado", "mongodb://");
        });
    }
}
