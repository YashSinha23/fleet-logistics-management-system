import { useCallback, useEffect, useRef, useState } from 'react'
import { getFleet } from './adminFleetApi.js'

export function useAdminFleet(token) {
  const [snapshot, setSnapshot] = useState(null)
  const [error, setError] = useState('')

  const polling = useRef(null)
  const denyAccess = useCallback(message => {
    polling.current?.abort()
    setSnapshot(null)
    setError(message)
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    polling.current = controller
    const { signal } = controller
    let timer

    async function refresh() {
      if (signal.aborted) return
      try {
        const next = await getFleet(token, signal)
        if (signal.aborted) return
        setSnapshot(next)
        setError('')
      } catch (err) {
        if (signal.aborted) return
        if (err.code === 401 || err.code === 403) {
          denyAccess(err.message)
          return
        }
        setError('Fleet update unavailable. Retrying…')
      }
      timer = setTimeout(refresh, 2000)
    }

    refresh()
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [token, denyAccess])

  return { snapshot, error, denyAccess }
}
