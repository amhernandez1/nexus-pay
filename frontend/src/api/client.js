import { decimal } from '../utils/money.js'

let csrf
let identity

export function clearSession() {
  csrf = undefined
  identity = undefined
}

class ApiError extends Error {
  constructor(message, code, uncertain = false) {
    super(message)
    this.code = code
    this.uncertain = uncertain
  }
}

function readDecimal(field, value, context) {
  if (['amount', 'balance', 'resultingBalance'].includes(field)) {
    return context?.source ?? String(value)
  }
  return value
}

async function request(path, options = {}) {
  let response
  let data
  try {
    response = await fetch('/api' + path, {
      credentials: 'same-origin',
      ...options,
      headers: { Accept: 'application/json', ...options.headers },
    })
    if (response.headers.get('content-type')?.includes('application/json')) {
      const body = await response.text()
      if (body) data = JSON.parse(body, readDecimal)
    }
  } catch {
    throw new ApiError('Se interrumpió la conexión con Nexus Pay.', 'NETWORK', true)
  }

  if (response.ok) {
    if (data || response.status === 204 || path === '/auth/login') return data
    throw new ApiError('La respuesta del servidor está incompleta.', 'RESPONSE', true)
  }

  if (response.status === 401 && path !== '/auth/login') {
    clearSession()
    throw new ApiError('Tu sesión ha expirado. Vuelve a iniciar sesión.', 'SESSION')
  }
  const incident = response.headers.get('X-Incident-Id')
  const message = data?.message || (response.status === 406
    ? 'El servidor rechazó el formato de respuesta.'
    : 'No se pudo completar la solicitud.')
  throw new ApiError(incident ? message + ' Incidencia ' + incident : message,
    data?.code, response.status >= 500)
}

async function currentUser() {
  const user = await request('/users/me')
  if (identity && identity !== user.id) {
    clearSession()
    throw new ApiError('La sesión cambió. Vuelve a identificarte.', 'SESSION')
  }
  identity = user.id
  return user
}

async function refreshToken() {
  csrf = await request('/auth/csrf')
}

async function post(path, body, headers = {}) {
  if (!csrf) await refreshToken()
  try {
    return await request(path, {
      method: 'POST',
      body,
      headers: { ...headers, [csrf.headerName]: csrf.token },
    })
  } catch (error) {
    if (error.code !== 'INVALID_CSRF') throw error
    csrf = undefined
    if (identity) await currentUser()
    await refreshToken()
    throw new ApiError('Se renovó la protección de la sesión. Vuelve a confirmar la solicitud.', error.code)
  }
}

export const api = {
  currentUser,
  register: credentials => post('/users', JSON.stringify(credentials), {
    'Content-Type': 'application/json',
  }),
  async login(credentials) {
    await post('/auth/login', new URLSearchParams(credentials))
    clearSession()
    await refreshToken()
    return currentUser()
  },
  async logout() {
    await post('/auth/logout')
    clearSession()
  },
  accounts: page => request('/accounts?size=20&page=' + page),
  createAccount: () => post('/accounts'),
  balance: id => request('/accounts/' + id + '/balance'),
  movements: (id, page, size) => request('/accounts/' + id + '/movements?page=' + page + '&size=' + size),
  send({ kind, accountId, targetAccountId, amount, key }) {
    const accounts = kind === 'transfers'
      ? { sourceAccountId: accountId, targetAccountId }
      : { accountId }
    // El contrato exige un número JSON. Validamos el literal antes de insertarlo.
    const body = JSON.stringify(accounts).slice(0, -1) + ',"amount":' + decimal(amount) + '}'
    const headers = { 'Content-Type': 'application/json' }
    if (key) headers['Idempotency-Key'] = key
    return post('/transactions/' + kind, body, headers)
  },
}
