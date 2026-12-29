import L from 'leaflet'
import { marker } from './markers'

export function locationLayer({ pickup, delivery }) {
  return L.featureGroup([
    pickup && marker(pickup, 'pickup', 'A', 'Pickup'),
    delivery && marker(delivery, 'delivery', 'B', 'Delivery'),
  ].filter(Boolean))
}
