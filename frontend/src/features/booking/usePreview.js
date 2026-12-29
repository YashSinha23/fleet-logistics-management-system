import { useEffect, useState } from 'react'
import api from '../../services/apiClient'

const coordinates = ({ latitude, longitude }) => ({ latitude, longitude })
export const confirmed = stop => stop?.address?.trim() && Number.isFinite(stop.latitude) &&
  Number.isFinite(stop.longitude) ? stop : null

export function sameLocation(pickup, delivery) {
  return pickup.latitude === delivery.latitude && pickup.longitude === delivery.longitude
}

export async function requestPreview(token, { pickup, delivery }, signal) {
  const route = await api('orders/locations/route-preview', token, {
    pickup: coordinates(pickup), delivery: coordinates(delivery),
  }, signal)
  const line = route?.geometry
  if (line?.type !== 'LineString' || !Array.isArray(line.coordinates) || line.coordinates.length < 2 ||
      !line.coordinates.every(p => Array.isArray(p) && Number.isFinite(p[0]) && Number.isFinite(p[1])) ||
      !Number.isFinite(route.distanceMeters) || route.distanceMeters < 0 ||
      !Number.isFinite(route.durationSeconds) || route.durationSeconds < 0) {
    throw new Error('Incomplete driving preview')
  }
  return route
}

export function usePreview(token, draft) {
  const [result, setResult] = useState(null)
  const [attempt, setAttempt] = useState(0)
  const pickup = confirmed(draft.pickup)
  const delivery = confirmed(draft.delivery)
  const same = pickup && delivery && sameLocation(pickup, delivery)

  // Every edit creates a new draft, even when swapping twice reuses both stop objects.
  const current = result?.draft === draft && result.attempt === attempt
  const acceptRoute = (next, route) => setResult({ draft: next, route, attempt })

  useEffect(() => {
    if (!pickup || !delivery || same || current) return
    const controller = new AbortController()
    const { signal } = controller
    requestPreview(token, draft, signal).then(route => {
      if (!signal.aborted) setResult({ draft, attempt, route })
    }).catch(error => {
      if (signal.aborted) return
      const message = error.code === 422 ? 'No driving route found. Try a stop closer to a road.'
        : error.code === 400 ? 'Choose two different stops within Manhattan.'
        : 'Route preview is unavailable.'
      setResult({ draft, attempt, message })
    })
    return () => controller.abort()
  }, [token, draft, pickup, delivery, same, attempt, current])

  const stops = { pickup, delivery, acceptRoute }
  if (!pickup || !delivery) return stops
  if (same) return { ...stops, message: 'Choose a different drop-off location.' }
  if (!current) return { ...stops, loading: true }
  return { ...stops, route: result.route, message: result.message, retry: () => setAttempt(n => n + 1) }
}
