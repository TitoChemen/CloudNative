package cl.duoc.mensajeria_service.service;

import cl.duoc.mensajeria_service.dto.PedidoEventoDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class PedidoNotificacionService {

    private final EmailService emailService;

    @Value("${kafka.email.enabled:false}")
    private boolean enviarCorreoDesdeKafka;

    public void procesarEventoPedido(PedidoEventoDTO evento) {
        log.info("[KAFKA - pedidos.eventos] Tipo={} | EventoId={} | Origen={}",
                evento.getTipoEvento(), evento.getEventoId(), evento.getOrigen());

        if ("PAGO_RECHAZADO".equalsIgnoreCase(evento.getTipoEvento()) ||
            "PEDIDO_ERROR".equalsIgnoreCase(evento.getTipoEvento())) {
            log.warn("[KAFKA ALERT] Evento de fallo detectado en pedidos.eventos. EventoId={} | Tipo={}",
                    evento.getEventoId(), evento.getTipoEvento());
            return;
        }

        // Opcional: activable con KAFKA_EMAIL_ENABLED=true para no duplicar el correo de RabbitMQ
        if (!enviarCorreoDesdeKafka
                || evento.getPayload() == null
                || evento.getPayload().getClienteEmail() == null) {
            return;
        }

        String asunto = "Confirmación de Pedido (Kafka) #" + evento.getPayload().getPedidoId();
        String cuerpo = String.format(
                "¡Hola! Tu pedido #%d por %s %s fue registrado en nuestro bus de eventos. Equipo Pedidos360.",
                evento.getPayload().getPedidoId(),
                evento.getPayload().getMontoTotal(),
                evento.getPayload().getMoneda()
        );

        emailService.enviarCorreoHtml(evento.getPayload().getClienteEmail(), asunto, cuerpo);
    }
}