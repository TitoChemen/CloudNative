package cl.duoc.pago_service.controller;

import cl.duoc.pago_service.dto.BindingDTO;
import cl.duoc.pago_service.dto.ExchangeDTO;
import cl.duoc.pago_service.dto.QueueDTO;
import cl.duoc.pago_service.service.RabbitAdminService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class RabbitAdminController {

    @Autowired
    private RabbitAdminService adminService;

    @PostMapping("/queues")
    public ResponseEntity<?> crearCola(@Valid @RequestBody QueueDTO dto) {
        String mensaje = adminService.crearCola(dto);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("estado", "OK", "mensaje", mensaje));
    }

    @DeleteMapping("/queues/{nombre}")
    public ResponseEntity<?> eliminarCola(@PathVariable String nombre) {
        boolean eliminada = adminService.eliminarCola(nombre);
        if (eliminada) {
            return ResponseEntity.ok(Map.of("estado", "OK", "mensaje", "Cola '" + nombre + "' eliminada correctamente"));
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("estado", "ERROR", "mensaje", "No se encontró o no se pudo eliminar la cola: " + nombre));
    }

    @PostMapping("/exchanges")
    public ResponseEntity<?> crearExchange(@Valid @RequestBody ExchangeDTO dto) {
        String mensaje = adminService.crearExchange(dto);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("estado", "OK", "mensaje", mensaje));
    }

    @DeleteMapping("/exchanges/{nombre}")
    public ResponseEntity<?> eliminarExchange(@PathVariable String nombre) {
        boolean eliminado = adminService.eliminarExchange(nombre);
        if (eliminado) {
            return ResponseEntity.ok(Map.of("estado", "OK", "mensaje", "Exchange '" + nombre + "' eliminado correctamente"));
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("estado", "ERROR", "mensaje", "No se encontró el exchange: " + nombre));
    }

    @PostMapping("/bindings")
    public ResponseEntity<?> crearBinding(@Valid @RequestBody BindingDTO dto) {
        String mensaje = adminService.crearBinding(dto);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("estado", "OK", "mensaje", mensaje));
    }
}