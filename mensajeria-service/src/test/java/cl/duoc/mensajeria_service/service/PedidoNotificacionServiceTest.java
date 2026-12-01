package cl.duoc.mensajeria_service.service;

import cl.duoc.mensajeria_service.dto.PedidoEventoDTO;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PedidoNotificacionServiceTest {

    private final EmailService emailService = mock(EmailService.class);
    private final PedidoNotificacionService service = new PedidoNotificacionService(emailService);

    @Test
    void pagoAprobadoConCorreoHabilitadoEnviaEmail() {
        ReflectionTestUtils.setField(service, "enviarCorreoDesdeKafka", true);
        PedidoEventoDTO evento = crearEvento("PAGO_APROBADO", "cliente@correo.cl");

        service.procesarEventoPedido(evento);

        verify(emailService).enviarCorreoHtml(
                eq("cliente@correo.cl"),
                contains("#42"),
                contains("19990")
        );
    }

    @Test
    void pagoAprobadoConCorreoDeshabilitadoNoDuplicaEmail() {
        ReflectionTestUtils.setField(service, "enviarCorreoDesdeKafka", false);
        PedidoEventoDTO evento = crearEvento("PAGO_APROBADO", "cliente@correo.cl");

        service.procesarEventoPedido(evento);

        verify(emailService, never()).enviarCorreoHtml(anyString(), anyString(), anyString());
    }

    @Test
    void pagoRechazadoNoEnviaEmailDeConfirmacion() {
        ReflectionTestUtils.setField(service, "enviarCorreoDesdeKafka", true);
        PedidoEventoDTO evento = crearEvento("PAGO_RECHAZADO", "cliente@correo.cl");

        service.procesarEventoPedido(evento);

        verify(emailService, never()).enviarCorreoHtml(anyString(), anyString(), anyString());
    }

    @Test
    void eventoSinEmailNoFallaNiEnviaCorreo() {
        ReflectionTestUtils.setField(service, "enviarCorreoDesdeKafka", true);
        PedidoEventoDTO evento = crearEvento("PAGO_APROBADO", null);

        service.procesarEventoPedido(evento);

        verify(emailService, never()).enviarCorreoHtml(anyString(), anyString(), anyString());
    }

    private PedidoEventoDTO crearEvento(String tipo, String email) {
        PedidoEventoDTO.PayloadPedido payload = new PedidoEventoDTO.PayloadPedido();
        payload.setPedidoId(42L);
        payload.setClienteEmail(email);
        payload.setMontoTotal(new BigDecimal("19990"));
        payload.setMoneda("CLP");

        PedidoEventoDTO evento = new PedidoEventoDTO();
        evento.setEventoId("evt-1");
        evento.setTipoEvento(tipo);
        evento.setOrigen("pago-service");
        evento.setPayload(payload);
        return evento;
    }
}