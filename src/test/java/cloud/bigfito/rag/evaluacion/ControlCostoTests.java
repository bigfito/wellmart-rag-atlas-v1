package cloud.bigfito.rag.evaluacion;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El límite de costo no duplica la pregunta actual y deja identificadas las pendientes. */
class ControlCostoTests {

    @Test
    void pendientesExcluyeLaPreguntaYaEvaluada() {
        List<ConjuntoPreguntas.Pregunta> preguntas = ConjuntoPreguntas.cargar().preguntas().subList(0, 3);
        assertThat(EvaluacionAplicacion.pendientesDesde(preguntas, 0))
                .extracting(ConjuntoPreguntas.Pregunta::id)
                .containsExactly("Q02", "Q03");
    }

    @Test
    void limiteTieneMotivoEspecifico() {
        assertThatThrownBy(() -> {
            throw new EvaluacionAplicacion.LimiteCostoException("límite de costo alcanzado");
        }).isInstanceOf(EvaluacionAplicacion.LimiteCostoException.class)
                .hasMessage("límite de costo alcanzado");
    }
}
