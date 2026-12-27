import L from 'leaflet'
import { marker } from './markers'

export function locationLayer({ pickup, delivery }) {
  return L.featureGroup([
    marker(pickup, 'pickup', 'A', 'Pickup'),
    marker(delivery, 'delivery', 'B', 'Delivery'),
  ])
}
