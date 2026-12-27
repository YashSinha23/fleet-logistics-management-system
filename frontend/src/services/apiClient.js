export default async function api(path, token, body, signal) {
  const headers = token ? { Authorization: 'Bearer ' + token } : {}
  if (body) headers['Content-Type'] = 'application/json'
  const res = await fetch('/api/v1/' + path, {
    method: body ? 'POST' : 'GET',
    headers,
    body: body ? JSON.stringify(body) : undefined,
    signal: signal
      ? AbortSignal.any([signal, AbortSignal.timeout(9000)])
      : AbortSignal.timeout(9000),
  })
  if (!res.ok) {
    const messages = {
      400: 'Check your email and password format.',
      401: token ? 'Session expired. Sign in again.' : 'Check your email and password.',
      403: 'This account cannot perform that action.',
      404: 'Order unavailable.',
      409: 'That email is already registered.',
    }
    throw Object.assign(
      Error(messages[res.status] || 'Service unavailable. Check the Gateway and services.'),
      { code: res.status },
    )
  }
  return res.json()
}
