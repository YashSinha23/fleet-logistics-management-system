import { coords, marker } from './markers'

const truck = '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M2 17V6h12v11H8m6-8h4l4 5v3h-2M2 17h2m10 0h2"/><circle cx="6" cy="17" r="2"/><circle cx="18" cy="17" r="2"/></svg>'

export function driverLayer(initialTrip, positionAt) {
  const driver = marker(initialTrip.position, 'driver', truck, 'Simulated driver', 1000)
  let progress = initialTrip.progress

  // React calls the returned cleanup before the next observation or on unmount.
  function update(trip, status) {
    if (progress === trip.progress) return
    if (status === 'DELIVERED' || matchMedia('(prefers-reduced-motion: reduce)').matches) {
      progress = trip.progress
      driver.setLatLng(coords(trip.position))
      return
    }

    const from = progress
    const start = performance.now()
    let frame
    function move(time) {
      const t = Math.min(1, (time - start) / 4900)
      progress = from + (trip.progress - from) * t
      driver.setLatLng(t === 1 ? coords(trip.position) : positionAt(progress))
      if (t < 1) frame = requestAnimationFrame(move)
    }
    frame = requestAnimationFrame(move)
    return () => cancelAnimationFrame(frame)
  }

  return { driver, update }
}
