import { useEffect, useRef, useState } from 'react'
import api from '../../services/apiClient'
import { confirmed, requestPreview, sameLocation } from './usePreview'

// Keep the last confirmed draft untouched until both the address and the route are usable.
export function usePinMove(token, draft, commit, acceptRoute, disabled) {
  const pending = useRef(null)
  const [moving, setMoving] = useState(false)
  const [notice, setNotice] = useState('')

  useEffect(() => { setNotice('') }, [draft])
  useEffect(() => () => pending.current?.abort(), [])
  useEffect(() => {
    if (!notice || moving) return
    const timer = setTimeout(() => setNotice(''), 4500)
    return () => clearTimeout(timer)
  }, [notice, moving])

  function begin(key) {
    if (disabled || pending.current) return null
    const controller = new AbortController()
    const { signal } = controller
    pending.current = controller
    setMoving(true)
    setNotice(key === 'pickup' ? 'Moving pickup…' : 'Moving drop-off…')

    return async point => {
      let routing = false
      try {
        if (!point || signal.aborted) return false
        setNotice('Finding the address…')
        const query = new URLSearchParams({ latitude: point.lat, longitude: point.lng })
        const stop = await api('orders/locations/reverse?' + query, token, null, signal)
        if (signal.aborted) return false
        if (!confirmed(stop)) throw new Error('Incomplete address')
        const next = { ...draft, [key]: stop }
        const { pickup, delivery } = next
        let route
        if (confirmed(pickup) && confirmed(delivery)) {
          if (sameLocation(pickup, delivery)) {
            setNotice('Choose a different stop. Pin restored.')
            return false
          }
          routing = true
          setNotice('Checking the route…')
          route = await requestPreview(token, next, signal)
          if (signal.aborted) return false
        }
        if (!commit(next)) {
          setNotice('')
          return false
        }
        if (route) acceptRoute(next, route)
        setNotice('')
        return true
      } catch (err) {
        if (signal.aborted) return false
        const reason = err.code === 400 ? 'Select a location in Manhattan.'
          : err.code === 404 ? 'No address found here.'
          : err.code === 429 ? 'Wait a moment before moving another pin.'
          : err.code === 422 ? 'Try a location closer to a road.'
          : routing ? 'Route unavailable.' : 'Address lookup unavailable.'
        setNotice(reason + ' Pin restored.')
        return false
      } finally {
        if (!signal.aborted) {
          pending.current = null
          setMoving(false)
          if (!point) setNotice('')
        }
      }
    }
  }

  return { begin, moving, notice }
}
