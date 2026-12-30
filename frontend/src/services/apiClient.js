const unauthorized = new Set()

export function onUnauthorized(listener) {
  unauthorized.add(listener)
  return () => unauthorized.delete(listener)
}

export default async function api(path, token, body, signal, method = body ? 'POST' : 'GET') {
  const headers = token ? { Authorization: 'Bearer ' + token } : {}
  if (body) headers['Content-Type'] = 'application/json'
  const res = await fetch('/api/v1/' + path, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
    signal: signal
      ? AbortSignal.any([signal, AbortSignal.timeout(9000)])
      : AbortSignal.timeout(9000),
  })
  if (!res.ok) {
    if (res.status === 401 && token && !signal?.aborted) {
      for (const listener of unauthorized) listener(token)
    }
    if ((path === 'orders' || path === 'orders/quote') && method === 'POST' && res.status === 409) {
      const problem = await res.json().catch(() => null)
      if (problem?.code === 'PROFILE_INCOMPLETE') {
        throw Object.assign(Error('Add your full name before booking.'), {
          code: 409, reason: problem.code,
        })
      }
    }
    const messages = {
      400: path === 'auth/register'
        ? 'Check your full name, email and password.'
        : 'Check your email and password format.',
      401: token ? 'Session expired. Sign in again.' : 'Check your email and password.',
      403: 'This account cannot perform that action.',
      404: 'Order unavailable.',
      409:
        path === 'auth/register'
          ? 'That email is already registered.'
          : 'The order status has changed.',
    }
    throw Object.assign(
      Error(messages[res.status] || 'Service unavailable. Check the Gateway and services.'),
      { code: res.status },
    )
  }
  return res.status === 204 ? null : res.json()
}
