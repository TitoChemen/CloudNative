package cl.duoc.usuario_service.consumer;

import cl.duoc.usuario_service.dto.AuditoriaEventoDTO;
import cl.duoc.usuario_service.service.AuditoriaService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Component
public class AuditoriaConsumer {

    private final AuditoriaService auditoriaService;

    public AuditoriaConsumer(AuditoriaService auditoriaService) {
        this.auditoriaService = auditoriaService;
    }

    @KafkaListener(
        topics = "auditoria.actividad",
        groupId = "auditoria-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void registrarAuditoria(@Payload AuditoriaEventoDTO evento) {
        auditoriaService.procesarAuditoria(evento);
    }
}