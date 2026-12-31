// Local Compose maintenance only. Only existing, immutable order IDs are eligible.
// Run without arguments to audit. Apply only reviewed assignment IDs.
import { execFileSync } from 'node:child_process'

const [flag, ...requested] = process.argv.slice(2)
if (flag && (flag !== '--apply' || !requested.length)) throw Error('Expected --apply followed by assignment IDs')
const uuid = value => {
  if (!/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/.test(value)) throw Error('Invalid UUID')
  return "'" + value + "'"
}

function sql(database, statement) {
  return execFileSync('docker', ['exec', 'fleet-postgres', 'psql', '-XqAt', '-v', 'ON_ERROR_STOP=1',
    '-U', 'fleet_admin', '-d', database, '-c', statement], { encoding: 'utf8', timeout: 15000 }).trim()
}

const fleet = statement => sql('fleet_assignment_db', statement)
const orders = statement => sql('order_db', statement)
const candidates = JSON.parse(fleet(`SELECT coalesce(json_agg(t),'[]') FROM (
  SELECT a.id, a.order_id, a.driver_id, o.event_id, o.payload
  FROM assignments a JOIN drivers d ON d.id=a.driver_id
  LEFT JOIN fleet_outbox o ON o.assignment_id=a.id AND o.order_id=a.order_id
  WHERE d.simulated AND a.status='ACTIVE' AND a.pickup_accepted_at IS NULL
    AND a.assigned_at < now() - interval '1 hour'
) t`))

function review(row) {
  if (candidates.filter(item => item.id === row.id).length !== 1) return
  const id = uuid(row.id), order = uuid(row.order_id), driver = uuid(row.driver_id)
  const active = `a.id=${id} AND a.driver_id=${driver} AND a.order_id=${order}
    AND a.status='ACTIVE' AND a.pickup_accepted_at IS NULL
    AND EXISTS (SELECT FROM drivers WHERE id=a.driver_id AND simulated)`
  if (fleet(`SELECT count(*) FROM assignments a WHERE ${active}`) !== '1') return
  if (sql('tracking_db', `SELECT count(*) FROM trip_milestones WHERE assignment_id=${id} OR order_id=${order}`) !== '0') return
  const status = orders(`SELECT coalesce((SELECT status FROM orders WHERE id=${order}), 'MISSING')`)
  if (status === 'MISSING') {
    if (orders(`SELECT count(*) FROM orders WHERE assignment_id=${id}`) !== '0') return
    return ['release orphan', () => {
      if (orders(`SELECT count(*) FROM orders WHERE id=${order} OR assignment_id=${id}`) !== '0') throw Error('Order changed')
      return fleet(`
      BEGIN;
      SELECT pg_advisory_xact_lock(hashtextextended(${order},0));
      WITH released AS (
        UPDATE assignments a SET status='RELEASED', ended_at=greatest(clock_timestamp(),assigned_at)
        WHERE ${active} RETURNING driver_id
      )
      UPDATE drivers SET available=true FROM released WHERE drivers.id=released.driver_id
      RETURNING drivers.id;
      COMMIT;`)
    }]
  }
  const e = row.payload
  if (status !== 'ASSIGNED' || e?.eventType !== 'DriverAssigned' || e.schemaVersion !== 1 ||
      e.eventId !== row.event_id || e.orderId !== row.order_id || e.assignmentId !== row.id ||
      e.driverId !== row.driver_id) return
  const stops = [e.pickup.latitude, e.pickup.longitude, e.delivery.latitude, e.delivery.longitude]
  if (!stops.every(Number.isFinite)) return
  const match = `id=${order} AND status='ASSIGNED' AND assignment_id IS NULL AND driver_id IS NULL
    AND (pickup_latitude,pickup_longitude,delivery_latitude,delivery_longitude)=(${stops.join(',')})
    AND EXISTS (SELECT FROM processed_driver_assigned_events WHERE order_id=${order} AND event_id=${uuid(e.eventId)})`
  if (orders(`SELECT count(*) FROM orders WHERE ${match}`) !== '1') return
  return ['restore links', () => orders(`UPDATE orders SET assignment_id=${id},driver_id=${driver}
    WHERE ${match} RETURNING id`)]
}

const approved = new Set(requested)
for (const row of candidates) {
  const decision = review(row)
  console.log(row.id, decision?.[0] ?? 'skip')
  if (!decision || !approved.delete(row.id)) continue
  // Repeat independent checks immediately before the conditional write.
  const fresh = review(row)
  if (!fresh || fresh[0] !== decision[0]) throw Error('Evidence changed')
  const result = fresh[1]()
  if (result !== (decision[0] === 'release orphan' ? row.driver_id : row.order_id)) throw Error('Unexpected update')
  console.log('Applied', row.id)
}
if (approved.size) throw Error('Not eligible: ' + [...approved].join(', '))
