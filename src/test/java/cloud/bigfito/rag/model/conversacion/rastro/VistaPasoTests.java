package cloud.bigfito.rag.model.conversacion.rastro;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Nombres visibles de las herramientas del rastro (RF-10): lo guardado no cambia.
 */
class VistaPasoTests {

    @Test
    void lasCuatroHerramientasSeMuestranConNombresClarosSinCambiarLoGuardado() {
        String[][] herramientas = {
                {"pedidos_cliente", "pedidos del cliente"},
                {"detalle_pedido", "detalle del pedido"},
                {"precio_producto", "precio del producto"},
                {"catalogo_productos", "catálogo de productos"}
        };
        for (String[] herramienta : herramientas) {
            VistaPaso paso = new VistaPaso(herramienta[0], null, EstadoPaso.OK, null);
            assertThat(paso.nombreVisible()).as("paso %s", herramienta[0]).isEqualTo(herramienta[1]);
            assertThat(paso.paso()).isEqualTo(herramienta[0]);
        }
    }
}