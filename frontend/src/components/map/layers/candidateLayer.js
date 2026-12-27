import L from 'leaflet'
import { coords } from './markers'
import styles from './markers.module.css'

const car = L.divIcon({
  className: styles.candidate,
  iconSize: [22, 22],
  html: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" aria-hidden="true"><path d="M3 11l3-6h12l3 6v7H3zM3 11h18M5 18v3m14-3v3M6 14h3m6 0h3"/></svg>',
})

export function candidateLayer(map) {
  const cars = new Map()
  const group = L.layerGroup().addTo(map)
  let frame

  function update(candidates) {
    cancelAnimationFrame(frame)
    const current = new Set(candidates.map((point) => point.markerId))
    for (const [id, vehicle] of cars) {
      if (!current.has(id)) {
        group.removeLayer(vehicle)
        cars.delete(id)
      }
    }

    const moves = []
    const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches
    for (const point of candidates) {
      const target = L.latLng(coords(point))
      const vehicle = cars.get(point.markerId)
      if (!vehicle) {
        const pin = L.marker(target, {
          icon: car,
          title: 'Nearby driver',
          zIndexOffset: -1000,
          keyboard: false,
          interactive: false,
        }).addTo(group)
        cars.set(point.markerId, pin)
        continue
      }
      const from = vehicle.getLatLng()
      if (from.equals(target)) continue
      // Smooth small reported moves only. Do not predict a path across a GPS gap.
      if (reduced || from.distanceTo(target) > 250) vehicle.setLatLng(target)
      else moves.push({ vehicle, from, target })
    }

    if (!moves.length) return
    const start = performance.now()
    function move(now) {
      const t = Math.min(1, (now - start) / 1500)
      for (const { vehicle, from, target } of moves) {
        vehicle.setLatLng([
          from.lat + (target.lat - from.lat) * t,
          from.lng + (target.lng - from.lng) * t,
        ])
      }
      if (t < 1) frame = requestAnimationFrame(move)
    }
    frame = requestAnimationFrame(move)
  }

  return {
    update,
    remove() {
      cancelAnimationFrame(frame)
      group.remove()
      cars.clear()
    },
  }
}
