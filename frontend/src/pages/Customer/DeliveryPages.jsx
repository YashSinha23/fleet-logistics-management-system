import React from 'react'
import { Link } from 'react-router'
import { useOrders } from '../../features/orders/hooks/useOrders'
import { labels, Stops } from './Stops'
import styles from './Customer.module.css'

export function MyOrders({ token }) {
  const { orders, busy, error, firstPage, hasOlder, newer, older, orderUrl } = useOrders(token)
  return (
    <section className={styles.page}>
      <h1>My Orders</h1>
      {error ? <p role="alert">{error}</p> : busy ? <p>Loading deliveries…</p> :
        orders.length === 0 ? (
          <p>{firstPage ? 'No deliveries yet.' : 'No older deliveries.'} <Link to="/book">Book a delivery</Link></p>
        ) : orders.map(order => (
          <Link className={styles.card} key={order.id} to={orderUrl(order.id)}>
            <div className={styles.summary}>
              <strong>{labels[order.status] || order.status}</strong>
              <span>#{order.id.slice(0, 8)}</span>
            </div>
            <Stops order={order} />
            <b>{['DELIVERED', 'CANCELLED'].includes(order.status) ? 'View delivery' : 'Track delivery'} →</b>
          </Link>
        ))}
      {(!firstPage || hasOlder) && (
        <div className={styles.pager}>
          <button disabled={busy || firstPage} onClick={newer}>Newer</button>
          <button disabled={busy || !hasOlder} onClick={older}>Older</button>
        </div>
      )}
    </section>
  )
}
