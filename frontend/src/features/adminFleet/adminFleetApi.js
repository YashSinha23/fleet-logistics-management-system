import api from '../../services/apiClient.js'

export function getFleet(token, signal) {
  return api('admin/fleet', token, undefined, signal)
}

export function getDriver(token, id, signal) {
  return api('admin/fleet/drivers/' + encodeURIComponent(id), token, undefined, signal)
}

export function getTrip(token, id, signal) {
  return api('admin/fleet/drivers/' + encodeURIComponent(id) + '/trip', token, undefined, signal)
}
