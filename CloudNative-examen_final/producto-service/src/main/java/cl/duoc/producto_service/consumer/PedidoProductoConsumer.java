package cl.duoc.producto_service.consumer;

import cl.duoc.producto_service.dto.PedidoEventoDTO;
import cl.duoc.producto_service.service.PedidoStockService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Component
public class PedidoProductoConsumer {

    private final PedidoStockService pedidoStockService;

    public PedidoProductoConsumer(PedidoStockService pedidoStockService) {
        this.pedidoStockService = pedidoStockService;
    }

    @KafkaListener(
        topics = "pedidos.eventos",
        groupId = "producto-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void procesarActualizacionStock(@Payload PedidoEventoDTO evento) {
        pedidoStockService.procesarActualizacionStock(evento);
    }
}