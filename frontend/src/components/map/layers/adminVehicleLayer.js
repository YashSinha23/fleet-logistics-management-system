import L from 'leaflet'
import { activityLabels, gpsLabels, canInterpolate, hasFix } from '../../../features/adminFleet/vehicle'
import { coords } from './markers'
import styles from './adminVehicle.module.css'

// Rotate the car inside the marker so Leaflet retains control of its placement.
const icon = L.divIcon({
  className: styles.vehicle,
  iconSize: [24, 24],
  html: `<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true">
    <rect x="4.5" y="1" width="15" height="22" rx="5" fill="currentColor" stroke="white" stroke-width="1.6"/>
    <path d="M7 7 Q12 5 17 7 L16 10 H8Z M8 16 H16 L17 18 H7Z" fill="var(--color-ink)"/>
    <path d="M7 4h3m4 0h3" stroke="white" stroke-width="1.5"/>
  </svg>`,
})

export function adminVehicleLayer(map, select) {
  const group = L.layerGroup().addTo(map)
  const vehicles = new Map()
  let frame, selected, following
  let fitted = false
  function preserveView() {
    fitted = true
  }
  map.on('dragstart zoomstart', preserveView)

  function update(drivers) {
    cancelAnimationFrame(frame)
    const visible = drivers.filter(hasFix)
    const ids = new Set(visible.map(d => d.driverId))
    for (const [id, entry] of vehicles) {
      if (!ids.has(id)) {
        group.removeLayer(entry.pin)
        vehicles.delete(id)
      }
    }
    if (!fitted && visible.length) {
      fitted = true
      map.fitBounds(visible.map(d => coords(d.position)), {
        padding: [25, 35], maxZoom: 15, animate: false,
      })
    }

    const moves = []
    const reduced = matchMedia('(prefers-reduced-motion: reduce)').matches
    for (const driver of visible) {
      const target = L.latLng(coords(driver.position))
      let entry = vehicles.get(driver.driverId)
      if (!entry) {
        const pin = L.marker(target, { icon, keyboard: false })
          .on('click', () => select(driver.driverId)).addTo(group)
        entry = { pin, driver }
        vehicles.set(driver.driverId, entry)
      }
      const { pin, driver: previous } = entry
      const element = pin.getElement()
      pin.setOpacity(!selected || selected === driver.driverId ? 1 : 0.35)
      pin.setZIndexOffset(selected === driver.driverId ? 1500 : 0)
      element.dataset.state = driver.activity
      element.dataset.gps = driver.gpsHealth
      const label = [driver.displayName, activityLabels[driver.activity], gpsLabels[driver.gpsHealth]].join(' · ')
      element.title = label
      element.setAttribute('role', 'button')
      element.setAttribute('aria-label', label)
      entry.driver = driver
      const prior = L.latLng(coords(previous.position))
      const from = pin.getLatLng()
      if (canInterpolate(previous, driver, prior.distanceTo(target))) {
        const delta = map.project(target).subtract(map.project(prior))
        const angle = Math.atan2(delta.x, -delta.y) * 180 / Math.PI
        element.firstElementChild.style.transform = 'rotate(' + angle + 'deg)'
        if (!reduced) {
          moves.push({ pin, from, target })
          continue
        }
      }
      if (!from.equals(target)) pin.setLatLng(target)
    }

    if (following && vehicles.has(selected)) {
      map.panTo(coords(vehicles.get(selected).driver.position), { animate: true, duration: 0.6 })
    }
    if (!moves.length) return
    const start = performance.now()
    function animate(now) {
      const t = Math.min(1, Math.max(0, (now - start) / 1500))
      for (const { pin, from, target } of moves) {
        pin.setLatLng([from.lat + (target.lat - from.lat) * t, from.lng + (target.lng - from.lng) * t])
      }
      if (t < 1) frame = requestAnimationFrame(animate)
    }
    frame = requestAnimationFrame(animate)
  }

  return {
    update,
    focus(id, follow) {
      const changed = id !== selected
      selected = id
      following = follow
      for (const [key, { pin }] of vehicles) {
        pin.setOpacity(!id || key === id ? 1 : 0.35)
        pin.setZIndexOffset(key === id ? 1500 : 0)
      }
      if ((changed || follow) && vehicles.has(id)) {
        map.setView(vehicles.get(id).pin.getLatLng(), Math.max(15, map.getZoom()), { animate: false })
      }
    },
    fit() {
      const points = [...vehicles.values()].map(({ pin }) => pin.getLatLng())
      if (points.length) map.fitBounds(points, { padding: [25, 35], maxZoom: 15, animate: false })
    },
    remove() {
      cancelAnimationFrame(frame)
      map.off('dragstart zoomstart', preserveView)
      group.remove()
      vehicles.clear()
    },
  }
}
