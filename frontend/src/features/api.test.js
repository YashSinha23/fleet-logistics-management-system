import test from 'node:test'
import assert from 'node:assert/strict'
import { authenticate } from './auth/authApi.js'
import { cancelOrder, listOrders, createOrder } from './orders/orderApi.js'
import { getDriverCandidates, getTracking } from './tracking/trackingApi.js'

const credentials = { email: 'customer@example.test', password: 'test-only' }

test('cancellation posts only the selected order ID and bearer token', async (t) => {
  const order = { id: 'abc', status: 'CANCELLED' }
  const request = t.mock.method(globalThis, 'fetch', async () => Response.json(order))
  assert.deepEqual(await cancelOrder('token', 'abc'), order)
  const [url, options] = request.mock.calls[0].arguments
  assert.equal(url, '/api/v1/orders/abc/cancel')
  assert.equal(options.headers.Authorization, 'Bearer token')
  assert.equal(options.method, 'POST')
  assert.equal(options.body, undefined)
})

test('a cancellation conflict preserves the order status error', async (t) => {
  t.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 409 }))
  await assert.rejects(cancelOrder('token', 'abc'), {
    code: 409,
    message: 'The order status has changed.',
  })
})

test('signup and login each use one request and return its token', async (t) => {
  const request = t.mock.method(globalThis, 'fetch', async () =>
    Response.json({ accessToken: 'abc' }),
  )
  const signup = { ...credentials, fullName: 'Test Customer', password: 'ExamplePassphrase123!' }
  assert.equal(await authenticate(signup, true), 'abc')
  assert.equal(request.mock.callCount(), 1)
  assert.equal(await authenticate(credentials), 'abc')
  assert.deepEqual(
    request.mock.calls.map((call) => call.arguments[0]),
    ['/api/v1/auth/register', '/api/v1/auth/login'],
  )
  for (const {
    arguments: [, options],
  } of request.mock.calls) {
    assert.equal(options.method, 'POST')
    assert.equal(options.headers.Authorization, undefined)
    assert.deepEqual(JSON.parse(options.body), options === request.mock.calls[0].arguments[1] ? signup : credentials)
  }
})

test('failed registration stops before sign-in and preserves the error code', async (t) => {
  const request = t.mock.method(
    globalThis,
    'fetch',
    async () => new Response(null, { status: 409 }),
  )
  await assert.rejects(authenticate(credentials, true), { code: 409 })
  assert.equal(request.mock.callCount(), 1)
})

test('orders and tracking use the customer session, expected URLs and request bodies', async (t) => {
  const request = t.mock.method(globalThis, 'fetch', async () => Response.json({}))
  const sample = { pickup: { address: 'Midtown' }, delivery: { address: 'Empire State Building' } }
  await listOrders('abc', 2)
  await createOrder('abc', sample)
  await getTracking('abc', 'order-123')
  assert.deepEqual(
    request.mock.calls.map(({ arguments: [url, options] }) => {
      assert.equal(options.headers.Authorization, 'Bearer abc')
      return [url, options.method, options.body]
    }),
    [
      ['/api/v1/orders?size=20&page=2', 'GET', undefined],
      ['/api/v1/orders', 'POST', JSON.stringify(sample)],
      ['/api/v1/tracking/order-123', 'GET', undefined],
    ],
  )
})

test('discovery sends the session and order ID and preserves a closed search', async (t) => {
  const request = t.mock.method(
    globalThis,
    'fetch',
    async () => new Response(null, { status: 409 }),
  )
  await assert.rejects(getDriverCandidates('abc', 'order-123'), { code: 409 })
  const [url, options] = request.mock.calls[0].arguments
  assert.equal(url, '/api/v1/orders/order-123/driver-candidates')
  assert.equal(options.method, 'GET')
  assert.equal(options.headers.Authorization, 'Bearer abc')
})

test('order list and tracking requests propagate cancellation', async (t) => {
  t.mock.method(globalThis, 'fetch', async (_, { signal }) => {
    signal.throwIfAborted()
    return Response.json({})
  })
  const controller = new AbortController()
  controller.abort()
  await assert.rejects(listOrders('abc', 0, controller.signal), { name: 'AbortError' })
  await assert.rejects(getDriverCandidates('abc', 'order-123', controller.signal), {
    name: 'AbortError',
  })
  await assert.rejects(getTracking('abc', 'order-123', controller.signal), { name: 'AbortError' })
})

test('only the specific booking conflict triggers profile completion', async t => {
  const request = t.mock.method(globalThis, 'fetch', async () =>
    Response.json({ code: 'PROFILE_INCOMPLETE' }, { status: 409 }))
  await assert.rejects(createOrder('token', {}), { code: 409, reason: 'PROFILE_INCOMPLETE' })
  request.mock.mockImplementation(async () => Response.json({ code: 'OTHER' }, { status: 409 }))
  await assert.rejects(createOrder('token', {}), err => err.code === 409 && !err.reason)
})
