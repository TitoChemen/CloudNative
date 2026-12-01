package cl.duoc.mensajeria_service.controller;

import cl.duoc.mensajeria_service.config.AnaliticaStreamsConfig;
import cl.duoc.mensajeria_service.listener.DltListener;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/mensajeria/analitica")
@RequiredArgsConstructor
public class AnaliticaController {

    private final AnaliticaStreamsConfig analiticaStreams;
    private final DltListener dltListener;

    @GetMapping("/resumen")
    public ResponseEntity<?> obtenerResumenTiempoReal() {
        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("pagosAprobados", analiticaStreams.getPagosAprobados().get());
        resumen.put("pagosRechazados", analiticaStreams.getPagosRechazados().get());
        resumen.put("montoTotalVentas", analiticaStreams.getMontoTotalVentas().sum());
        resumen.put("eventosAuditoria", analiticaStreams.getEventosAuditoria().get());
        resumen.put("ultimosEventos", analiticaStreams.getUltimosEventos());
        return ResponseEntity.ok(resumen);
    }

    @GetMapping("/dlt")
    public ResponseEntity<?> obtenerMensajesErroneos() {
        Map<String, Object> dlt = new LinkedHashMap<>();
        dlt.put("totalMensajesErroneos", dltListener.getTotalMensajesErroneos().get());
        dlt.put("erroresPorTopicoOrigen", dltListener.getErroresPorTopicoOrigen());
        dlt.put("ultimosErrores", dltListener.getUltimosErrores());
        return ResponseEntity.ok(dlt);
    }
}
