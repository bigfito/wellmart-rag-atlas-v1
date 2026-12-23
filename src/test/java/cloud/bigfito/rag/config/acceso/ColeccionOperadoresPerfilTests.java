package cloud.bigfito.rag.config.acceso;

import java.io.IOException;

import cloud.bigfito.rag.repository.acceso.MongoOperadorLecturaRepository;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * DOC-03 (revisión del 2026-12-23): fija el nombre de la colección de operadores por perfil.
 * <p>
 * Desde el commit {@code 5e7329a} el nombre es configurable ({@code wellmart.acceso.coleccion},
 * variable {@code WELLMART_COLECCION_OPERADORES}). El valor por omisión {@code USUARIO} de la
 * configuración base se conserva para el seed y la toolchain de migración. El perfil
 * {@code local} (Community) lo fija en {@code usuario} minúscula en {@code application-local.yml}
 * y el perfil {@code atlas} —predeterminado— lo fija en {@code usuario} en
 * {@code application-atlas.yml}. MongoDB distingue mayúsculas: los scripts de instalación
 * (07, 08 y 09), los roles y los datos deben usar el nombre que corresponde al perfil.
 * <p>
 * Carga los YAML del classpath sin importar {@code .env}, crear clientes, resolver DNS ni
 * abrir conexiones: la plantilla de Mongo es un doble de Mockito. Sigue el patrón de
 * {@code PreparacionTrasladoAtlasTests}.
 */
class ColeccionOperadoresPerfilTests {

    /** Doble de MongoTemplate: el repositorio de lectura se ejercita sin base de datos. */
    @TestConfiguration
    static class PlantillaSimulada {

        @Bean
        MongoTemplate mongoTemplate() {
            return mock(MongoTemplate.class);
        }
    }

    private ApplicationContextRunner contexto(String... archivosYaml) {
        return new ApplicationContextRunner().withInitializer(ctx -> {
            var fuentes = ctx.getEnvironment().getPropertySources();
            // Sin variables del proceso ni del sistema: la prueba no hereda un .env externo.
            fuentes.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
            fuentes.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
            var cargador = new YamlPropertySourceLoader();
            try {
                for (String archivo : archivosYaml) {
                    // El primer archivo cargado tiene prioridad, como el perfil sobre la base.
                    fuentes.addLast(cargador.load(archivo, new ClassPathResource(archivo)).getFirst());
                }
            } catch (IOException ex) {
                throw new IllegalStateException("No se pudieron cargar los YAML del perfil.", ex);
            }
        });
    }

    @Test
    void atlasFijaLaColeccionUsuarioEnMinuscula() {
        contexto("application-atlas.yml", "application.yml")
                .withPropertyValues("spring.profiles.active=atlas")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getEnvironment().getProperty("wellmart.acceso.coleccion")).isEqualTo("usuario");
                });
    }

    @Test
    void sinPerfilExplicitoElValorPorOmisionEsUsuarioEnMayuscula() {
        contexto("application.yml")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getEnvironment().getProperty("wellmart.acceso.coleccion")).isEqualTo("USUARIO");
                });
    }

    @Test
    void localExplicitoFijaLaColeccionUsuarioEnMinuscula() {
        contexto("application-local.yml", "application.yml")
                .withPropertyValues("spring.profiles.active=local")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getEnvironment().getProperty("wellmart.acceso.coleccion")).isEqualTo("usuario");
                });
    }

    @Test
    void laVariableDeEntornoPersonalizaLaColeccionEnLaConfiguracionBase() {
        contexto("application.yml")
                .withPropertyValues("WELLMART_COLECCION_OPERADORES=operadores_lab")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getEnvironment().getProperty("wellmart.acceso.coleccion"))
                            .isEqualTo("operadores_lab");
                });
    }

    @Test
    void localNoHeredaLaVariablePorqueElPerfilFijaElNombre() {
        contexto("application-local.yml", "application.yml")
                .withPropertyValues("spring.profiles.active=local", "WELLMART_COLECCION_OPERADORES=otra_coleccion")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    // application-local.yml define el valor directamente: la variable solo
                    // alimenta el marcador de la configuración base, que el perfil tapa.
                    assertThat(ctx.getEnvironment().getProperty("wellmart.acceso.coleccion")).isEqualTo("usuario");
                });
    }

    @Test
    void atlasNoHeredaLaVariablePorqueElPerfilFijaElNombre() {
        contexto("application-atlas.yml", "application.yml")
                .withPropertyValues("spring.profiles.active=atlas", "WELLMART_COLECCION_OPERADORES=otra_coleccion")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    // application-atlas.yml define el valor directamente: la variable solo
                    // alimenta el marcador de la configuración base, que el perfil tapa.
                    assertThat(ctx.getEnvironment().getProperty("wellmart.acceso.coleccion")).isEqualTo("usuario");
                });
    }

    @Test
    void elRepositorioDeLecturaConsultaLaColeccionDelPerfilAtlas() {
        contexto("application-atlas.yml", "application.yml")
                .withPropertyValues("spring.profiles.active=atlas")
                .withUserConfiguration(PlantillaSimulada.class, MongoOperadorLecturaRepository.class)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    var repositorio = ctx.getBean(MongoOperadorLecturaRepository.class);
                    assertThat(repositorio.buscarPorUsername("ana.operadora")).isEmpty();
                    verify(ctx.getBean(MongoTemplate.class))
                            .findOne(any(Query.class), eq(Document.class), eq("usuario"));
                });
    }

    @Test
    void elRepositorioDeLecturaConsultaLaColeccionDelPerfilLocal() {
        contexto("application-local.yml", "application.yml")
                .withPropertyValues("spring.profiles.active=local")
                .withUserConfiguration(PlantillaSimulada.class, MongoOperadorLecturaRepository.class)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    var repositorio = ctx.getBean(MongoOperadorLecturaRepository.class);
                    assertThat(repositorio.buscarPorUsername("ana.operadora")).isEmpty();
                    verify(ctx.getBean(MongoTemplate.class))
                            .findOne(any(Query.class), eq(Document.class), eq("usuario"));
                });
    }

    @Test
    void elRepositorioDeLecturaConsultaUsuarioEnMayusculaSinPerfilAtlas() {
        contexto("application.yml")
                .withUserConfiguration(PlantillaSimulada.class, MongoOperadorLecturaRepository.class)
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    var repositorio = ctx.getBean(MongoOperadorLecturaRepository.class);
                    assertThat(repositorio.buscarPorUsername("ana.operadora")).isEmpty();
                    verify(ctx.getBean(MongoTemplate.class))
                            .findOne(any(Query.class), eq(Document.class), eq("USUARIO"));
                });
    }
}
