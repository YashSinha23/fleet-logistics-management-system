import api from '../../services/apiClient.js'

export function getTracking(token, orderId, signal) {
  return api('tracking/' + encodeURIComponent(orderId), token, null, signal)
}
