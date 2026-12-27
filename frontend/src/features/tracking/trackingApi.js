import api from '../../services/apiClient.js'

export function getDriverCandidates(token, orderId, signal) {
  return api('orders/' + encodeURIComponent(orderId) + '/driver-candidates', token, null, signal)
}

export function getTracking(token, orderId, signal) {
  return api('tracking/' + encodeURIComponent(orderId), token, null, signal)
}
