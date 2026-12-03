# Pedidos360 — Arquitectura Híbrida Event-Driven (Kafka + RabbitMQ)

Plataforma de microservicios Cloud Native desplegada en **AWS EC2** mediante **Docker Compose**, con arquitectura de mensajería híbrida (**RabbitMQ** para comandos transaccionales + **Apache Kafka / Kafka Streams** para streaming de eventos y analítica en tiempo real), configuración centralizada (**Spring Cloud Config Server**), descubrimiento de servicios (**Eureka**) y seguridad **OAuth 2.0 / OpenID Connect** con **Microsoft Entra ID**.

---

## 1. Arquitectura Híbrida y Seguridad

En Pedidos360, **Apache Kafka complementa a RabbitMQ sin reemplazarlo**:

- **RabbitMQ (Clúster de 2 nodos):** Gestiona flujos de mensajería punto a punto / comandos transaccionales (notificaciones por correo en `mensajeria-service`) utilizando exchanges `direct` y `topic`, confirmación manual (`ACK/NACK`), reintentos con *backoff* y colas de cartas muertas (**DLQ**).
- **Apache Kafka (3 brokers + Zookeeper por 3 brokers + 3 ZooKeeper):** Actúa como bus de eventos inmutables persistido en disco con alta disponibilidad (`RF=3`, `min.insync.replicas=2`) para desacoplar microservicios, habilitar el reprocesamiento histórico (*replay*) y ejecutar analítica en tiempo real mediante **Kafka Streams**.
- **Seguridad (OAuth 2.0 / OIDC):** El frontend autentica contra **Microsoft Entra ID** y obtiene un **JWT**, el cual es validado por el **API Gateway** y los *Resource Servers* antes de autorizar cualquier petición a los microservicios o a la API de administración de Kafka.

### Microservicios participantes en Kafka

| Microservicio | Rol en Kafka | Consumer Group / App ID | Responsabilidad |
| :--- | :--- | :--- | :--- |
| **`pago-service`** | Productor + Admin (`AdminClient`) | — | Publica eventos en `pedidos.eventos` con confirmación asíncrona (`CompletableFuture`), declara los 4 tópicos (`NewTopic`) y expone `KafkaAdminController`. |
| **`usuario-service`** | Productor + Consumidor | `auditoria-group` | Publica eventos en `auditoria.actividad` y delega el registro de auditoría desde `AuditoriaConsumer` hacia `AuditoriaService`. |
| **`producto-service`** | Consumidor | `producto-group` | Consume `pedidos.eventos` mediante `PedidoProductoConsumer` y delega a `PedidoStockService` (`@Transactional`) el descuento de stock idempotente para eventos `PAGO_APROBADO`. |
| **`mensajeria-service`** | Consumidor + Kafka Streams | `mensajeria-group`, `mensajeria-auditoria-group`, `mensajeria-streams-analitica` | Procesa notificaciones y trazas mediante *listeners* delgados (`PedidoNotificacionService`, `AuditoriaMensajeriaService`) y calcula métricas en tiempo real en ventanas de 5 minutos con *State Stores*. |

---

## 2. Casos de Uso Event-Driven

### Caso de Uso 1: Procesamiento de Pagos, Descuento de Stock y Analítica en Tiempo Real
1. El cliente realiza un pago a través del Gateway hacia **`pago-service`**.
2. `pago-service` publica un evento `PedidoEventoDTO` (`PAGO_APROBADO` o `PAGO_RECHAZADO`) en el tópico **`pedidos.eventos`** usando `KafkaProducerService` con callback `CompletableFuture.whenComplete(...)` que confirma el tópico, partición y offset asignados.
3. Tres grupos de consumidores independientes reaccionan en paralelo sin competir entre sí:
   - **`producto-group` (`producto-service`):** Filtra `PAGO_APROBADO`, verifica idempotencia por `eventoId` y descuenta el stock en MySQL dentro de una transacción (`PedidoStockService`).
   - **`mensajeria-group` (`mensajeria-service`):** Registra alertas en caso de pagos rechazados/fallidos y gestiona el envío opcional de correo vía `EmailService`.
   - **`mensajeria-streams-analitica` (Kafka Streams):** Ramifica eventos exitosos y fallidos, calcula ventas acumuladas en ventanas de 5 minutos (`ventas-ventana-5m-store`) y conteo de rechazos (`conteo-rechazados-store`) para el dashboard en vivo.

### Caso de Uso 2: Auditoría Centralizada de Actividad de Usuarios
1. Al registrarse o autenticarse un usuario en **`usuario-service`**, se emite un evento `AuditoriaEventoDTO` en el tópico **`auditoria.actividad`** con política de retención compactada y por tiempo (`compact,delete`).
2. Los grupos **`auditoria-group`** (`usuario-service`) y **`mensajeria-auditoria-group`** (`mensajeria-service`) consumen el flujo de manera independiente para trazabilidad operativa, mientras **Kafka Streams** actualiza el contador de eventos de auditoría en tiempo real.

---

## 3. Tópicos, Particiones, Replicación y Retención

El clúster cuenta con **3 brokers** (`kafka:29092`, `kafka-2:29093`, `kafka-3:29094`), **Factor de Replicación = 3** (`Isr: 1,2,3`), **`min.insync.replicas = 2`** y **3 particiones** por tópico para soportar hasta 3 instancias consumidoras en paralelo por grupo sin pérdida de datos ni interrupción del servicio ante la caída de un broker.

| Tópico | Particiones | Réplicas (RF) | `min.insync.replicas` | `retention.ms` | Equivalente | `cleanup.policy` | Uso |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| **`pedidos.eventos`** | 3 | 3 | 2 | `604800000` | 7 días | `delete` | Eventos de pagos y pedidos (`PAGO_APROBADO`, `PAGO_RECHAZADO`, etc.) |
| **`pedidos.eventos.DLT`** | 3 | 3 | 2 | `1209600000` | 14 días | `delete` | Dead Letter Topic para fallos no recuperables o reintentos agotados de `pedidos.eventos` |
| **`auditoria.actividad`** | 3 | 3 | 2 | `2592000000` | 30 días | `compact,delete` | Registro histórico y trazabilidad de acciones de usuarios |
| **`auditoria.actividad.DLT`** | 3 | 3 | 2 | `1209600000` | 14 días | `delete` | Dead Letter Topic para mensajes fallidos de `auditoria.actividad` |

### Resiliencia y Manejo de Errores (Spring Kafka)
- **Productores:** `acks=all`, `enable.idempotence=true`, `delivery.timeout.ms=120000`, `reconnect.backoff.ms=1000`, `reconnect.backoff.max.ms=10000`, `retry.backoff.ms=1000`.
- **Consumidores:** `auto.offset.reset=earliest`, `reconnect.backoff.ms=1000`, `reconnect.backoff.max.ms=10000`, `retry.backoff.ms=1000`, `default.api.timeout.ms=60000` y `ErrorHandlingDeserializer`.
- **Desacoplamiento de DTOs por Headers:** Los productores envían el identificador lógico en el header `__TypeId__` (`ADD_TYPE_INFO_HEADERS=true`) y los consumidores resuelven su clase local mediante `TYPE_MAPPINGS` (`pedidoEvento` y `auditoriaEvento`).
- **Recuperación ante fallos:** Todos los consumidores configuran `DefaultErrorHandler` con `ExponentialBackOff` (intervalo inicial `1000 ms`, multiplicador `2.0`, tope `4000 ms`) y `DeadLetterPublishingRecoverer` hacia `<topico>.DLT`, evitando que un mensaje corrupto bloquee la partición.

---

## 4. Estructura de los DTOs

### 4.1. `pedidos.eventos` — `PedidoEventoDTO` (`__TypeId__: pedidoEvento`)

```json
{
  "eventoId": "evt-9f3c2a1b-4d5e-6789-abcd-0123456789ef",
  "tipoEvento": "PAGO_APROBADO",
  "timestamp": "2026-11-27T15:00:00Z",
  "origen": "pago-service",
  "payload": {
    "pedidoId": 295885,
    "usuarioId": 12,
    "clienteEmail": "cliente@duocuc.cl",
    "montoTotal": 899990.00,
    "moneda": "CLP",
    "items": [
      {
        "productoId": 1,
        "nombre": "Notebook Gamer Lenovo LOQ",
        "cantidad": 1,
        "precioUnitario": 899990.00
      }
    ]
  }
}
```

### 4.2. `auditoria.actividad` — `AuditoriaEventoDTO` (`__TypeId__: auditoriaEvento`)

```json
{
  "auditId": "aud-4b2e1f90-7c8d-4123-9abc-9876543210fe",
  "servicio": "usuario-service",
  "accion": "USUARIO_CREADO",
  "usuarioEmail": "nuevo.usuario@duocuc.cl",
  "timestamp": "2026-11-27T15:05:00Z"
}
```

---

## 5. Despliegue con Docker Compose y `.env`

### 5.1. Variables de entorno (`.env`)
Crea un archivo `.env` en la raíz del proyecto junto a `docker-compose.yml` con las variables de tu entorno:

```env
# Base de Datos MySQL
MYSQL_ROOT_PASSWORD=tu_password_segura

# Clúster RabbitMQ
RABBITMQ_ERLANG_COOKIE=SECRET_COOKIE_RABBITMQ_CLUSTER
RABBITMQ_DEFAULT_USER=guest
RABBITMQ_DEFAULT_PASS=guest

# Clúster Apache Kafka (3 Brokers)
SPRING_KAFKA_BOOTSTRAP_SERVERS=kafka:29092,kafka-2:29093,kafka-3:29094
SPRING_KAFKA_STREAMS_REPLICATION_FACTOR=3

# Correo SMTP (usuario-service y mensajeria-service)
USUARIO_MAIL_USERNAME=tu_correo@gmail.com
USUARIO_MAIL_PASSWORD=tu_app_password
MENSAJERIA_MAIL_USERNAME=tu_correo@gmail.com
MENSAJERIA_MAIL_PASSWORD=tu_app_password
KAFKA_EMAIL_ENABLED=false
RABBITMQ_DLQ_LISTENERS_ENABLED=false
```

### 5.2. Levantar toda la plataforma

```bash
# Construir imágenes y levantar infraestructura + microservicios
docker compose --env-file .env up -d --build

# Verificar que todos los contenedores estén activos
docker ps
```

### 5.3. Accesos a consolas y herramientas visuales
- **Frontend / API Gateway:** `https://13.216.15.96/`
- **Kafka UI (inspección visual de los 3 brokers, tópicos, ISR, mensajes y lag):** `http://13.216.15.96:8080`
- **RabbitMQ Management (clúster de 2 nodos, exchanges y DLQ):** `http://13.216.15.96:15672`

---

## 6. Administración y Monitoreo por CLI (Kafka)

Los comandos siguientes se ejecutan directamente sobre el contenedor `kafka` conectado al clúster de 3 brokers (`kafka:29092,kafka-2:29093,kafka-3:29094`):

### 6.1. Listar y describir tópicos (particiones, réplicas e ISR)

```bash
# Listar todos los tópicos del clúster
docker exec -it kafka kafka-topics \
  --bootstrap-server kafka:29092,kafka-2:29093,kafka-3:29094 \
  --list

# Describir los 4 tópicos principales (verificar PartitionCount: 3, ReplicationFactor: 3 e Isr: 1,2,3)
docker exec -it kafka kafka-topics \
  --bootstrap-server kafka:29092,kafka-2:29093,kafka-3:29094 \
  --describe \
  --topic pedidos.eventos,pedidos.eventos.DLT,auditoria.actividad,auditoria.actividad.DLT

# Verificar políticas de retención, limpieza e ISR mínimo (retention.ms, cleanup.policy, min.insync.replicas)
docker exec -it kafka kafka-configs \
  --bootstrap-server kafka:29092,kafka-2:29093,kafka-3:29094 \
  --entity-type topics \
  --describe
```

### 6.2. Inspeccionar Consumer Groups, Offsets y Lag

```bash
# Listar todos los Consumer Groups activos
docker exec -it kafka kafka-consumer-groups \
  --bootstrap-server kafka:29092,kafka-2:29093,kafka-3:29094 \
  --list

# Revisar CURRENT-OFFSET, LOG-END-OFFSET y LAG por grupo
docker exec -it kafka kafka-consumer-groups --bootstrap-server kafka:29092 --describe --group mensajeria-group
docker exec -it kafka kafka-consumer-groups --bootstrap-server kafka:29092 --describe --group producto-group
docker exec -it kafka kafka-consumer-groups --bootstrap-server kafka:29092 --describe --group auditoria-group
docker exec -it kafka kafka-consumer-groups --bootstrap-server kafka:29092 --describe --group mensajeria-auditoria-group
docker exec -it kafka kafka-consumer-groups --bootstrap-server kafka:29092 --describe --group mensajeria-streams-analitica
```

### 6.3. Inspeccionar mensajes y headers en vivo (incluyendo `.DLT`)

```bash
# Leer eventos de pedidos.eventos mostrando headers (__TypeId__) y clave
docker exec -it kafka kafka-console-consumer \
  --bootstrap-server kafka:29092,kafka-2:29093,kafka-3:29094 \
  --topic pedidos.eventos \
  --from-beginning \
  --property print.key=true \
  --property print.headers=true

# Verificar mensajes en la Dead Letter Topic
docker exec -it kafka kafka-console-consumer \
  --bootstrap-server kafka:29092,kafka-2:29093,kafka-3:29094 \
  --topic pedidos.eventos.DLT \
  --from-beginning
```

### 6.4. Prueba de Alta Disponibilidad (Tolerancia a fallos con RF=3 e ISR=2)

```bash
# 1. Simular caída del broker 3
docker stop kafka-3

# 2. Verificar que las particiones siguen operando con Isr: 1,2 (cumpliendo min.insync.replicas=2)
docker exec -it kafka kafka-topics \
  --bootstrap-server kafka:29092,kafka-2:29093 \
  --describe \
  --topic pedidos.eventos

# 3. Levantar nuevamente el broker 3 y verificar la resincronización automática (Isr: 1,2,3)
docker start kafka-3
```

---

## 7. Gestión Dinámica vía API REST (`KafkaAdminController`)

El servicio **`pago-service`** expone capacidades administrativas mediante `AdminClient` de Apache Kafka bajo `/api/v1/kafka`, protegidas por autenticación **JWT (Bearer Token)** a través del API Gateway.

### 7.1. Validación de seguridad (401 vs 200)

```bash
export GATEWAY_URL="https://13.216.15.96"
export TOKEN="<TU_JWT_DE_ENTRA_ID>"

# Sin token -> debe responder 401 Unauthorized
curl -k -i "$GATEWAY_URL/api/v1/kafka/topics"

# Con token válido -> debe responder 200 OK con el listado de tópicos
curl -k -i -H "Authorization: Bearer $TOKEN" "$GATEWAY_URL/api/v1/kafka/topics"
```

### 7.2. Operaciones sobre Tópicos (Crear, Inspeccionar, Modificar y Eliminar)

```bash
# 1. Crear un tópico dinámicamente (3 particiones, RF=3)
curl -k -X POST \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/topics?nombre=demo.eventos&particiones=3&replicas=3"

# 2. Listar tópicos existentes
curl -k -X GET \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/topics"

# 3. Obtener detalle de un tópico (particiones y factor de replicación)
curl -k -X GET \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/topics/demo.eventos"

# 4. Modificar configuraciones de retención y limpieza en caliente
curl -k -X PATCH \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"retention.ms": "86400000", "cleanup.policy": "delete"}' \
  "$GATEWAY_URL/api/v1/kafka/topics/demo.eventos/configs"

# 5. Consultar configuraciones vigentes del tópico
curl -k -X GET \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/topics/demo.eventos/configs"

# 6. Aumentar número de particiones (Kafka solo permite aumentar)
curl -k -X PATCH \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/topics/demo.eventos/partitions?nuevasParticiones=4"

# 7. Eliminar el tópico de prueba
curl -k -X DELETE \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/topics/demo.eventos"
```

### 7.3. Inspección de Consumer Groups vía API

```bash
# Listar todos los Consumer Groups
curl -k -X GET \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/consumer-groups"

# Inspeccionar estado, miembros activos y offsets de un grupo
curl -k -X GET \
  -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/consumer-groups/mensajeria-group"
```

### 7.4. Métricas de Offsets, Lag, Retención y DLT (`KafkaMetricsController` y `AnaliticaController`)

```bash
# Resumen del lag y estado de todos los Consumer Groups
curl -k -X GET -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/metrics/consumer-groups/lag"

# Detalle de offsets, lag y distribución por consumidor de un grupo específico
curl -k -X GET -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/metrics/consumer-groups/producto-group/lag"

# Offsets por partición, ISR y políticas de retención vigentes de un tópico
curl -k -X GET -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/metrics/topics/pedidos.eventos/offsets"

# Estado y conteo de mensajes retenidos en los Dead Letter Topics (.DLT)
curl -k -X GET -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/v1/kafka/metrics/dlt"

# Resumen de analítica en tiempo real (Kafka Streams) y mensajes capturados en DLT (mensajeria-service)
curl -k -X GET -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/mensajeria/analitica/resumen"

curl -k -X GET -H "Authorization: Bearer $TOKEN" \
  "$GATEWAY_URL/api/mensajeria/analitica/dlt"

## 8. Decisiones de diseño y limitaciones conocidas
* **ZooKeeper único:** El entorno de laboratorio (instancia AWS EC2 con recursos acotados) ejecuta 1 nodo de ZooKeeper y 3 brokers de Kafka. Esto representa un punto único de falla en la coordinación del clúster; en un entorno productivo se recomienda un *ensemble* de 3 nodos (`ZOOKEEPER_SERVERS`) o migrar a modo KRaft. La tolerancia a fallos de los datos sí está garantizada mediante `ReplicationFactor=3` y `min.insync.replicas=2`.
* **Control de acceso al administrador de Kafka:** Las rutas `/api/v1/kafka/**` y `/api/pagos/simular/**` exigen un token JWT válido emitido por Microsoft Entra ID. Dado que el *App Registration* es de un solo *tenant* (*single-tenant*), únicamente usuarios autenticados de la organización pueden obtener tokens válidos, evitando acoplar el despliegue a roles personalizados del directorio.
* **Reaplicación de configuración de tópicos:** `KafkaAdmin` está configurado con `setModifyTopicConfigs(true)`. Al reiniciar `pago-service`, las propiedades declaradas en `KafkaConfig` (particiones, retención y política de limpieza) se reaplican sobre el clúster, por lo que cualquier ajuste realizado en caliente vía `PATCH /api/v1/kafka/topics/{nombre}/configs` es temporal hasta el siguiente reinicio del servicio.
* **Idempotencia en el consumo de eventos:** `PedidoStockService` registra cada `eventoId` procesado en la tabla `eventos_procesados` (migración Flyway `V3`). De esta forma, ante reintentos de entrega (*at-least-once*) o rebalanceos de consumidores, un mismo pedido nunca descuenta inventario dos veces.