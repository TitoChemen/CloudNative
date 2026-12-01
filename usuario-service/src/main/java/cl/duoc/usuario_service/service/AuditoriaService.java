package cl.duoc.usuario_service.service;

import cl.duoc.usuario_service.dto.AuditoriaEventoDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class AuditoriaService {

    private static final Logger log = LoggerFactory.getLogger(AuditoriaService.class);

    public void procesarAuditoria(AuditoriaEventoDTO evento) {
        log.info("[AUDITORIA KAFKA] Servicio: {} | Acción: {} | Usuario: {} | Timestamp: {}",
                evento.getServicio(), evento.getAccion(), evento.getUsuarioEmail(), evento.getTimestamp());
    }
}