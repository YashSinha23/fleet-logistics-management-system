import React from 'react'
import CancelOrder from '../../features/orders/components/CancelOrder/CancelOrder'
import { searchMessage } from '../../features/tracking/searchMessage'
import { useOrders } from '../../features/orders/hooks/useOrders'
import { useDriverCandidates } from '../../features/tracking/hooks/useDriverCandidates'
import { useTracking } from '../../features/tracking/hooks/useTracking'
import DeliverySheet from '../Customer/DeliverySheet'
import { SidebarLink } from '../../components/layout/Sidebar/Sidebar'
import styles from './CustomerDashboard.module.css'

import { Link } from 'react-router'
import { labels, Stops } from '../Customer/Stops'

export default function CustomerDashboard({ token }) {
  const {
    orders,
    id,
    selectOrder,
    listUrl,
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
    <DeliverySheet order={order} trip={trip} candidates={search.candidates} heading={
      <div className={styles.line}>
        <Link className={styles.back} to={listUrl}>← My Orders</Link>
        <small>TRACKING</small>
      </div>
    }>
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
            <Stops order={order} />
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
    </DeliverySheet>
  )
}
