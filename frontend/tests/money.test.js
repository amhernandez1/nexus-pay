import { test } from 'node:test'
import assert from 'node:assert/strict'
import { decimal, money, operation } from '../src/utils/money.js'

test('Normaliza los importes sin redondeo y conserva los límites', () => {
  assert.equal(decimal('000,10'), '0.10')
  assert.equal(decimal('100000000'), '100000000.00')
  assert.equal(money('999999999.99'), '999.999.999,99')
  for (const value of ['0', '0.00', '1.000', '1e2', '-1', '1,2.3', '100000000.01', '1.', '']) {
    assert.throws(() => decimal(value))
  }
})

test('Cada transferencia válida recibe una clave distinta y un destino canónico', () => {
  const source = crypto.randomUUID()
  const target = crypto.randomUUID()
  const create = () => operation('transfers', source, '0,10', target.toUpperCase())
  const first = create()
  assert.equal(first.targetAccountId, target)
  assert.notEqual(first.key, create().key)
  assert.throws(() => operation('transfers', source, '1', source))
  assert.throws(() => operation('transfers', source, '1', '123'))
  assert.equal(operation('deposits', source, '1').key, undefined)
  assert.equal(operation('withdrawals', source, '1').key, undefined)
})
