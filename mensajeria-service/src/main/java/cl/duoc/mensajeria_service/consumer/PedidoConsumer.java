package cl.duoc.mensajeria_service.consumer;

import cl.duoc.mensajeria_service.dto.PedidoEventoDTO;
import cl.duoc.mensajeria_service.service.PedidoNotificacionService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PedidoConsumer {

    private final PedidoNotificacionService pedidoNotificacionService;

    @KafkaListener(
            topics = "pedidos.eventos",
            groupId = "mensajeria-group",
            containerFactory = "pedidoKafkaListenerContainerFactory"
    )
    public void procesarNotificacionPedido(@Payload PedidoEventoDTO evento) {
        pedidoNotificacionService.procesarEventoPedido(evento);
    }
}