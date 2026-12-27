import { useEffect, useState } from 'react'
import { getTracking } from '../trackingApi.js'

export function useTracking(token, id) {
  const [view, setView] = useState(null)
  const [issue, setIssue] = useState('')
  useEffect(() => {
    setView(null)
    setIssue('')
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

  return { view: view?.order.id === id ? view : null, issue }
}
