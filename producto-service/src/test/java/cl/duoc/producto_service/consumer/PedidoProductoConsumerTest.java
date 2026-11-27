package cl.duoc.producto_service.consumer;

import cl.duoc.producto_service.dto.PedidoEventoDTO;
import cl.duoc.producto_service.service.PedidoStockService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PedidoProductoConsumerTest {

    @Mock
    private PedidoStockService pedidoStockService;

    @InjectMocks
    private PedidoProductoConsumer consumer;

    @Test
    void debeDelegarEventoAlServicioDeStock() {
        PedidoEventoDTO evento = new PedidoEventoDTO();
        evento.setEventoId("evt-001");
        evento.setTipoEvento("PAGO_APROBADO");

        consumer.procesarActualizacionStock(evento);

        verify(pedidoStockService, times(1)).procesarActualizacionStock(evento);
    }
}