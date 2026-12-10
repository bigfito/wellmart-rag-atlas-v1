-- Consultas de solo lectura del copiloto (JdbcClient).
-- En la aplicación los $1 son parámetros (:numeroOrden, :correo, :telefono).
-- Aquí se preparan para poder explicar el plan con un valor concreto.
-- Los planes de abajo son los del optimizador con el volumen de la demo,
-- sin forzar índices.

DEALLOCATE ALL;

-- Folio que el cliente dicta. Índice: orden_numero_uk.
PREPARE cop_por_numero (text) AS
SELECT numero_orden, estado, canal, pais, moneda, tipo_entrega, tienda_nombre,
       subtotal, descuento, costo_envio, total, codigo_promocion, pagos,
       paqueteria, numero_guia, fecha_envio, fecha_entrega_estimada, fecha_entrega,
       unidades_devueltas, monto_reembolsado
  FROM retail.v_orden_resumen
 WHERE numero_orden = $1;

EXPLAIN (COSTS OFF) EXECUTE cop_por_numero('WM-0010');

-- Pedidos de un cliente por correo, del más reciente al más antiguo.
-- Índices: cliente_correo_lower_uk y orden_cliente_fecha_idx.
PREPARE cop_por_correo (text) AS
SELECT c.cliente_id, c.nombre, c.apellido, c.correo,
       o.numero_orden, o.estado, o.fecha_orden, o.moneda, o.total
  FROM retail.v_cliente c
  JOIN retail.v_orden_resumen o ON o.cliente_id = c.cliente_id
 WHERE lower(c.correo) = lower($1)
 ORDER BY o.fecha_orden DESC;

EXPLAIN (COSTS OFF) EXECUTE cop_por_correo('ana.solis@correo.demo');

-- Mismo caso por teléfono. Índice: cliente_telefono_idx.
PREPARE cop_por_telefono (text) AS
SELECT c.cliente_id, c.nombre, c.apellido, c.telefono,
       o.numero_orden, o.estado, o.fecha_orden
  FROM retail.v_cliente c
  JOIN retail.v_orden_resumen o ON o.cliente_id = c.cliente_id
 WHERE c.telefono = $1
 ORDER BY o.fecha_orden DESC;

EXPLAIN (COSTS OFF) EXECUTE cop_por_telefono('+525500010001');

-- ¿Dónde está mi pedido? Índice: orden_numero_uk.
PREPARE cop_envio (text) AS
SELECT numero_orden, estado, tipo_entrega, paqueteria, numero_guia,
       fecha_envio, fecha_entrega_estimada, fecha_entrega, costo_envio,
       tienda_nombre, tienda_ciudad
  FROM retail.v_orden_resumen
 WHERE numero_orden = $1;

EXPLAIN (COSTS OFF) EXECUTE cop_envio('WM-0004');

-- Líneas de esa orden (precio y descuento). Índice: detalle_orden_producto_uk.
PREPARE cop_lineas (text) AS
SELECT sku, nombre, linea, cantidad, precio_unitario, descuento, importe
  FROM retail.v_detalle_orden
 WHERE numero_orden = $1
 ORDER BY detalle_orden_id;

EXPLAIN (COSTS OFF) EXECUTE cop_lineas('WM-0010');

-- Devoluciones, incluido el reclamo por defecto. Índices: orden_numero_uk,
-- detalle_orden_producto_uk y devolucion_detalle_idx.
PREPARE cop_devolucion (text) AS
SELECT devolucion_id, numero_orden, sku, producto, cantidad, motivo, estado,
       monto_reembolsado, fecha_solicitud, fecha_resolucion
  FROM retail.v_devolucion
 WHERE numero_orden = $1
 ORDER BY fecha_solicitud;

EXPLAIN (COSTS OFF) EXECUTE cop_devolucion('WM-0008');

-- Formas de pago de la orden. Índice: pago_orden_idx, llegando por orden_numero_uk.
PREPARE cop_pagos (text) AS
SELECT forma_pago, estado, monto, referencia, pagado_en
  FROM retail.v_pago
 WHERE numero_orden = $1
 ORDER BY pago_id;

EXPLAIN (COSTS OFF) EXECUTE cop_pagos('WM-0010');

-- Precio de lista vigente de un SKU en un país. Índice: producto_sku_uk y precio_producto_pk.
PREPARE cop_precio (text, text) AS
SELECT sku, nombre, linea, tamano, categoria, pais, moneda, precio_lista
  FROM retail.v_precio_producto
 WHERE sku = $1
   AND pais = $2;

EXPLAIN (COSTS OFF) EXECUTE cop_precio('WM-CC-2401', 'MX');
