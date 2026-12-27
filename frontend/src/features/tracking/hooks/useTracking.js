import { useEffect, useReducer, useState } from 'react'
import { getTracking } from '../trackingApi.js'

export function useTracking(token, id) {
  const [revision, refresh] = useReducer((n) => n + 1, 0)
  const [view, setView] = useState(null)
  const [issue, setIssue] = useState('')
  const [unavailable, setUnavailable] = useState(false)

  useEffect(() => {
    setView(null)
    setIssue('')
    setUnavailable(false)
  }, [id, token])

  useEffect(() => {
    if (!id) return
    const c = new AbortController()
    let timer
    async function poll() {
      const start = Date.now()
      try {
        const data = await getTracking(token, id, c.signal)
        if (c.signal.aborted) return
        setView(data)
        setIssue('')
        if (['DELIVERED', 'CANCELLED'].includes(data.order.status)) return
      } catch (e) {
        if (c.signal.aborted) return
        if ([401, 403, 404].includes(e.code)) {
          setView(null)
          setUnavailable(true)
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
  }, [id, token, revision])

  return { view: view?.order.id === id ? view : null, issue, refresh, unavailable }
}
