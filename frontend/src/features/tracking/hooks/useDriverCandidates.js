import { useEffect, useState } from 'react'
import { getDriverCandidates } from '../trackingApi.js'

const EMPTY = { candidates: [], state: 'loading' }

export function useDriverCandidates(token, orderId, refreshTracking) {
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
        setSnapshot({ orderId, candidates, state: 'ready' })
      } catch (error) {
        if (signal.aborted) return
        if (error.code === 409) {
          setSnapshot({ orderId, candidates: [], state: 'closed' })
          refreshTracking()
          return
        }
        const denied = [401, 403, 404].includes(error.code)
        setSnapshot({
          orderId,
          candidates: [],
          state: denied ? 'denied' : 'error',
          message: denied ? error.message : 'Nearby drivers unavailable. Retrying…',
        })
        if (denied) return
      }
      timer = setTimeout(refresh, 2000)
    }

    refresh()
    return () => {
      controller.abort()
      clearTimeout(timer)
    }
  }, [token, orderId, refreshTracking])

  return orderId && snapshot?.orderId === orderId ? snapshot : EMPTY
}
