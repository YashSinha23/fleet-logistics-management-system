import L from 'leaflet'
import styles from './markers.module.css'

export const coords = (point) => [point.latitude, point.longitude]

export function marker(point, type, html, title, zIndexOffset = 0) {
  const icon = L.divIcon({
    className: styles.pin + ' ' + styles[type],
    iconSize: [30, 30],
    html,
  })
  return L.marker(coords(point), { icon, title, zIndexOffset }).bindTooltip(title)
}
