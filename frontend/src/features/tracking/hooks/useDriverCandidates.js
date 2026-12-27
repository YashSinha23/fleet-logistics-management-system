import { useEffect, useState } from 'react'
import { getDriverCandidates } from '../trackingApi.js'

const EMPTY = []

export function useDriverCandidates(token, orderId) {
  const [snapshot, setSnapshot] = useState(null)

  useEffect(() => {
    setSnapshot(null)
    if (!orderId) return
    const controller = new AbortController()
    const { signal } = controller
    let timer

    async function refresh() {
      try {
        const { candidates } = await getDriverCandidates(token, orderId, signal)
        if (signal.aborted) return
        setSnapshot({ orderId, candidates })
      } catch (error) {
        if (signal.aborted) return
        setSnapshot(null)
        // A claim can close discovery before the next tracking poll sees ASSIGNED.
        if ([401, 403, 404, 409].includes(error.code)) return
      }
      timer = setTimeout(refresh, 2000)
    }

    refresh()
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [token, orderId])

  return orderId && snapshot?.orderId === orderId ? snapshot.candidates : EMPTY
}
