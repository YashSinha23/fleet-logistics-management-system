import api from '../../services/apiClient.js'

export function getFleet(token, signal) {
  return api('admin/fleet', token, undefined, signal)
}
