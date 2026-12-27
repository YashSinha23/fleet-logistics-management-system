import React, { useEffect, useState } from 'react'
import api from '../../services/apiClient'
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
const sample = {
  pickup: { address: 'Midtown pickup', latitude: 40.758, longitude: -73.98 },
  delivery: { address: 'Empire State Building', latitude: 40.7484, longitude: -73.9857 },
}

export default function CustomerDashboard({ token, logout }) {
  const [orders, setOrders] = useState([])
  const [id, setId] = useState('')
  const [view, setView] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(true)
  const [page, setPage] = useState(0)
  const [issue, setIssue] = useState('')
  useEffect(() => {
    const c = new AbortController()
    setBusy(true)
    api('orders?size=20&page=' + page, token, null, c.signal)
      .then((rows) => {
        setOrders(rows)
        setId(rows[0]?.id || '')
        setError('')
      })
      .catch((e) => {
        if (!c.signal.aborted) setError(e.message)
      })
      .finally(() => {
        if (!c.signal.aborted) setBusy(false)
      })
    return () => c.abort()
  }, [token, page])
  useEffect(() => {
    setView(null)
    setIssue('')
    if (!id) return
    const c = new AbortController()
    let timer
    async function poll() {
      const start = Date.now()
      try {
        const data = await api('tracking/' + id, token, null, c.signal)
        if (c.signal.aborted) return
        setView(data)
        setIssue('')
        if (['DELIVERED', 'CANCELLED'].includes(data.order.status)) return
      } catch (e) {
        if (c.signal.aborted) return
        if ([401, 403, 404].includes(e.code)) {
          setView(null)
          setIssue(e.message)
          return
        }
        setIssue('Updates paused. Retrying…')
      }
      timer = setTimeout(poll, Math.max(1000, 5000 - (Date.now() - start)))
    }
    poll()
    return () => {
      c.abort()
      clearTimeout(timer)
    }
  }, [id, token])
  async function create() {
    setBusy(true)
    setError('')
    try {
      const item = await api('orders', token, sample)
      setOrders((old) => [item, ...old])
      setId(item.id)
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }
  const order = view?.order.id === id ? view.order : orders.find((o) => o.id === id)
  const trip = view?.order.id === id ? view.trip : null
  const done = order?.status === 'DELIVERED'
  return (
    <>
      <Sidebar>
        <div className={styles.line}>
          <small>YOUR DELIVERIES</small>
          <SidebarLink onClick={logout}>Sign out</SidebarLink>
        </div>
        {!!orders.length && (
          <select aria-label="Select order" value={id} onChange={(e) => setId(e.target.value)}>
            {orders.map((o) => (
              <option key={o.id} value={o.id}>
                #{o.id.slice(0, 8)} · {o.delivery.address}
              </option>
            ))}
          </select>
        )}
        {(page > 0 || orders.length >= 20) && (
          <div className={styles.line}>
            <SidebarLink disabled={busy || !page} onClick={() => setPage(page - 1)}>
              Newer
            </SidebarLink>
            <SidebarLink disabled={busy || orders.length < 20} onClick={() => setPage(page + 1)}>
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
        {!page && (
          <div className={styles.sample}>
            <small>SIMULATED DELIVERY</small>
            <p>Midtown → Empire State Building</p>
            <button disabled={busy} onClick={create}>
              Create sample order
            </button>
          </div>
        )}
      </Sidebar>
      <FleetMap order={order} trip={trip} />
    </>
  )
}
