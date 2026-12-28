import React, { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import DeliverySheet from './DeliverySheet'
import { createOrder } from '../../features/orders/orderApi'
import { useOrders } from '../../features/orders/hooks/useOrders'
import { labels, Stops } from './Stops'
import styles from './Customer.module.css'

const sample = {
  pickup: { address: 'Midtown pickup', latitude: 40.758, longitude: -73.98 },
  delivery: { address: 'Empire State Building', latitude: 40.7484, longitude: -73.9857 },
}

export function BookDelivery({ token }) {
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const active = useRef(true)
  useEffect(() => () => { active.current = false }, [])

  async function create() {
    setBusy(true)
    setError('')
    try {
      const item = await createOrder(token, sample)
      if (active.current) navigate('/orders/' + encodeURIComponent(item.id))
    } catch (err) {
      if (active.current) {
        setError(err.code === 409 ? 'Check your profile before booking a delivery.' : err.message)
        setBusy(false)
      }
    }
  }

  return (
    <DeliverySheet order={sample} heading={
      <><small>MANHATTAN · NEW YORK</small><h1>Book a delivery</h1></>
    }>
      <p>Try a simulated delivery.</p>
      <Stops order={sample} />
      {error && <p role="alert">{error}</p>}
      <button disabled={busy} onClick={create}>{busy ? 'Creating order…' : 'Create sample order'}</button>
    </DeliverySheet>
  )
}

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
