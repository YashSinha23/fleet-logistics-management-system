import { useEffect, useState } from 'react'
import { getFleet } from './adminFleetApi.js'

export function useAdminFleet(token) {
  const [snapshot, setSnapshot] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    let timer

    async function refresh() {
      try {
        const next = await getFleet(token, signal)
        if (signal.aborted) return
        setSnapshot(next)
        setError('')
      } catch (err) {
        if (signal.aborted) return
        if (err.code === 401 || err.code === 403) {
          setSnapshot(null)
          setError(err.message)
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
  }, [token])

  return { snapshot, error }
}
