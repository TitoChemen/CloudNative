package cl.duoc.mensajeria_service.listener;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Monitorea los Dead Letter Topics de Kafka: registra cada mensaje erróneo (con el tópico, partición
 * y offset de origen y la excepción que lo causó) y lleva contadores por tópico de origen.
 * No reprocesa el mensaje: queda retenido en la DLT según su política de retención (14 días).
 */
@Slf4j
@Component
@Getter
public class DltListener {

    private static final int MAX_RECIENTES = 20;

    private final AtomicLong totalMensajesErroneos = new AtomicLong(0);
    private final Map<String, AtomicLong> erroresPorTopicoOrigen = new ConcurrentHashMap<>();
    private final List<Map<String, Object>> ultimosErrores = Collections.synchronizedList(new ArrayList<>());

    @KafkaListener(
            topics = {"pedidos.eventos.DLT", "auditoria.actividad.DLT"},
            groupId = "mensajeria-dlt-group",
            containerFactory = "dltKafkaListenerContainerFactory"
    )
    public void registrarMensajeErroneo(ConsumerRecord<String, String> record) {
        String topicoOrigen = headerComoTexto(record, KafkaHeaders.DLT_ORIGINAL_TOPIC);
        String excepcion = headerComoTexto(record, KafkaHeaders.DLT_EXCEPTION_FQCN);
        String mensajeError = headerComoTexto(record, KafkaHeaders.DLT_EXCEPTION_MESSAGE);
        Integer particionOrigen = headerComoInt(record, KafkaHeaders.DLT_ORIGINAL_PARTITION);
        Long offsetOrigen = headerComoLong(record, KafkaHeaders.DLT_ORIGINAL_OFFSET);

        totalMensajesErroneos.incrementAndGet();
        erroresPorTopicoOrigen.computeIfAbsent(topicoOrigen, k -> new AtomicLong(0)).incrementAndGet();

        log.error("[DLT] Mensaje erróneo en {} (partición {}, offset {}) <- origen {} (partición {}, offset {}) | {}: {}",
                record.topic(), record.partition(), record.offset(),
                topicoOrigen, particionOrigen, offsetOrigen, excepcion, mensajeError);

        Map<String, Object> registro = new LinkedHashMap<>();
        registro.put("dlt", record.topic());
        registro.put("dltParticion", record.partition());
        registro.put("dltOffset", record.offset());
        registro.put("topicoOrigen", topicoOrigen);
        registro.put("particionOrigen", particionOrigen);
        registro.put("offsetOrigen", offsetOrigen);
        registro.put("excepcion", excepcion);
        registro.put("mensajeError", mensajeError);
        registro.put("registradoEn", Instant.now().toString());

        synchronized (ultimosErrores) {
            ultimosErrores.add(0, registro);
            if (ultimosErrores.size() > MAX_RECIENTES) {
                ultimosErrores.remove(ultimosErrores.size() - 1);
            }
        }
    }

    private String headerComoTexto(ConsumerRecord<?, ?> record, String nombre) {
        Header h = record.headers().lastHeader(nombre);
        return (h == null || h.value() == null) ? "N/A" : new String(h.value(), StandardCharsets.UTF_8);
    }

    private Integer headerComoInt(ConsumerRecord<?, ?> record, String nombre) {
        Header h = record.headers().lastHeader(nombre);
        return (h != null && h.value() != null && h.value().length == Integer.BYTES)
                ? ByteBuffer.wrap(h.value()).getInt() : null;
    }

    private Long headerComoLong(ConsumerRecord<?, ?> record, String nombre) {
        Header h = record.headers().lastHeader(nombre);
        return (h != null && h.value() != null && h.value().length == Long.BYTES)
                ? ByteBuffer.wrap(h.value()).getLong() : null;
    }
}
