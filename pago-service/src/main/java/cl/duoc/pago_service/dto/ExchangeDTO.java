package cl.duoc.pago_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class ExchangeDTO {

    @NotBlank(message = "El nombre del exchange es obligatorio")
    @Pattern(regexp = "^[a-zA-Z0-9._-]+$", message = "Nombre de exchange inválido")
    private String nombreExchange;

    @Pattern(regexp = "^(direct|topic|fanout|headers)$", message = "Tipo debe ser direct, topic, fanout o headers")
    private String tipo = "direct";

    private boolean durable = true;

    public String getNombreExchange() {
        return nombreExchange;
    }

    public void setNombreExchange(String nombreExchange) {
        this.nombreExchange = nombreExchange;
    }

    public String getTipo() {
        return tipo;
    }

    public void setTipo(String tipo) {
        this.tipo = tipo;
    }

    public boolean isDurable() {
        return durable;
    }

    public void setDurable(boolean durable) {
        this.durable = durable;
    }
}