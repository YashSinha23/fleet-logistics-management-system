import api from '../../services/apiClient.js'

export const PAGE_SIZE = 20

export function listOrders(token, page, signal) {
  return api('orders?size=' + PAGE_SIZE + '&page=' + page, token, null, signal)
}

export function cancelOrder(token, orderId) {
  return api('orders/' + encodeURIComponent(orderId) + '/cancel', token, null, undefined, 'POST')
}

export function createOrder(token, order, signal) {
  return api('orders', token, order, signal)
}
