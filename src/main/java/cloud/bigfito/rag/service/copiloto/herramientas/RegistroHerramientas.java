package cloud.bigfito.rag.service.copiloto.herramientas;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resultados realmente obtenidos en el turno para validar citas DATO en RF-08. */
public final class RegistroHerramientas {

    private final Map<String, String> resultados = new LinkedHashMap<>();
    private final List<String> llamadas = new ArrayList<>();

    public void registrar(String referencia, Object datos) {
        if (referencia != null && datos != null) {
            resultados.put(referencia, String.valueOf(FormateadorDatosHerramienta.paraModelo(datos)));
        }
    }

    public void registrarLlamada(String nombre) {
        llamadas.add(nombre);
    }

    public void registrarFallo(String nombre) {
        llamadas.add("fallo:" + nombre);
    }

    public Map<String, String> resultados() {
        return Map.copyOf(resultados);
    }

    public List<String> llamadas() {
        return List.copyOf(llamadas);
    }
}
