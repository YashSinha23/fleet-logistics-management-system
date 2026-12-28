import { useEffect, useState } from 'react'
import { useNavigate, useParams, useSearchParams } from 'react-router'
import { cancelOrder, createOrder, listOrders, PAGE_SIZE } from '../orderApi.js'

const sample = {
  pickup: { address: 'Midtown pickup', latitude: 40.758, longitude: -73.98 },
  delivery: { address: 'Empire State Building', latitude: 40.7484, longitude: -73.9857 },
}

export function useOrders(token) {
  const [orders, setOrders] = useState([])
  const { orderId } = useParams()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const requestedPage = Number(params.get('page'))
  const page = Number.isSafeInteger(requestedPage) && requestedPage > 0 && requestedPage <= 2147483647
    ? requestedPage : 0
  const id = orderId || orders[0]?.id || ''
  const selectOrder = (value) => navigate('/orders/' + encodeURIComponent(value) + (page ? '?page=' + page : ''))
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(true)
  const [cancellation, setCancellation] = useState(null)
  useEffect(() => setCancellation(null), [id])

  async function cancel(refreshTracking) {
    setCancellation({ id, state: 'sending' })
    try {
      const cancelled = await cancelOrder(token, id)
      setOrders((rows) => rows.map((row) => (row.id === id ? cancelled : row)))
      setCancellation(null)
    } catch (err) {
      refreshTracking()
      if (err.code === 409) {
        setCancellation({ id, state: 'conflict' })
      } else {
        const message = [401, 403, 404].includes(err.code)
          ? err.message
          : 'Cancellation could not be confirmed. Check the order status and try again.'
        setCancellation({ id, state: 'failed', message })
      }
    }
  }

  const setPage = (value) => navigate(value ? '/orders?page=' + value : '/orders')
  useEffect(() => {
    const c = new AbortController()
    setBusy(true)
    listOrders(token, page, c.signal)
      .then((rows) => {
        if (c.signal.aborted) return
        setOrders(rows)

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
  async function create() {
    setBusy(true)
    setError('')
    try {
      const item = await createOrder(token, sample)
      setOrders((old) => [item, ...old])
      selectOrder(item.id)
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  return {
    orders,
    id,
    selectOrder,
    cancel,
    cancellation: cancellation?.id === id ? cancellation : null,
    create,
    error,
    busy: busy || cancellation?.state === 'sending',
    firstPage: page === 0,
    hasOlder: orders.length >= PAGE_SIZE,
    newer: () => setPage(page - 1),
    older: () => setPage(page + 1),
  }
}
