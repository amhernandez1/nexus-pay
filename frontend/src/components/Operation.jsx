import { useState } from 'react'
import { api } from '../api/client.js'
import { money, operation } from '../utils/money.js'
import { Dialog, ErrorMessage, Icon } from './UI.jsx'
import { labels, Receipt, Reference } from './Movements.jsx'

export const actions = {
  deposits: ['Depositar', 'down'],
  withdrawals: ['Retirar', 'up'],
  transfers: ['Transferir', 'transfer'],
}

export default function Operation({ kind, data, close, onError }) {
  const [input, setInput] = useState('')
  const [destination, setDestination] = useState('')
  const [intent, setIntent] = useState(null)
  const [receipt, setReceipt] = useState(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [uncertain, setUncertain] = useState(false)
  const [conflict, setConflict] = useState(false)
  const transfer = kind === 'transfers'
  const { selected, balance } = data

  function review(event) {
    event.preventDefault()
    try {
      setIntent(operation(kind, selected, input, destination))
      setError('')
    } catch (failure) {
      setError(failure.message)
    }
  }

  async function confirm() {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      setReceipt(await api.send(intent))
      data.refresh()
    } catch (failure) {
      if (failure.code === 'SESSION') return onError(failure)
      setError(failure.message)
      setConflict(failure.code === 'IDEMPOTENCY_CONFLICT')
      if (failure.uncertain) {
        setUncertain(true)
        data.refresh()
      }
    } finally {
      setBusy(false)
    }
  }

  function edit() {
    setIntent(null)
    setError('')
  }

  const title = receipt ? 'Operación confirmada' : intent ? 'Confirmar operación' : actions[kind][0]
  return <Dialog title={title} close={close} busy={busy}>
    {receipt ? <>
      <Receipt item={receipt} accountId={selected} />
      <button className="primary wide" onClick={close}>Listo</button>
    </> : !intent ? <form onSubmit={review}>
      <Reference label={transfer ? 'Cuenta de origen' : 'Cuenta'} value={selected} />
      <p>Saldo disponible · {money(balance.balance)} XTS</p>
      {transfer && <label>UUID de la cuenta destinataria
        <input required value={destination} onChange={event => setDestination(event.target.value)}
          autoComplete="off" spellCheck="false" placeholder="Pega el identificador de la cuenta" />
      </label>}
      <label>Importe en XTS
        <input required autoFocus inputMode="decimal" maxLength={24} placeholder="0,00"
          value={input} onChange={event => setInput(event.target.value)} />
      </label>
      <ErrorMessage message={error} />
      <button className="primary wide">Revisar operación <Icon name="next" size={16} /></button>
    </form> : <>
      <div className="receipt">
        <span>{actions[kind][0]}</span><strong>{money(intent.amount)} XTS</strong>
      </div>
      <Reference label={transfer ? 'Cuenta de origen' : 'Cuenta'} value={intent.accountId} />
      {transfer && <Reference label="Cuenta destinataria" value={intent.targetAccountId} />}
      <ErrorMessage message={error} />
      {uncertain && <>
        <p className="warning" role="status">
          El resultado es incierto. Revisa el saldo y el historial antes de iniciar otra operación.
          {transfer && ' Puedes reintentar esta misma transferencia con su clave original.'}
        </p>
        {data.history && balance && <div className="review">
          <div className="row"><span>Saldo actual</span><strong>{money(balance.balance)} XTS</strong></div>
          {data.history.content.slice(0, 3).map(item => <div className="row" key={item.movementId}>
            <small>{labels[item.type]}</small><small>{money(item.amount)} XTS</small>
          </div>)}
        </div>}
      </>}
      {conflict && <p className="warning">Revisa los datos y el historial antes de enviar otra instrucción.</p>}
      <div className="buttons">
        <button disabled={busy} className="secondary" onClick={uncertain || conflict ? close : edit}>
          {uncertain || conflict ? 'Cerrar' : 'Editar'}
        </button>
        {!conflict && (!uncertain || transfer) && <button className="primary" onClick={confirm} disabled={busy}>
          {busy ? 'Procesando…' : uncertain ? 'Reintentar transferencia' : 'Confirmar'}
        </button>}
      </div>
    </>}
  </Dialog>
}
