import { useState } from 'react'
import { Copy, Dialog, Icon, Loading, Pager } from './UI.jsx'
import { money } from '../utils/money.js'

export const labels = {
  DEPOSIT: 'Depósito',
  WITHDRAWAL: 'Retiro',
  TRANSFER_IN: 'Transferencia recibida',
  TRANSFER_OUT: 'Transferencia enviada',
}

export const date = value => new Date(value).toLocaleString('es-CO', {
  day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
})

export function Reference({ label, value }) {
  return <div className="reference">
    <small>{label}</small>
    <div className="row"><span>{value}</span><Copy value={value} /></div>
  </div>
}

export function Receipt({ item, accountId }) {
  return <>
    <div className="receipt">
      <span className="symbol credit"><Icon name="check" size={26} /></span>
      <strong>{money(item.amount)} XTS</strong>
      <span>{labels[item.type] || 'Transferencia enviada'} · {date(item.createdAt)}</span>
    </div>
    <Reference label={item.sourceAccountId ? 'Cuenta de origen' : 'Cuenta'} value={accountId} />
    {item.targetAccountId && <Reference label="Cuenta destinataria" value={item.targetAccountId} />}
    {item.movementId && <Reference label="ID del movimiento" value={item.movementId} />}
    {item.transferId && <Reference label="ID de la transferencia" value={item.transferId} />}
    {item.resultingBalance != null && <div className="row result">
      <span>Saldo tras la operación</span><strong>{money(item.resultingBalance)} XTS</strong>
    </div>}
    <small>Comprobante de dinero simulado</small>
  </>
}

export default function Movements({ data, openHistory }) {
  const [item, setItem] = useState(null)
  const { history, selected, setPage } = data
  return <section className="panel movements">
    <div className="row heading">
      <h2>{openHistory ? 'Movimientos recientes' : 'Historial de movimientos'}</h2>
      {openHistory && <button className="link" onClick={openHistory}>Ver historial <Icon name="next" size={16} /></button>}
    </div>
    {!history ? <Loading /> : !history.content.length
      ? <div className="empty"><Icon name="history" size={32} />
          <strong>Sin movimientos</strong><span>Las operaciones de esta cuenta aparecerán aquí.</span>
        </div>
      : history.content.map(entry => {
        const credit = entry.direction === 'CREDIT'
        return <button className="entry" key={entry.movementId} onClick={() => setItem(entry)}>
          <span className={'symbol ' + (credit ? 'credit' : 'debit')}><Icon name={credit ? 'down' : 'up'} /></span>
          <span className="description"><strong>{labels[entry.type]}</strong><small>{date(entry.createdAt)}</small></span>
          <strong className={credit ? 'success' : ''}>{credit ? '+' : '−'}{money(entry.amount)} XTS</strong>
          <Icon name="next" size={16} />
        </button>
      })}
    {!openHistory && history && <Pager data={history} change={setPage} />}
    {item && <Dialog title="Comprobante" close={() => setItem(null)}>
      <Receipt item={item} accountId={selected} />
    </Dialog>}
  </section>
}
