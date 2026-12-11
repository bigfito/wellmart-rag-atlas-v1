package cloud.bigfito.rag.model.cliente;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Criterio validado y normalizado para buscar clientes sin confundir nombres con números. */
public record CriterioBusquedaCliente(String valor, TipoCriterioCliente tipo) {

    private static final Pattern FOLIO = Pattern.compile("(?i)^WM-\\d+$");
    private static final Pattern NUMERO_ENTERO = Pattern.compile("-?\\d+");

    public static CriterioBusquedaCliente detectar(String entrada) {
        String valor = entrada == null ? "" : entrada.trim();
        if (FOLIO.matcher(valor).matches()) {
            return new CriterioBusquedaCliente(valor.toUpperCase(Locale.ROOT), TipoCriterioCliente.FOLIO);
        }
        if (valor.contains("@")) {
            return new CriterioBusquedaCliente(valor, TipoCriterioCliente.CORREO);
        }
        String digitos = valor.replaceAll("\\D", "");
        if (valor.startsWith("+") || digitos.length() >= 9) {
            return new CriterioBusquedaCliente(valor, TipoCriterioCliente.TELEFONO);
        }
        if (NUMERO_ENTERO.matcher(valor).matches()) {
            return new CriterioBusquedaCliente(valor, TipoCriterioCliente.NUMERO);
        }
        return new CriterioBusquedaCliente(valor, TipoCriterioCliente.NOMBRE);
    }

    public long numeroDeCliente() {
        long numero = Long.parseLong(valor);
        if (numero <= 0) {
            throw new IllegalArgumentException("El número de cliente debe ser mayor que cero.");
        }
        return numero;
    }

    public List<String> telefonosCandidatos() {
        String digitos = valor.replaceAll("\\D", "");
        if (valor.startsWith("+")) {
            return List.of("+" + digitos);
        }
        return List.of("+52", "+57", "+51", "+56", "+54", "+34", "+351").stream()
                .map(prefijo -> prefijo + digitos)
                .toList();
    }
}
