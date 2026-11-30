package cl.duoc.pago_service.controller;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo;
import org.apache.kafka.clients.admin.MemberDescription;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

/**
 * Métricas de Kafka: offsets, lag y distribución del consumo, además de las
 * políticas de retención vigentes y el estado de los Dead Letter Topics (DLT).
 * Protegido por JWT igual que KafkaAdminController (ruta /api/v1/kafka/** del Gateway).
 */
@RestController
@RequestMapping("/api/v1/kafka/metrics")
public class KafkaMetricsController {

    private static final List<String> TOPICOS_DLT = List.of("pedidos.eventos.DLT", "auditoria.actividad.DLT");
    private static final List<String> CONFIGS_RETENCION = List.of(
            "retention.ms", "retention.bytes", "cleanup.policy", "segment.ms", "min.insync.replicas");

    private final KafkaAdmin kafkaAdmin;

    public KafkaMetricsController(KafkaAdmin kafkaAdmin) {
        this.kafkaAdmin = kafkaAdmin;
    }

    private AdminClient crearCliente() {
        return AdminClient.create(kafkaAdmin.getConfigurationProperties());
    }

    private ResponseEntity<Map<String, Object>> manejarError(Exception e, String contexto) {
        if (e instanceof InterruptedException) {
            Thread.currentThread().interrupt();
        }
        Throwable causa = (e instanceof ExecutionException && e.getCause() != null) ? e.getCause() : e;
        HttpStatus status = (causa instanceof UnknownTopicOrPartitionException)
                ? HttpStatus.NOT_FOUND : HttpStatus.INTERNAL_SERVER_ERROR;
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("error", contexto + ": " + causa.getMessage());
        return ResponseEntity.status(status).body(error);
    }

    private double porcentaje(long parte, long total) {
        return total == 0 ? 0.0 : Math.round(parte * 10000.0 / total) / 100.0;
    }

    // ===================== CONSUMER GROUPS: OFFSETS, LAG Y DISTRIBUCIÓN =====================

    // 1. Resumen del lag de todos los consumer groups
    @GetMapping("/consumer-groups/lag")
    public ResponseEntity<Map<String, Object>> lagDeTodosLosGrupos() {
        try (AdminClient client = crearCliente()) {
            List<Map<String, Object>> grupos = new ArrayList<>();
            for (ConsumerGroupListing listado : client.listConsumerGroups().all().get()) {
                Map<String, Object> fila = new LinkedHashMap<>();
                fila.put("groupId", listado.groupId());
                try {
                    Map<String, Object> g = calcularLagGrupo(client, listado.groupId());
                    fila.put("estado", g.get("estado"));
                    fila.put("miembros", g.get("miembros"));
                    fila.put("lagTotal", g.get("lagTotal"));
                } catch (ExecutionException e) {
                    fila.put("error", String.valueOf(e.getCause() != null ? e.getCause().getMessage() : e.getMessage()));
                }
                grupos.add(fila);
            }
            Map<String, Object> respuesta = new LinkedHashMap<>();
            respuesta.put("totalGrupos", grupos.size());
            respuesta.put("grupos", grupos);
            return ResponseEntity.ok(respuesta);
        } catch (InterruptedException | ExecutionException e) {
            return manejarError(e, "Error al calcular el lag de los consumer groups");
        }
    }

    // 2. Offsets, lag y distribución del consumo de un grupo
    @GetMapping("/consumer-groups/{groupId}/lag")
    public ResponseEntity<Map<String, Object>> lagDeUnGrupo(@PathVariable(name = "groupId") String groupId) {
        try (AdminClient client = crearCliente()) {
            return ResponseEntity.ok(calcularLagGrupo(client, groupId));
        } catch (InterruptedException | ExecutionException e) {
            return manejarError(e, "Error al calcular el lag del grupo '" + groupId + "'");
        }
    }

    private Map<String, Object> calcularLagGrupo(AdminClient client, String groupId)
            throws ExecutionException, InterruptedException {

        ConsumerGroupDescription descripcion = client.describeConsumerGroups(Collections.singleton(groupId))
                .all().get().get(groupId);

        Map<TopicPartition, OffsetAndMetadata> comprometidos = client.listConsumerGroupOffsets(groupId)
                .partitionsToOffsetAndMetadata().get();

        // Partición -> consumidor que la tiene asignada
        Map<TopicPartition, String> duenos = new HashMap<>();
        for (MemberDescription m : descripcion.members()) {
            for (TopicPartition tp : m.assignment().topicPartitions()) {
                duenos.put(tp, m.consumerId());
            }
        }

        // Último offset (log-end-offset) de cada partición consumida por el grupo
        Map<TopicPartition, OffsetSpec> consulta = new HashMap<>();
        for (TopicPartition tp : comprometidos.keySet()) {
            consulta.put(tp, OffsetSpec.latest());
        }
        Map<TopicPartition, ListOffsetsResultInfo> finales = consulta.isEmpty()
                ? Collections.<TopicPartition, ListOffsetsResultInfo>emptyMap()
                : client.listOffsets(consulta).all().get();

        List<TopicPartition> ordenadas = new ArrayList<>(comprometidos.keySet());
        ordenadas.sort(Comparator.comparing(TopicPartition::topic).thenComparingInt(TopicPartition::partition));

        long lagTotal = 0;
        long offsetTotal = 0;
        List<Map<String, Object>> particiones = new ArrayList<>();
        // consumidor -> [cantidad de particiones, lag, offset comprometido acumulado]
        Map<String, long[]> porMiembro = new TreeMap<>();

        for (TopicPartition tp : ordenadas) {
            OffsetAndMetadata om = comprometidos.get(tp);
            if (om == null) {
                continue;
            }
            long actual = om.offset();
            ListOffsetsResultInfo info = finales.get(tp);
            long fin = (info != null) ? info.offset() : actual;
            long lag = Math.max(0L, fin - actual);
            String dueno = duenos.getOrDefault(tp, "SIN_ASIGNAR");

            lagTotal += lag;
            offsetTotal += actual;
            long[] acumulado = porMiembro.computeIfAbsent(dueno, k -> new long[3]);
            acumulado[0] += 1;
            acumulado[1] += lag;
            acumulado[2] += actual;

            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("topico", tp.topic());
            fila.put("particion", tp.partition());
            fila.put("currentOffset", actual);
            fila.put("logEndOffset", fin);
            fila.put("lag", lag);
            fila.put("consumidor", dueno);
            particiones.add(fila);
        }

        List<Map<String, Object>> distribucion = new ArrayList<>();
        for (Map.Entry<String, long[]> e : porMiembro.entrySet()) {
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("consumidor", e.getKey());
            fila.put("particionesAsignadas", e.getValue()[0]);
            fila.put("lag", e.getValue()[1]);
            fila.put("offsetAcumulado", e.getValue()[2]);
            fila.put("porcentajeDelConsumo", porcentaje(e.getValue()[2], offsetTotal));
            distribucion.add(fila);
        }

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("groupId", descripcion.groupId());
        resultado.put("estado", String.valueOf(descripcion.state()));
        resultado.put("miembros", descripcion.members().size());
        resultado.put("lagTotal", lagTotal);
        resultado.put("offsetAcumuladoTotal", offsetTotal);
        resultado.put("particiones", particiones);
        resultado.put("distribucionPorConsumidor", distribucion);
        return resultado;
    }

    // ===================== TÓPICOS: OFFSETS, DISTRIBUCIÓN Y RETENCIÓN =====================

    // 3. Offsets por partición, distribución de mensajes y políticas de retención de un tópico
    @GetMapping("/topics/{nombre}/offsets")
    public ResponseEntity<Map<String, Object>> offsetsDeTopico(@PathVariable(name = "nombre") String nombre) {
        try (AdminClient client = crearCliente()) {
            return ResponseEntity.ok(calcularOffsetsTopico(client, nombre, true));
        } catch (InterruptedException | ExecutionException e) {
            return manejarError(e, "Error al obtener offsets del tópico '" + nombre + "'");
        }
    }

    private Map<String, Object> calcularOffsetsTopico(AdminClient client, String nombre, boolean incluirRetencion)
            throws ExecutionException, InterruptedException {

        TopicDescription desc = client.describeTopics(Collections.singleton(nombre))
                .allTopicNames().get().get(nombre);

        Map<TopicPartition, OffsetSpec> primeros = new HashMap<>();
        Map<TopicPartition, OffsetSpec> ultimos = new HashMap<>();
        for (TopicPartitionInfo p : desc.partitions()) {
            TopicPartition tp = new TopicPartition(nombre, p.partition());
            primeros.put(tp, OffsetSpec.earliest());
            ultimos.put(tp, OffsetSpec.latest());
        }
        Map<TopicPartition, ListOffsetsResultInfo> ini = client.listOffsets(primeros).all().get();
        Map<TopicPartition, ListOffsetsResultInfo> fin = client.listOffsets(ultimos).all().get();

        long totalRetenidos = 0;
        for (TopicPartitionInfo p : desc.partitions()) {
            TopicPartition tp = new TopicPartition(nombre, p.partition());
            totalRetenidos += fin.get(tp).offset() - ini.get(tp).offset();
        }

        List<Map<String, Object>> particiones = new ArrayList<>();
        for (TopicPartitionInfo p : desc.partitions()) {
            TopicPartition tp = new TopicPartition(nombre, p.partition());
            long inicial = ini.get(tp).offset();
            long finalOffset = fin.get(tp).offset();
            long retenidos = finalOffset - inicial;

            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("particion", p.partition());
            fila.put("earliestOffset", inicial);
            fila.put("latestOffset", finalOffset);
            fila.put("mensajesRetenidos", retenidos);
            fila.put("porcentajeDelTopico", porcentaje(retenidos, totalRetenidos));
            fila.put("lider", p.leader() != null ? p.leader().id() : null);
            fila.put("replicas", p.replicas().stream().map(Node::id).collect(Collectors.toList()));
            fila.put("isr", p.isr().stream().map(Node::id).collect(Collectors.toList()));
            particiones.add(fila);
        }

        Map<String, Object> resultado = new LinkedHashMap<>();
        resultado.put("topico", nombre);
        resultado.put("totalMensajesRetenidos", totalRetenidos);
        resultado.put("factorReplicacion", desc.partitions().get(0).replicas().size());
        resultado.put("particiones", particiones);

        if (incluirRetencion) {
            ConfigResource recurso = new ConfigResource(ConfigResource.Type.TOPIC, nombre);
            Config config = client.describeConfigs(Collections.singleton(recurso)).all().get().get(recurso);
            Map<String, String> politicas = new LinkedHashMap<>();
            for (String clave : CONFIGS_RETENCION) {
                ConfigEntry entrada = config.get(clave);
                politicas.put(clave, entrada != null ? entrada.value() : null);
            }
            resultado.put("politicasRetencion", politicas);
        }
        return resultado;
    }

    // ===================== DEAD LETTER TOPICS =====================

    // 4. Mensajes retenidos en los DLT (mensajes erróneos que agotaron reintentos o no eran recuperables)
    @GetMapping("/dlt")
    public ResponseEntity<Map<String, Object>> estadoDeLosDlt() {
        try (AdminClient client = crearCliente()) {
            Set<String> existentes = client.listTopics().names().get();
            List<Map<String, Object>> dlts = new ArrayList<>();
            long totalMensajes = 0;

            for (String dlt : TOPICOS_DLT) {
                Map<String, Object> fila = new LinkedHashMap<>();
                fila.put("topico", dlt);
                if (!existentes.contains(dlt)) {
                    fila.put("estado", "NO_EXISTE");
                } else {
                    Map<String, Object> datos = calcularOffsetsTopico(client, dlt, true);
                    long retenidos = (Long) datos.get("totalMensajesRetenidos");
                    totalMensajes += retenidos;
                    fila.put("estado", retenidos == 0 ? "SIN_ERRORES" : "CON_MENSAJES_ERRONEOS");
                    fila.put("mensajesRetenidos", retenidos);
                    fila.put("factorReplicacion", datos.get("factorReplicacion"));
                    fila.put("politicasRetencion", datos.get("politicasRetencion"));
                    fila.put("particiones", datos.get("particiones"));
                }
                dlts.add(fila);
            }

            Map<String, Object> respuesta = new LinkedHashMap<>();
            respuesta.put("totalMensajesErroneos", totalMensajes);
            respuesta.put("dlt", dlts);
            return ResponseEntity.ok(respuesta);
        } catch (InterruptedException | ExecutionException e) {
            return manejarError(e, "Error al consultar los Dead Letter Topics");
        }
    }
}
