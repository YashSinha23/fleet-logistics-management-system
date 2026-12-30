const usd = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' })
export const money = cents => usd.format(cents / 100)
export const miles = meters => (meters / 1609.344).toFixed(2)
export function etaRange({ minimumSeconds, maximumSeconds }) {
  const low = Math.ceil(minimumSeconds / 60)
  const high = Math.ceil(maximumSeconds / 60)
  return (low === high ? low : low + '–' + high) + ' min'
}

const text = value => typeof value === 'string' && value.trim().length > 0
const whole = value => Number.isSafeInteger(value) && value >= 0

export function validQuote(quote, request) {
  const { pickup, delivery, senderFullName, recipient, pricing, eta, distanceMeters, durationSeconds } = quote ?? {}
  function matches(stop, expected) {
    return stop?.latitude === expected.latitude && stop?.longitude === expected.longitude &&
      text(stop.address) && stop.address === expected.address.trim() &&
      (stop.unit ?? '') === (expected.unit ?? '') &&
      (stop.instructions ?? '') === (expected.instructions ?? '')
  }
  return text(senderFullName) && recipient?.type === request.recipient.type &&
    recipient.fullName === (recipient.type === 'SELF' ? senderFullName : request.recipient.fullName) &&
    matches(pickup, request.pickup) && matches(delivery, request.delivery) &&
    Number.isFinite(distanceMeters) && distanceMeters > 0 &&
    Number.isFinite(durationSeconds) && durationSeconds >= 0 &&
    pricing?.currency === 'USD' &&
    [pricing.baseFeeCents, pricing.rateCentsPerMile, pricing.distanceFeeCents, pricing.totalCents].every(whole) &&
    pricing.totalCents === pricing.baseFeeCents + pricing.distanceFeeCents &&
    whole(eta?.minimumSeconds) && eta.minimumSeconds > 0 &&
    whole(eta.maximumSeconds) && eta.maximumSeconds >= eta.minimumSeconds
}
