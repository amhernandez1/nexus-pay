import { test } from 'node:test'
import assert from 'node:assert/strict'
import { api, clearSession } from '../src/api/client.js'
import { operation } from '../src/utils/money.js'

function mock(t, ...responses) {
  clearSession()
  const calls = []
  t.mock.method(globalThis, 'fetch', async (path, options) => {
    calls.push({ path, ...options })
    const response = responses.shift()
    if (!response) throw new Error('Conexión perdida')
    return response
  })
  return calls
}

const token = value => Response.json({ headerName: 'X-CSRF-TOKEN', token: value })

test('Login con formulario, renovación de CSRF y limpieza tras logout', async t => {
  const calls = mock(t, token('a'), new Response(), token('b'), Response.json({ id: 'usuario' }),
    new Response(null, { status: 204 }), token('c'), Response.json({ id: 'nuevo' }))
  await api.login({ email: 'prueba@example.test', password: 'clave-simulada' })
  await api.logout()
  await api.register({ email: 'otro@example.test', password: 'clave-simulada' })
  assert.ok(calls[1].body instanceof URLSearchParams)
  assert.deepEqual(calls.map(call => call.headers['X-CSRF-TOKEN']), [undefined, 'a', undefined, undefined, 'b', undefined, 'c'])
  assert.ok(calls.every(call => call.credentials === 'same-origin' && call.path.startsWith('/api/')))
})

test('Un 403 renueva el token y exige otra confirmación', async t => {
  const calls = mock(t, token('a'), Response.json({ code: 'INVALID_CSRF' }, { status: 403 }), token('b'))
  await assert.rejects(api.createAccount(), { code: 'INVALID_CSRF' })
  assert.equal(calls.filter(call => call.method === 'POST').length, 1)
})

test('Un cambio de usuario interrumpe la transferencia pendiente', async t => {
  const calls = mock(t, Response.json({ id: 'origen' }), token('a'),
    Response.json({ code: 'INVALID_CSRF' }, { status: 403 }), Response.json({ id: 'otro' }))
  await api.currentUser()
  const intent = operation('transfers', crypto.randomUUID(), '1', crypto.randomUUID())
  await assert.rejects(api.send(intent), { code: 'SESSION' })
  assert.equal(calls.filter(call => call.method === 'POST').length, 1)
})

test('Depósitos y retiros interrumpidos no se reenvían', async t => {
  const calls = mock(t, token('a'), null, null)
  for (const kind of ['deposits', 'withdrawals']) {
    const intent = operation(kind, crypto.randomUUID(), '1')
    await assert.rejects(api.send(intent), { uncertain: true })
  }
  const writes = calls.filter(call => call.method === 'POST')
  assert.equal(writes.length, 2)
  assert.ok(writes.every(call => !call.headers['Idempotency-Key']))
})

test('La pérdida de respuesta solo admite una repetición explícita de la instrucción', async t => {
  const calls = mock(t, token('a'), null, Response.json({ amount: 0.1 }))
  const intent = operation('transfers', crypto.randomUUID(), '0,10', crypto.randomUUID())
  await assert.rejects(api.send(intent), { uncertain: true })
  assert.equal(calls.length, 2)
  await api.send(intent)
  assert.deepEqual(calls[1], calls[2])
  assert.match(calls[1].body, /"amount":0\.10}/)
})

test('Distingue credenciales, sesión ausente, 406 vacío e incidencia del servidor', async t => {
  mock(t, token('a'), Response.json({ code: 'INVALID_CREDENTIALS' }, { status: 401 }),
    new Response(null, { status: 401 }), new Response(null, { status: 406 }),
    new Response(null, { status: 500, headers: { 'X-Incident-Id': 'incidencia' } }))
  await assert.rejects(api.login({}), { code: 'INVALID_CREDENTIALS' })
  await assert.rejects(api.currentUser(), { code: 'SESSION' })
  await assert.rejects(api.accounts(0), /formato/)
  await assert.rejects(api.accounts(0), /incidencia/)
})
