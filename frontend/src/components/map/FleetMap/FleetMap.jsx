import React, { useEffect, useRef, useState } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { streets } from '../../../utils/map/streets'
import { route } from '../../../utils/map/route'
import styles from './FleetMap.module.css'

const coords = (p) => [p.latitude, p.longitude]
const icon = (type, text) =>
  L.divIcon({
    className: styles.pin + ' ' + styles[type],
    iconSize: [30, 30],
    html: text,
  })

export default function FleetMap({ order, trip }) {
  const host = useRef(),
    mapRef = useRef(),
    line = useRef(),
    fit = useRef()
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
    streets()
      .on('tileerror', () => setTileError(true))
      .addTo(map)
    L.control.zoom({ position: 'topright' }).addTo(map)
    const observer = new ResizeObserver(() => {
      map.invalidateSize({ pan: false })
      fit.current?.()
    })
    observer.observe(host.current)
    return () => {
      observer.disconnect()
      map.remove()
    }
  }, [])

  useEffect(() => {
    const map = mapRef.current,
      group = L.layerGroup().addTo(map)
    line.current = null
    if (order) {
      const a = coords(order.pickup),
        b = coords(order.delivery)
      const bounds = L.latLngBounds([a, b])
      for (const [p, type, text, title] of [
        [a, 'pickup', 'A', 'Pickup'],
        [b, 'delivery', 'B', 'Delivery'],
      ]) {
        L.marker(p, { icon: icon(type, text), title })
          .bindTooltip(title)
          .addTo(group)
      }
      if (trip) {
        const first = trip.toPickup.map(coords),
          second = trip.toDelivery.map(coords)
        for (const [path, color] of [
          [first, '#976221'],
          [second, '#007967'],
        ]) {
          L.polyline(path, { color: 'white', weight: 9 }).addTo(group)
          L.polyline(path, { color, weight: 5 }).addTo(group)
          bounds.extend(L.latLngBounds(path))
        }
        const driver = L.marker(coords(trip.position), {
          icon: icon(
            'driver',
            '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M2 17V6h12v11H8m6-8h4l4 5v3h-2M2 17h2m10 0h2"/><circle cx="6" cy="17" r="2"/><circle cx="18" cy="17" r="2"/></svg>',
          ),
          title: 'Simulated driver',
          zIndexOffset: 1000,
        })
          .bindTooltip('Simulated driver')
          .addTo(group)
        line.current = { driver, at: route(first, second), progress: trip.progress }
      }
      fit.current = () =>
        map.fitBounds(bounds, {
          paddingTopLeft: [38, 40],
          paddingBottomRight: [56, 86],
          maxZoom: 16,
          animate: false,
        })
      fit.current()
    } else map.setView([40.7527, -73.9842], 15)
    return () => {
      fit.current = null
      group.remove()
    }
  }, [order?.id, Boolean(trip)])

  useEffect(() => {
    const path = line.current
    if (!path || !trip) return
    const from = path.progress,
      start = performance.now()
    const duration =
      matchMedia('(prefers-reduced-motion: reduce)').matches || order.status === 'DELIVERED'
        ? 0
        : 4900
    let frame
    function move(time) {
      const t = duration ? Math.min(1, (time - start) / duration) : 1
      path.progress = from + (trip.progress - from) * t
      path.driver.setLatLng(t === 1 ? coords(trip.position) : path.at(path.progress))
      if (t < 1) frame = requestAnimationFrame(move)
    }
    if (from !== trip.progress) frame = requestAnimationFrame(move)
    return () => cancelAnimationFrame(frame)
  }, [trip?.observedAt, order?.status])

  return (
    <section className={styles.map}>
      <div ref={host} className={styles.canvas} aria-label="Manhattan delivery route" />
      <div className={styles.key}>
        <span>● Driver</span>
        <span>A · Pickup</span>
        <span>B · Delivery</span>
      </div>
      {tileError && (
        <div className={styles.tileError}>Street tiles unavailable · Check local OSRM</div>
      )}
    </section>
  )
}
