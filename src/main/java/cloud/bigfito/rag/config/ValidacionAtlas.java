package cloud.bigfito.rag.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

/** Impide que el perfil atlas use por accidente el destino local del archivo .env (RF-64). */
@Configuration(proxyBeanMethods = false)
@Profile("atlas")
class ValidacionAtlas {

    /** Valida las propiedades efectivas antes de crear clientes o enlazar credenciales. */
    @Bean
    static BeanFactoryPostProcessor validarDestinoAtlas(Environment entorno) {
        return fabrica -> {
            validarUri(entorno, "spring.mongodb.uri", "MONGODB_URI");
            if (!"wellmart".equals(entorno.getProperty("spring.mongodb.database", "wellmart"))) {
                throw new IllegalStateException("El perfil atlas requiere la base wellmart.");
            }
            if (entorno.matchesProfiles("seed")) {
                validarUri(entorno, "wellmart.acceso.alta.uri", "MONGODB_ALTA_URI");
            }
        };
    }

    private static void validarUri(Environment entorno, String propiedad, String variable) {
        try {
            // ConnectionString con SRV resolvería registros TXT durante la validación.
            URI uri = URI.create(entorno.getProperty(propiedad, ""));
            if (esDestinoAtlas(uri) && opcionesSeguras(uri.getRawQuery())) {
                return;
            }
        } catch (IllegalArgumentException ex) {
            // Tanto el analizador como la resolución de variables pueden incluir secretos en la causa.
            throw errorConfiguracion(variable);
        }
        throw errorConfiguracion(variable);
    }

    private static boolean esDestinoAtlas(URI uri) {
        return "mongodb+srv".equals(uri.getScheme())
                && uri.getHost() != null && uri.getHost().toLowerCase(Locale.ROOT).endsWith(".mongodb.net")
                && uri.getPort() == -1 && !uri.getRawAuthority().endsWith(":")
                && uri.getFragment() == null
                && (uri.getPath().isEmpty() && uri.getRawQuery() == null
                    || "/".equals(uri.getPath()) || "/wellmart".equals(uri.getPath()));
    }

    private static boolean opcionesSeguras(String consulta) {
        if (consulta == null) {
            return true;
        }
        for (String opcion : consulta.split("[&;]")) {
            String[] partes = opcion.split("=", 2);
            if (partes.length != 2) {
                return false;
            }
            String nombre = URLDecoder.decode(partes[0], StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            String valor = URLDecoder.decode(partes[1], StandardCharsets.UTF_8);
            boolean segura = switch (nombre) {
                case "tls", "ssl" -> "true".equalsIgnoreCase(valor);
                case "directconnection", "tlsinsecure", "tlsallowinvalidhostnames",
                     "tlsallowinvalidcertificates", "sslinvalidhostnameallowed" -> "false".equalsIgnoreCase(valor);
                default -> true;
            };
            if (!segura) {
                return false;
            }
        }
        return true;
    }

    private static IllegalStateException errorConfiguracion(String variable) {
        return new IllegalStateException("Revisa " + variable + ". El perfil atlas requiere una URI mongodb+srv "
                + "de un subdominio de mongodb.net con TLS, sin conexión directa y con base wellmart u omitida.");
    }
}
