package cloud.bigfito.rag.service.copiloto;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ARQ-01: la forma canónica distingue decimales de miles y conserva los casos documentados
 * del verificador (RF-08) y del resumen de conversación (RF-28).
 */
class CanonNumerosTests {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            // casos documentados que no deben romperse
            "1,250.00 | 1250",
            "1.250    | 1250",
            "1250     | 1250",
            "0016     | 16",
            "1.000    | 1000",
            "10.00    | 10",
            // decimales: un solo separador «.», nunca se confunden con miles
            "2.5      | 2.5",
            "2,5      | 2.5",
            "0.5      | 0.5",
            "0,5      | 0.5",
            "2.50     | 2.5",
            "2.05     | 2.05",
            "0.500    | 0.5",
            "3.14159  | 3.14159",
            // miles con ambos separadores o repetidos
            "1.250,00 | 1250",
            "1,250,000 | 1250000",
            "1.250.000 | 1250000",
            "1.250.00 | 1250",
            // enteros y ceros
            "25       | 25",
            "0        | 0",
            "0.00     | 0",
            "007      | 7",
    })
    void canonizaSeparandoDecimalesDeMiles(String numero, String esperada) {
        assertThat(CanonNumeros.canonica(numero)).isEqualTo(esperada);
    }

    @Test
    void unDecimalNoSeIgualaConSuDistorsionEnMiles() {
        assertThat(CanonNumeros.canonica("2.5")).isNotEqualTo(CanonNumeros.canonica("25"));
        assertThat(CanonNumeros.canonica("2,5")).isNotEqualTo(CanonNumeros.canonica("25"));
        assertThat(CanonNumeros.canonica("0.5")).isNotEqualTo(CanonNumeros.canonica("5"));
        assertThat(CanonNumeros.canonica("2.5")).isEqualTo(CanonNumeros.canonica("2,5"));
    }

    @Test
    void lasCifrasDeUnTextoUsanLaMismaFormaCanonica() {
        assertThat(CanonNumeros.cifras("El plazo es 2.5 días.")).containsExactly("2.5");
        assertThat(CanonNumeros.cifras("El plazo es 25 días.")).containsExactly("25");
        assertThat(CanonNumeros.cifras("El plazo es 2.5 días."))
                .doesNotContainAnyElementsOf(CanonNumeros.cifras("El plazo es 25 días."));
        assertThat(CanonNumeros.cifras("WM-0016 por 1,250.00 MXN")).containsExactlyInAnyOrder("16", "1250");
        assertThat(CanonNumeros.cifras(null)).isEmpty();
        assertThat(CanonNumeros.cifras("sin cifras")).isEmpty();
    }
}
