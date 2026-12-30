export const stops = {
  pickup: { address: 'Midtown pickup', latitude: 40.758, longitude: -73.98 },
  delivery: { address: 'Empire State Building', latitude: 40.7484, longitude: -73.9857 },
}

export function previewFor({ pickup, delivery }) {
  return {
    distanceMeters: 1467.9, durationSeconds: 183.7,
    geometry: { type: 'LineString', coordinates: [
      [pickup.longitude, pickup.latitude], [-73.982, 40.751], [delivery.longitude, delivery.latitude],
    ] },
  }
}

export function locationFixture(route) {
  const request = route.request()
  const path = new URL(request.url()).pathname
  if (path.endsWith('/shuffle')) return route.fulfill({ json: stops })
  if (path.endsWith('/route-preview')) return route.fulfill({ json: previewFor(request.postDataJSON()) })
  return route.fulfill({ status: 404 })
}

export function quoteFor(request, senderFullName = 'Test Customer') {
  const { pickup, delivery, recipient } = request
  return {
    pickup, delivery, senderFullName,
    recipient: { ...recipient, fullName: recipient.type === 'SELF' ? senderFullName : recipient.fullName },
    distanceMeters: 1467.9, durationSeconds: 183.7,
    pricing: { currency: 'USD', baseFeeCents: 500, rateCentsPerMile: 200, distanceFeeCents: 182, totalCents: 682 },
    eta: { minimumSeconds: 334, maximumSeconds: 964 },
  }
}
