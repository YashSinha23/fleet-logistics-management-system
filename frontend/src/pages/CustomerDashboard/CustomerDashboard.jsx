import React from 'react'
import { useOrders } from '../../features/orders/hooks/useOrders'
import { useDriverCandidates } from '../../features/tracking/hooks/useDriverCandidates'
import { useTracking } from '../../features/tracking/hooks/useTracking'
import FleetMap from '../../components/map/FleetMap/FleetMap'
import Sidebar, { SidebarLink } from '../../components/layout/Sidebar/Sidebar'
import styles from './CustomerDashboard.module.css'

const labels = {
  PENDING: 'Finding a driver',
  ASSIGNED: 'Heading to pickup',
  IN_TRANSIT: 'Out for delivery',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
}
export default function CustomerDashboard({ token, logout }) {
  const { orders, id, selectOrder, create, error, busy, firstPage, hasOlder, newer, older } =
    useOrders(token)
  const { view, issue } = useTracking(token, id)
  const order = view?.order ?? orders.find((o) => o.id === id)
  const trip = view?.trip ?? null
  const searching = order?.status === 'PENDING' && !trip
  const candidates = useDriverCandidates(token, searching ? id : null)
  const done = order?.status === 'DELIVERED'
  return (
    <>
      <Sidebar>
        <div className={styles.line}>
          <small>YOUR DELIVERIES</small>
          <SidebarLink onClick={logout}>Sign out</SidebarLink>
        </div>
        {!!orders.length && (
          <select
            aria-label="Select order"
            value={id}
            onChange={(e) => selectOrder(e.target.value)}
          >
            {orders.map((o) => (
              <option key={o.id} value={o.id}>
                #{o.id.slice(0, 8)} · {o.delivery.address}
              </option>
            ))}
          </select>
        )}
        {(!firstPage || hasOlder) && (
          <div className={styles.line}>
            <SidebarLink disabled={busy || firstPage} onClick={newer}>
              Newer
            </SidebarLink>
            <SidebarLink disabled={busy || !hasOlder} onClick={older}>
              Older
            </SidebarLink>
          </div>
        )}
        {order ? (
          <>
            <h1 aria-live="polite">{labels[order.status]}</h1>
            <p>
              {trip
                ? (trip.roadMeters / 1000).toFixed(2) +
                  ' km by road · ' +
                  (done ? 'Final position' : '5 s updates')
                : {
                    PENDING: 'Waiting for an available driver.',
                    DELIVERED: 'Route history unavailable.',
                    CANCELLED: 'This trip was cancelled.',
                  }[order.status] || 'Waiting for the simulated route…'}
            </p>
            <div className={styles.stops}>
              {['pickup', 'delivery'].map((key, i) => (
                <div className={styles.stop} key={key}>
                  <b className={styles[key]}>{i ? 'B' : 'A'}</b>
                  <div>
                    <small>{key.toUpperCase()}</small>
                    <div>{order[key].address}</div>
                  </div>
                </div>
              ))}
            </div>
            {trip && (
              <p className={styles.time}>
                Last position · {new Date(trip.observedAt).toLocaleTimeString()}
              </p>
            )}
          </>
        ) : (
          <h1>{busy ? 'Loading…' : 'No deliveries here'}</h1>
        )}
        {(error || issue) && <p role="alert">{error || issue}</p>}
        {firstPage && (
          <div className={styles.sample}>
            <small>SIMULATED DELIVERY</small>
            <p>Midtown → Empire State Building</p>
            <button disabled={busy} onClick={create}>
              Create sample order
            </button>
          </div>
        )}
      </Sidebar>
      <FleetMap order={order} trip={trip} candidates={candidates} />
    </>
  )
}
