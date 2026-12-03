import React, { useState } from 'react';
import api from '../services/api';

export default function Simulador() {
  const [email, setEmail] = useState('offgdev@gmail.com');
  const [nombreNuevaCola, setNombreNuevaCola] = useState('');
  const [nombreExchange, setNombreExchange] = useState('');
  const [tipoExchange, setTipoExchange] = useState('direct');
  const [routingKey, setRoutingKey] = useState('');
  const [logs, setLogs] = useState([]);

  const agregarLog = (badge, mensaje) => {
    const logEntrada = `[${new Date().toLocaleTimeString()}] [${badge}] ${mensaje}`;
    setLogs(prev => [logEntrada, ...prev]);
  };

  // 1. Simulación de Eventos EDA (RabbitMQ + Kafka)
  const disparar = async (tipo) => {
    try {
      const data = await api.post('/api/pagos/simular/evento', { tipo, email });
      const badge = data.estado === 'OK' ? '✅ OK' : '⚠️ DLQ';
      agregarLog(badge, data.mensaje || 'Evento procesado');
    } catch (err) {
      agregarLog('❌ ERROR', err.message);
    }
  };

  // 2. Crear Cola Dinámica (AmqpAdmin + DTO Validation)
  const crearColaDinamica = async () => {
    try {
      const data = await api.post('/api/v1/queues', {
        nombreCola: nombreNuevaCola,
        durable: true
      });
      agregarLog('🔨 AMQP COLA', data.mensaje);
    } catch (err) {
      if (err.message.includes('400')) {
        agregarLog('🛑 VALIDACIÓN 400', 'El nombre de la cola no puede estar vacío (@NotBlank)');
      } else {
        agregarLog('❌ ERROR', err.message);
      }
    }
  };

  // 3. Eliminar Cola Dinámica
  const eliminarColaDinamica = async () => {
    if (!nombreNuevaCola) {
      agregarLog('🛑 WARN', 'Escribe el nombre de la cola a eliminar');
      return;
    }
    try {
      const data = await api.delete(`/api/v1/queues/${nombreNuevaCola}`);
      agregarLog('🗑️ AMQP COLA', data.mensaje);
    } catch (err) {
      agregarLog('❌ FAIL', err.message);
    }
  };

  // 4. Crear Exchange Dinámico (direct / topic)
  const crearExchangeDinamico = async () => {
    try {
      const data = await api.post('/api/v1/exchanges', {
        nombreExchange,
        tipo: tipoExchange,
        durable: true
      });
      agregarLog('🔀 AMQP EXCHANGE', data.mensaje);
    } catch (err) {
      if (err.message.includes('400')) {
        agregarLog('🛑 VALIDACIÓN 400', 'El nombre del exchange es obligatorio y válido');
      } else {
        agregarLog('❌ ERROR', err.message);
      }
    }
  };

  // 5. Eliminar Exchange Dinámico
  const eliminarExchangeDinamico = async () => {
    if (!nombreExchange) {
      agregarLog('🛑 WARN', 'Escribe el nombre del exchange a eliminar');
      return;
    }
    try {
      const data = await api.delete(`/api/v1/exchanges/${nombreExchange}`);
      agregarLog('🗑️ AMQP EXCHANGE', data.mensaje);
    } catch (err) {
      agregarLog('❌ FAIL', err.message);
    }
  };

  // 6. Crear Binding (Cola + Exchange + Routing Key)
  const crearBindingDinamico = async () => {
    if (!nombreExchange || !nombreNuevaCola) {
      agregarLog('🛑 WARN', 'Completa el nombre de la cola y del exchange para enlazar');
      return;
    }
    try {
      const data = await api.post('/api/v1/bindings', {
        nombreCola: nombreNuevaCola,
        nombreExchange,
        routingKey
      });
      agregarLog('🔗 AMQP BINDING', data.mensaje);
    } catch (err) {
      agregarLog('❌ ERROR', err.message);
    }
  };

  // 7. Inyección de Poison Pill hacia Kafka Dead Letter Topic (.DLT)
  const dispararDltKafka = async (topico) => {
    try {
      const data = await api.post('/api/pagos/simular/dlt', { topico });
      agregarLog('💀 KAFKA DLT', data.mensaje || `Payload corrupto desviado a ${topico}.DLT`);
    } catch (err) {
      agregarLog('❌ ERROR DLT', err.message);
    }
  };

  return (
    <div style={{ maxWidth: '850px', margin: '40px auto', padding: '30px', fontFamily: 'system-ui, sans-serif', backgroundColor: '#1e1e2e', color: '#cdd6f4', borderRadius: '12px', boxShadow: '0 8px 24px rgba(0,0,0,0.3)' }}>
      <h2 style={{ margin: '0 0 10px 0', color: '#89b4fa' }}>
        ⚡ Panel de Control RabbitMQ & Kafka EDA
      </h2>
      <p style={{ color: '#a6adc8', fontSize: '14px' }}>Demostración asíncrona de eventos (RabbitMQ + Kafka) y administración completa del clúster (AmqpAdmin).</p>
      
      {/* SECCIÓN 1: GESTIÓN DINÁMICA DE COLAS, EXCHANGES Y BINDINGS */}
      <div style={{ backgroundColor: '#181825', padding: '20px', borderRadius: '8px', marginBottom: '25px', border: '1px solid #45475a' }}>
        <h3 style={{ margin: '0 0 12px 0', color: '#cba6f7', fontSize: '16px' }}>
          🛠️ Gestor Dinámico RabbitMQ (Colas, Exchanges & Bindings)
        </h3>
        <p style={{ fontSize: '12px', color: '#a6adc8', marginBottom: '12px' }}>
          Permite crear/eliminar colas y exchanges (direct/topic) en el clúster en caliente y enlazarlos mediante bindings.
        </p>

        {/* Fila 1: Colas */}
        <div style={{ display: 'flex', gap: '10px' }}>
          <input 
            type="text" 
            placeholder="Cola (ej: cola-evaluacion-duoc)" 
            value={nombreNuevaCola} 
            onChange={(e) => setNombreNuevaCola(e.target.value)} 
            style={{ flex: 1, padding: '10px', borderRadius: '6px', border: '1px solid #45475a', backgroundColor: '#313244', color: '#fff' }}
          />
          <button 
            onClick={crearColaDinamica} 
            style={{ padding: '10px 16px', backgroundColor: '#cba6f7', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '6px', cursor: 'pointer' }}>
            ➕ Crear Cola
          </button>
          <button 
            onClick={eliminarColaDinamica} 
            style={{ padding: '10px 16px', backgroundColor: '#f38ba8', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '6px', cursor: 'pointer' }}>
            🗑️ Eliminar Cola
          </button>
        </div>

        {/* Fila 2: Exchanges */}
        <div style={{ display: 'flex', gap: '10px', marginTop: '10px' }}>
          <input 
            type="text" 
            placeholder="Exchange (ej: exchange-evaluacion)" 
            value={nombreExchange} 
            onChange={(e) => setNombreExchange(e.target.value)} 
            style={{ flex: 1, padding: '10px', borderRadius: '6px', border: '1px solid #45475a', backgroundColor: '#313244', color: '#fff' }}
          />
          <select
            value={tipoExchange}
            onChange={(e) => setTipoExchange(e.target.value)}
            style={{ padding: '10px', borderRadius: '6px', border: '1px solid #45475a', backgroundColor: '#313244', color: '#fff' }}
          >
            <option value="direct">direct</option>
            <option value="topic">topic</option>
          </select>
          <button 
            onClick={crearExchangeDinamico} 
            style={{ padding: '10px 14px', backgroundColor: '#89b4fa', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '6px', cursor: 'pointer' }}>
            ➕ Crear Exchange
          </button>
          <button 
            onClick={eliminarExchangeDinamico} 
            style={{ padding: '10px 14px', backgroundColor: '#f38ba8', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '6px', cursor: 'pointer' }}>
            🗑️ Eliminar Exchange
          </button>
        </div>

        {/* Fila 3: Binding */}
        <div style={{ display: 'flex', gap: '10px', marginTop: '10px' }}>
          <input 
            type="text" 
            placeholder="Routing Key (ej: orden.creada o orden.*)" 
            value={routingKey} 
            onChange={(e) => setRoutingKey(e.target.value)} 
            style={{ flex: 1, padding: '10px', borderRadius: '6px', border: '1px solid #45475a', backgroundColor: '#313244', color: '#fff' }}
          />
          <button 
            onClick={crearBindingDinamico} 
            style={{ padding: '10px 16px', backgroundColor: '#a6e3a1', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '6px', cursor: 'pointer' }}>
            🔗 Enlazar Cola + Exchange (Binding)
          </button>
        </div>
      </div>

      {/* SECCIÓN 2: SIMULADOR DE EVENTOS (8 COLAS + KAFKA) */}
      <div style={{ margin: '20px 0' }}>
        <label style={{ display: 'block', marginBottom: '8px', fontSize: '14px', fontWeight: 'bold' }}>Correo de Destino para Notificaciones:</label>
        <input 
          type="email" 
          value={email} 
          onChange={(e) => setEmail(e.target.value)} 
          style={{ width: '100%', padding: '12px', borderRadius: '6px', border: '1px solid #45475a', backgroundColor: '#313244', color: '#fff', fontSize: '15px' }}
        />
      </div>

      <h3 style={{ fontSize: '15px', color: '#a6e3a1', borderBottom: '1px solid #45475a', paddingBottom: '6px', marginTop: '25px' }}>
        🟢 Colas Principales & Tópicos Kafka (Eventos Exitosos):
      </h3>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px', margin: '15px 0' }}>
        <button onClick={() => disparar('PAGO_APROBADO')} style={{ padding: '12px', backgroundColor: '#a6e3a1', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          🛒 Pago Aprobado (pagos.queue + pedidos.eventos)
        </button>
        <button onClick={() => disparar('USUARIO_CREADO')} style={{ padding: '12px', backgroundColor: '#89b4fa', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          👤 Usuario Creado (usuarios.queue + auditoria.actividad)
        </button>
        <button onClick={() => disparar('PEDIDO_DESPACHADO')} style={{ padding: '12px', backgroundColor: '#94e2d5', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          📦 Pedido Despachado (pedidos.queue + pedidos.eventos)
        </button>
        <button onClick={() => disparar('STOCK_ACTUALIZADO')} style={{ padding: '12px', backgroundColor: '#f9e2af', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          🏷️ Stock Actualizado (productos.queue + auditoria.actividad)
        </button>
      </div>

      <h3 style={{ fontSize: '15px', color: '#f38ba8', borderBottom: '1px solid #45475a', paddingBottom: '6px', marginTop: '25px' }}>
        🔴 Dead Letter Queues & Tópicos Kafka (Alertas de Fallo):
      </h3>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px', margin: '15px 0' }}>
        <button onClick={() => disparar('PAGO_RECHAZADO')} style={{ padding: '12px', backgroundColor: '#f38ba8', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          ⚠️ Pago Rechazado (pagos.dlq + pedidos.eventos)
        </button>
        <button onClick={() => disparar('USUARIO_ERROR')} style={{ padding: '12px', backgroundColor: '#fab387', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          ⚠️ Error Usuario (usuarios.dlq + auditoria.actividad)
        </button>
        <button onClick={() => disparar('PEDIDO_ERROR')} style={{ padding: '12px', backgroundColor: '#f5e0dc', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          ⚠️ Error Pedido (pedidos.dlq + pedidos.eventos)
        </button>
        <button onClick={() => disparar('STOCK_AGOTADO')} style={{ padding: '12px', backgroundColor: '#eba0ac', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}>
          🚨 Stock Agotado (productos.dlq + auditoria.actividad)
        </button>
      </div>

      <h3 style={{ fontSize: '15px', color: '#f38ba8', borderBottom: '1px solid #45475a', paddingBottom: '6px', marginTop: '25px' }}>
        💀 Kafka Dead Letter Topics (Inyección Poison Pill ➔ .DLT):
      </h3>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px', margin: '15px 0' }}>
        <button
          onClick={() => dispararDltKafka('pedidos.eventos')}
          style={{ padding: '12px', backgroundColor: '#f38ba8', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}
        >
          💀 Poison Pill Pedidos (pedidos.eventos ➔ .DLT)
        </button>
        <button
          onClick={() => dispararDltKafka('auditoria.actividad')}
          style={{ padding: '12px', backgroundColor: '#fab387', color: '#11111b', fontWeight: 'bold', border: 'none', borderRadius: '8px', cursor: 'pointer', fontSize: '13px' }}
        >
          💀 Poison Pill Auditoría (auditoria.actividad ➔ .DLT)
        </button>
      </div>

      <h3 style={{ fontSize: '15px', borderBottom: '1px solid #45475a', paddingBottom: '6px', marginTop: '30px', color: '#cdd6f4' }}>
        📋 Console Log de Salida:
      </h3>
      <div style={{ backgroundColor: '#11111b', padding: '15px', borderRadius: '8px', height: '180px', overflowY: 'auto', fontFamily: 'monospace', fontSize: '13px', color: '#a6e3a1' }}>
        {logs.length === 0 ? <span style={{ color: '#585b70' }}>Realiza una acción para ver los eventos o la administración de colas...</span> : logs.map((log, index) => (
          <div key={index} style={{ marginBottom: '6px' }}>{log}</div>
        ))}
      </div>
    </div>
  );
}