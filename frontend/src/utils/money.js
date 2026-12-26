export function decimal(input) {
  const value = input.trim().replace(',', '.')
  if (!/^\d+(?:\.\d{1,2})?$/.test(value)) {
    throw new Error('Escribe un importe con hasta dos decimales.')
  }
  const [whole, fraction = ''] = value.split('.')
  const cents = BigInt(whole + fraction.padEnd(2, '0'))
  if (cents === 0n || cents > 10000000000n) {
    throw new Error('El importe debe estar entre 0,01 y 100.000.000,00 XTS.')
  }
  return formatDecimal(whole, fraction)
}

function formatDecimal(whole, fraction) {
  return BigInt(whole).toString() + '.' + fraction.padEnd(2, '0')
}

export function money(value) {
  const [whole, fraction = ''] = String(value).split('.')
  return BigInt(whole).toLocaleString('es-CO') + ',' + fraction.padEnd(2, '0')
}

export function operation(kind, accountId, input, destination) {
  const amount = decimal(input)
  if (kind !== 'transfers') return { kind, amount, accountId }

  const targetAccountId = destination.trim().toLowerCase()
  if (!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(targetAccountId)) {
    throw new Error('Introduce el UUID completo de la cuenta destinataria.')
  }
  if (accountId === targetAccountId) {
    throw new Error('Selecciona una cuenta de destino distinta de la de origen.')
  }
  return { kind, amount, accountId, targetAccountId, key: crypto.randomUUID() }
}
