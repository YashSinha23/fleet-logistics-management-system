import L from 'leaflet'
import { route } from '../../../utils/map/route'
import { coords } from './markers'

export function routeLayer({ toPickup, toDelivery }) {
  const first = toPickup.map(coords)
  const second = toDelivery.map(coords)
  const lines = L.featureGroup()

  for (const [points, color] of [
    [first, 'var(--color-driver)'],
    [second, 'var(--color-primary)'],
  ]) {
    L.polyline(points, { color: 'var(--color-ivory)', weight: 9 }).addTo(lines)
    L.polyline(points, { color, weight: 5 }).addTo(lines)
  }

  return { lines, positionAt: route(first, second) }
}
