package cl.duoc.pago_service.dto;

import jakarta.validation.constraints.NotBlank;

public class BindingDTO {

    @NotBlank(message = "El nombre de la cola es obligatorio")
    private String nombreCola;

    @NotBlank(message = "El nombre del exchange es obligatorio")
    private String nombreExchange;

    private String routingKey = "";

    public String getNombreCola() {
        return nombreCola;
    }

    public void setNombreCola(String nombreCola) {
        this.nombreCola = nombreCola;
    }

    public String getNombreExchange() {
        return nombreExchange;
    }

    public void setNombreExchange(String nombreExchange) {
        this.nombreExchange = nombreExchange;
    }

    public String getRoutingKey() {
        return routingKey;
    }

    public void setRoutingKey(String routingKey) {
        this.routingKey = routingKey;
    }
}