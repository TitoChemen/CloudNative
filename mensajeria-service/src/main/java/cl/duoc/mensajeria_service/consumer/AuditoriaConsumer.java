package cl.duoc.mensajeria_service.consumer;

import cl.duoc.mensajeria_service.dto.AuditoriaEventoDTO;
import cl.duoc.mensajeria_service.service.AuditoriaMensajeriaService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AuditoriaConsumer {

    private final AuditoriaMensajeriaService auditoriaMensajeriaService;

    @KafkaListener(
            topics = "auditoria.actividad",
            groupId = "mensajeria-auditoria-group",
            containerFactory = "auditoriaKafkaListenerContainerFactory"
    )
    public void registrarAuditoria(
            @Payload AuditoriaEventoDTO evento,
            @Header(value = KafkaHeaders.RECEIVED_KEY, required = false) String key,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset) {

        auditoriaMensajeriaService.registrarAuditoria(evento, key, partition, offset);
    }
}