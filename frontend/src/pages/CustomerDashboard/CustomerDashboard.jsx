import React from 'react'
import CancelOrder from '../../features/orders/components/CancelOrder/CancelOrder'
import { searchMessage } from '../../features/tracking/searchMessage'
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
  const {
    orders,
    id,
    selectOrder,
    create,
    cancel,
    cancellation,
    error,
    busy,
    firstPage,
    hasOlder,
    newer,
    older,
  } = useOrders(token)
  const selected = orders.find((o) => o.id === id)
  const { view, issue, refresh, unavailable } = useTracking(
    token,
    selected?.status === 'CANCELLED' ? null : id,
  )
  const order = view?.order ?? selected
  const trip = view?.trip ?? null
  const searching = order?.status === 'PENDING' && !trip
  const conflict = cancellation?.state === 'conflict'
  const search = useDriverCandidates(
    token,
    searching && !conflict && !unavailable ? id : null,
    refresh,
  )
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
            disabled={cancellation?.state === 'sending'}
            value={id}
            onChange={(e) => selectOrder(e.target.value)}
          >
            {!selected && <option value={id}>{unavailable ? 'Order unavailable' : 'Selected delivery'}</option>}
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
            <h1 aria-live="polite">
              {unavailable ? 'Tracking unavailable' : labels[order.status]}
            </h1>
            {!unavailable && (
              <p role={searching ? 'status' : undefined}>
                {trip
                  ? (trip.roadMeters / 1000).toFixed(2) +
                    ' km by road · ' +
                    (done ? 'Final position' : '5 s updates')
                  : {
                      PENDING: conflict
                        ? 'This order can no longer be cancelled. Updating status…'
                        : searchMessage(search),
                      DELIVERED: 'Route history unavailable.',
                      CANCELLED: 'This trip was cancelled.',
                    }[order.status] || 'Waiting for the simulated route…'}
              </p>
            )}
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
            {searching && !conflict && !unavailable && search.state !== 'denied' && (
              <CancelOrder
                key={id}
                onCancel={() => cancel(refresh)}
                cancellation={cancellation}
                disabled={busy}
              />
            )}
            {trip && (
              <p className={styles.time}>
                Last position · {new Date(trip.observedAt).toLocaleTimeString()}
              </p>
            )}
          </>
        ) : (
          <h1>{unavailable ? 'Tracking unavailable' : busy || id ? 'Loading…' : 'No deliveries here'}</h1>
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
      <FleetMap order={order} trip={trip} candidates={search.candidates} />
    </>
  )
}
