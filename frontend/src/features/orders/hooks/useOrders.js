import { useEffect, useState } from 'react'
import { createOrder, listOrders, PAGE_SIZE } from '../orderApi.js'

const sample = {
  pickup: { address: 'Midtown pickup', latitude: 40.758, longitude: -73.98 },
  delivery: { address: 'Empire State Building', latitude: 40.7484, longitude: -73.9857 },
}

export function useOrders(token) {
  const [orders, setOrders] = useState([])
  const [id, setId] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(true)
  const [page, setPage] = useState(0)
  useEffect(() => {
    const c = new AbortController()
    setBusy(true)
    listOrders(token, page, c.signal)
      .then((rows) => {
        if (c.signal.aborted) return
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
  async function create() {
    setBusy(true)
    setError('')
    try {
      const item = await createOrder(token, sample)
      setOrders((old) => [item, ...old])
      setId(item.id)
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  return {
    orders,
    id,
    selectOrder: setId,
    create,
    error,
    busy,
    firstPage: page === 0,
    hasOlder: orders.length >= PAGE_SIZE,
    newer: () => setPage(page - 1),
    older: () => setPage(page + 1),
  }
}
