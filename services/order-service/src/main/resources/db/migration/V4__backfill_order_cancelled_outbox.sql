-- Queue cancellations committed before the cancellation publisher existed.
WITH cancelled_orders AS MATERIALIZED (
    SELECT gen_random_uuid() AS event_id, o.id AS order_id,
           to_char(o.updated_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"') AS cancelled_at
    FROM orders o
    WHERE o.status = 'CANCELLED'
      AND NOT EXISTS (
          SELECT 1 FROM order_outbox e
          WHERE e.order_id = o.id AND e.payload ->> 'eventType' = 'OrderCancelled'
      )
)
INSERT INTO order_outbox (event_id, order_id, topic, payload)
SELECT event_id, order_id, 'orders.events.v1',
       jsonb_build_object(
           'eventId', event_id,
           'eventType', 'OrderCancelled',
           'schemaVersion', 1,
           'occurredAt', cancelled_at,
           'orderId', order_id,
           'cancelledAt', cancelled_at
       )
FROM cancelled_orders;
