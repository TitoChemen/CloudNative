package cl.duoc.mensajeria_service.service;

import cl.duoc.mensajeria_service.dto.AuditoriaEventoDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class AuditoriaMensajeriaService {

    public void registrarAuditoria(AuditoriaEventoDTO evento, String key, int partition, long offset) {
        log.info("[KAFKA - auditoria.actividad] partition={} offset={} key={} servicio={} accion={} usuario={} timestamp={}",
                partition, offset, key,
                evento.getServicio(), evento.getAccion(), evento.getUsuarioEmail(), evento.getTimestamp());
    }
}