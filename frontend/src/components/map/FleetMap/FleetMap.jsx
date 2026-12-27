import React, { useEffect, useRef, useState } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { streets } from '../../../utils/map/streets'
import { locationLayer } from '../layers/locationLayer'
import { routeLayer } from '../layers/routeLayer'
import { driverLayer } from '../layers/driverLayer'
import styles from './FleetMap.module.css'

export default function FleetMap({ order, trip }) {
  const host = useRef(),
    mapRef = useRef(),
    vehicle = useRef(),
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

  // Geometry stays fixed for this order. GPS observations update only the vehicle.
  useEffect(() => {
    const map = mapRef.current
    if (!order) {
      map.setView([40.7527, -73.9842], 15)
      return
    }

    const group = L.layerGroup().addTo(map)
    const stops = locationLayer(order).addTo(group)
    const bounds = stops.getBounds()
    if (trip) {
      const { lines, positionAt } = routeLayer(trip)
      lines.addTo(group)
      bounds.extend(lines.getBounds())
      vehicle.current = driverLayer(trip, positionAt)
      vehicle.current.driver.addTo(group)
    }

    fit.current = () =>
      map.fitBounds(bounds, {
        paddingTopLeft: [38, 40],
        paddingBottomRight: [56, 86],
        maxZoom: 16,
        animate: false,
      })
    fit.current()
    return () => {
      vehicle.current = null
      fit.current = null
      group.remove()
    }
  }, [order?.id, Boolean(trip)])

  useEffect(() => {
    if (trip) return vehicle.current?.update(trip, order.status)
  }, [order?.id, trip?.observedAt, order?.status])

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
