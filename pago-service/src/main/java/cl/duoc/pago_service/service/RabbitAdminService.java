package cl.duoc.pago_service.service;

import cl.duoc.pago_service.dto.BindingDTO;
import cl.duoc.pago_service.dto.ExchangeDTO;
import cl.duoc.pago_service.dto.QueueDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class RabbitAdminService {

    private static final Logger log = LoggerFactory.getLogger(RabbitAdminService.class);

    @Autowired
    private AmqpAdmin amqpAdmin;

    public String crearCola(QueueDTO dto) {
        log.info("[RABBIT-ADMIN] Solicitando creación de cola dinámica: {}", dto.getNombreCola());
        Queue queue = dto.isDurable()
                ? QueueBuilder.durable(dto.getNombreCola()).build()
                : QueueBuilder.nonDurable(dto.getNombreCola()).build();
        String res = amqpAdmin.declareQueue(queue);
        log.info("[RABBIT-ADMIN] Cola '{}' declarada exitosamente en el clúster RabbitMQ", res);
        return "Cola '" + res + "' creada exitosamente en RabbitMQ";
    }

    public boolean eliminarCola(String nombreCola) {
        log.info("[RABBIT-ADMIN] Solicitando eliminación de cola dinámica: {}", nombreCola);
        boolean eliminada = amqpAdmin.deleteQueue(nombreCola);
        log.info("[RABBIT-ADMIN] Resultado de eliminación para '{}': {}", nombreCola, eliminada);
        return eliminada;
    }

    public String crearExchange(ExchangeDTO dto) {
        String tipo = dto.getTipo() != null ? dto.getTipo().toLowerCase() : "direct";
        log.info("[RABBIT-ADMIN] Creando exchange '{}' de tipo '{}'", dto.getNombreExchange(), tipo);

        ExchangeBuilder builder = switch (tipo) {
            case "topic" -> ExchangeBuilder.topicExchange(dto.getNombreExchange());
            case "fanout" -> ExchangeBuilder.fanoutExchange(dto.getNombreExchange());
            case "headers" -> ExchangeBuilder.headersExchange(dto.getNombreExchange());
            default -> ExchangeBuilder.directExchange(dto.getNombreExchange());
        };

        Exchange exchange = dto.isDurable() ? builder.durable(true).build() : builder.durable(false).build();
        amqpAdmin.declareExchange(exchange);
        return "Exchange '" + dto.getNombreExchange() + "' (" + tipo + ") creado exitosamente en RabbitMQ";
    }

    public boolean eliminarExchange(String nombreExchange) {
        log.info("[RABBIT-ADMIN] Eliminando exchange: {}", nombreExchange);
        return amqpAdmin.deleteExchange(nombreExchange);
    }

    public String crearBinding(BindingDTO dto) {
        String rk = dto.getRoutingKey() != null ? dto.getRoutingKey() : "";
        log.info("[RABBIT-ADMIN] Creando binding: exchange='{}' -> queue='{}' (routingKey='{}')",
                dto.getNombreExchange(), dto.getNombreCola(), rk);

        Binding binding = new Binding(
                dto.getNombreCola(),
                Binding.DestinationType.QUEUE,
                dto.getNombreExchange(),
                rk,
                null
        );
        amqpAdmin.declareBinding(binding);
        return String.format("Binding creado: [%s] --(%s)--> [%s]",
                dto.getNombreExchange(), rk, dto.getNombreCola());
    }
}