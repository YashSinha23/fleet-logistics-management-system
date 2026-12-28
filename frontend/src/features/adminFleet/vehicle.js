export const activityLabels = {
  ROAMING: 'Roaming', WAITING: 'Waiting', REPOSITIONING: 'Repositioning',
  ASSIGNED: 'Assigned', DELIVERING: 'Delivering', ON_BREAK: 'On break',
  UNAVAILABLE: 'Unavailable', UNKNOWN: 'Unknown',
}

export const gpsLabels = { FRESH: 'Fresh GPS', STALE: 'Stale GPS', NO_POSITION: 'No position' }

export function hasFix({ gpsHealth, position }) {
  return (gpsHealth === 'FRESH' || gpsHealth === 'STALE') &&
    Number.isFinite(position?.latitude) && Math.abs(position.latitude) <= 90 &&
    Number.isFinite(position?.longitude) && Math.abs(position.longitude) <= 180
}

// Only infer direction between nearby, consecutive observations.
export function canInterpolate(previous, next, metres) {
  if (previous.gpsHealth !== 'FRESH' || next.gpsHealth !== 'FRESH') return false
  const elapsed = Date.parse(next.position.recordedAt) - Date.parse(previous.position.recordedAt)
  return elapsed > 0 && elapsed <= 10000 && metres > 0 && metres <= 250
}
