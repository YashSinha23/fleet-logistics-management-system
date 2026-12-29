import React, { useEffect, useEffectEvent, useRef, useState } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { streets } from '../../../utils/map/streets'
import { enableBookingDrag } from '../layers/bookingPin'
import { locationLayer } from '../layers/locationLayer'
import { routeLayer } from '../layers/routeLayer'
import { adminVehicleLayer } from '../layers/adminVehicleLayer'
import { candidateLayer } from '../layers/candidateLayer'
import { coords } from '../layers/markers'
import { driverLayer } from '../layers/driverLayer'
import styles from './FleetMap.module.css'

// A touch immediately after panning can finish without a synthetic click.
// Only the customer's stops and assigned vehicle opt into this gesture.
function enableMarkerTap(pin, restore) {
  const icon = pin.getElement()
  let start
  pin.on('click', restore)
  pin.on('dragstart', () => { start = null })
  icon.addEventListener('touchstart', event => {
    start = event.touches.length === 1 ? event.touches[0] : null
  }, { passive: true })
  icon.addEventListener('touchmove', event => {
    const point = event.touches[0]
    if (start && (event.touches.length !== 1 ||
        Math.hypot(start.clientX - point.clientX, start.clientY - point.clientY) >= 10)) start = null
  }, { passive: true })
  icon.addEventListener('touchend', event => {
    const end = event.changedTouches[0]
    if (start && !event.touches.length && start.identifier === end.identifier &&
        Math.hypot(start.clientX - end.clientX, start.clientY - end.clientY) < 10 &&
        icon.closest('[data-view="map"]')) {
      // With reduced motion the sheet can put a button under the finger immediately.
      // Consume the synthetic click so it cannot activate that newly exposed button.
      event.preventDefault()
      restore()
    }
    start = null
  }, { passive: false })
}

export default function FleetMap({ pins, booking, order, trip, candidates, overview = false, drivers,
  selectedId, onSelect, following, onDrag, shownTrip, fitRequest, onDeliveryMarker }) {
  const beginMove = useEffectEvent(key => pins.begin(key))
  const host = useRef(),
    mapRef = useRef(),
    vehicle = useRef(),
    fit = useRef()
  const fleet = useRef(null)
  const nearby = useRef(null)
  const searchId = order?.status === 'PENDING' && !trip ? order.id : null
  const [tileError, setTileError] = useState(false)
  useEffect(() => {
    const map = L.map(host.current, {
      minZoom: 12,
      maxZoom: 18,
      zoomControl: false,
      maxBounds: [
        [40.48, -74.3],
        [40.98, -73.65],
      ],
    }).setView([40.7527, -73.9842], 15)
    mapRef.current = map
    streets(Boolean(booking))
      .on('tileerror', () => setTileError(true))
      .addTo(map)
    L.control.zoom({ position: 'topright' }).addTo(map)
    const observer = new ResizeObserver(() => {
      map.invalidateSize({ pan: overview })
      fit.current?.()
    })
    observer.observe(host.current)
    return () => {
      fleet.current?.remove()
      fleet.current = null
      observer.disconnect()
      map.remove()
    }
  }, [])

  // Geometry stays fixed for this order. GPS observations update only the vehicle.
  useEffect(() => {
    const map = mapRef.current
    if (overview) {
      map.setMinZoom(10)
      map.setView([40.775, -73.97], 12, { animate: false })
      fleet.current ??= adminVehicleLayer(map, onSelect)
      map.on('dragstart', onDrag)
      return () => map.off('dragstart', onDrag)
    }
    // A 10 km span can exceed a narrow phone viewport at zoom 12.
    // Only change the limit on the live map, never during teardown.
    map.setMinZoom(booking ? 10 : searchId ? 11 : 12)
    if (booking && !booking.pickup && !booking.delivery) {
      map.setView([40.775, -73.97], 12, { animate: false })
      return
    }
    if (!order && !booking) {
      // A route change can unmount this map before an animated reset finishes.
      map.setView([40.7527, -73.9842], 15, { animate: false })
      return
    }

    const group = L.layerGroup().addTo(map)
    const stops = locationLayer(booking ?? order).addTo(group)
    if (onDeliveryMarker) stops.eachLayer(pin => enableMarkerTap(pin, onDeliveryMarker))
    if (booking) {
      const keys = ['pickup', 'delivery'].filter(key => booking[key])
      stops.getLayers().forEach((pin, i) => enableBookingDrag(pin, keys[i], beginMove))
    }
    const bounds = stops.getBounds()
    if (booking?.route) {
      const line = L.geoJSON(booking.route.geometry, { color: 'var(--color-ivory)', weight: 9 }).addTo(group)
      L.geoJSON(booking.route.geometry, { color: 'var(--color-primary)', weight: 5 }).addTo(group)
      bounds.extend(line.getBounds())
    }
    if (trip) {
      const { lines, positionAt } = routeLayer(trip)
      lines.addTo(group)
      bounds.extend(lines.getBounds())
      vehicle.current = driverLayer(trip, positionAt)
      vehicle.current.driver.addTo(group)
      if (onDeliveryMarker) enableMarkerTap(vehicle.current.driver, onDeliveryMarker)
    }

    fit.current = (points = []) => {
      for (const point of points) bounds.extend(point)
      map.fitBounds(bounds, {
        paddingTopLeft: [38, 40],
        paddingBottomRight: [56, 86],
        maxZoom: 16,
        animate: false,
      })
    }
    fit.current()
    return () => {
      vehicle.current = null
      fit.current = null
      group.remove()
    }
  }, [booking, order?.id, Boolean(trip), searchId, overview, onSelect, onDrag, onDeliveryMarker])

  useEffect(() => {
    fleet.current?.update(drivers ?? [])
  }, [drivers])

  useEffect(() => {
    fleet.current?.focus(selectedId, following)
    if (following) host.current.scrollIntoView({ block: 'nearest' })
  }, [selectedId, following])

  useEffect(() => {
    if (fitRequest) fleet.current?.fit()
  }, [fitRequest])

  // Route geometry is fixed for the assignment. Refreshes must not reset the camera.
  useEffect(() => {
    if (!shownTrip) return
    host.current.scrollIntoView({ block: 'nearest' })
    const map = mapRef.current
    const { lines } = routeLayer(shownTrip.route)
    lines.addLayer(locationLayer(shownTrip.stops)).addTo(map)
    map.fitBounds(lines.getBounds(), { padding: [36, 44], maxZoom: 16, animate: false })
    return () => lines.remove()
  }, [shownTrip?.assignment.assignmentId])

  useEffect(() => {
    if (trip) return vehicle.current?.update(trip, order.status)
  }, [order?.id, trip?.observedAt, order?.status])

  useEffect(() => {
    if (!searchId) return
    const map = mapRef.current
    const layer = candidateLayer(map)
    let fitted = false
    function keepView() {
      fitted = true
    }
    map.on('dragstart zoomstart', keepView)
    nearby.current = (points) => {
      layer.update(points)
      if (!fitted && points.length) {
        fitted = true
        fit.current?.(points.map(coords))
      }
    }
    return () => {
      map.off('dragstart zoomstart', keepView)
      nearby.current = null
      layer.remove()
    }
  }, [searchId])

  useEffect(() => {
    nearby.current?.(candidates ?? [])
  }, [searchId, candidates])

  return (
    <section className={styles.map} data-moving={pins?.moving || undefined}>
      {pins?.notice && <div role="status" className={styles.pinNotice}>{pins.notice}</div>}
      <div ref={host} className={styles.canvas} aria-label={overview ? 'Manhattan fleet map' : 'Manhattan delivery route'} />
      {!overview && !booking && <div className={styles.key}>
        <span>● Driver</span>
        <span>A · Pickup</span>
        <span>B · Delivery</span>
      </div>}
      {tileError && (
        <div className={styles.tileError}>Street tiles unavailable · Check local OSRM</div>
      )}
    </section>
  )
}
