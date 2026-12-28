import { useEffect, useState } from 'react'
import { getDriver, getTrip } from './adminFleetApi.js'

export function filterDrivers(drivers, query, activity, gps) {
  const text = query.trim().toLowerCase()
  return drivers.filter(d =>
    (!activity || d.activity === activity) && (!gps || d.gpsHealth === gps) &&
    [d.displayName, d.driverId].some(value => value.toLowerCase().includes(text)))
}

export function matchesAssignment(id, details, trip) {
  return Boolean(trip && details?.assignment && details.driver.driverId === id &&
    trip.driverId === id && trip.assignment.assignmentId === details.assignment.assignmentId &&
    trip.assignment.orderId === details.assignment.orderId)
}

export function useSelectedDriver(token, id, denyAccess) {
  const [state, setState] = useState(null)
  useEffect(() => {
    setState(null)
    if (!id) return
    const controller = new AbortController()
    const signal = controller.signal
    let timer
    async function refresh() {
      let details
      try {
        details = await getDriver(token, id, signal)
        if (signal.aborted) return
        setState(old => ({
          id, details, trip: matchesAssignment(id, details, old?.trip) ? old.trip : null,
        }))
        if (details.assignment) {
          const trip = await getTrip(token, id, signal)
          if (signal.aborted) return
          if (matchesAssignment(id, details, trip)) setState({ id, details, trip })
          else setState({ id, error: 'Assignment changed. Refreshing…' })
        }
      } catch (err) {
        if (signal.aborted) return
        if (err.code === 401 || err.code === 403) {
          denyAccess(err.message)
          return
        }
        if (err.code === 404) {
          setState({ id, error: 'Driver no longer available.' })
          return
        }
        setState(err.code === 409 ? { id, error: 'Assignment changed. Refreshing…' } :
          { id, details, error: 'Details unavailable. Retrying…' })
      }
      timer = setTimeout(refresh, 2000)
    }
    refresh()
    return () => {
      clearTimeout(timer)
      controller.abort()
    }
  }, [token, id, denyAccess])
  return state?.id === id ? state : null
}
