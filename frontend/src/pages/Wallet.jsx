import { useState } from 'react'
import { api } from '../api/client.js'
import { useAccounts } from '../hooks/useAccounts.js'
import { money } from '../utils/money.js'
import { Brand, Copy, Dialog, ErrorMessage, Icon, Loading, Simulated } from '../components/UI.jsx'
import Movements, { Reference, date } from '../components/Movements.jsx'
import Operation, { actions } from '../components/Operation.jsx'
import Wave from '../components/Wave.jsx'

const pages = {
  home: 'Resumen',
  wallet: 'Mis cuentas',
  history: 'Historial',
  user: 'Perfil',
}

function Balance({ data, start }) {
  const { selected, balance } = data
  return <section className="balance">
    <Wave />
    <div className="row"><span>Saldo disponible</span><span className="currency">XTS</span></div>
    <div className="amount">{balance ? money(balance.balance) : '…'}</div>
    <div className="account-id">Cuenta · {selected.slice(0, 8)}…{selected.slice(-4)}
      <Copy key={selected} value={selected} />
    </div>
    <div className="actions">
      {Object.entries(actions).map(([kind, [label, icon]]) =>
        <button key={kind} disabled={!balance} onClick={() => start(kind)}>
          <Icon name={icon} size={18} />{label}
        </button>)}
    </div>
  </section>
}

function Accounts({ data, create, choose, compact, showAll }) {
  const { accounts, selected } = data
  const preview = accounts.slice(0, 3)
  if (compact && !preview.some(account => account.id === selected)) {
    preview[2] = accounts.find(account => account.id === selected)
  }
  return <section className="panel accounts">
    <div className="row heading">
      <h2>Mis cuentas</h2>
      <button className="link" onClick={create}><Icon name="plus" size={17} />Nueva cuenta</button>
    </div>
    {(compact ? preview : accounts).map(account => (
      <div className={'account ' + (selected === account.id ? 'active' : '')} key={account.id}>
        <button aria-pressed={selected === account.id} onClick={() => choose(account.id)}>
          <span className="symbol"><Icon name="wallet" /></span>
          <span className="description">
            <strong>Cuenta · {account.id.slice(-6).toUpperCase()}</strong>
            <small>{compact ? account.id.slice(0, 8) + '…' : 'Creada el ' + date(account.createdAt)}</small>
          </span>
          <strong>{money(account.balance)} XTS</strong>
        </button>
        {!compact && <Reference label="Identificador de cuenta" value={account.id} />}
      </div>
    ))}
    {compact && accounts.length > 3 && <button className="link" onClick={showAll}>Ver todas las cuentas</button>}
  </section>
}

export default function Wallet({ user, onError, onLogout }) {
  const [page, setPage] = useState('home')
  const [modal, setModal] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const data = useAccounts(onError)
  const { accounts, selected, failed, loading } = data
  const initial = user.email[0].toUpperCase()

  function navigate(next) {
    setPage(next)
    data.setPage(0)
    setError('')
  }

  function close() {
    setModal('')
    setError('')
  }

  async function confirm() {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      if (modal === 'logout') {
        await api.logout()
        onLogout()
      } else {
        const account = await api.createAccount()
        close()
        navigate('home')
        data.refresh(account.id)
      }
    } catch (failure) {
      if (failure.code === 'SESSION') onError(failure)
      else {
        setError(failure.message)
        if (failure.uncertain && modal === 'create') {
          data.refresh()
          setModal('check')
        }
      }
    } finally {
      setBusy(false)
    }
  }

  const create = () => setModal('create')
  const logout = () => setModal('logout')
  const accountList = <Accounts data={data} create={create} compact={page === 'home'}
    showAll={() => navigate('wallet')} choose={id => {
      data.select(id)
      navigate('home')
    }} />

  return <div className="layout">
    <aside>
      <Brand />
      <nav aria-label="Principal">
        {Object.entries(pages).map(([name, title]) =>
          <button key={name} aria-current={page === name ? 'page' : undefined} onClick={() => navigate(name)}>
            <Icon name={name} />{title}
          </button>)}
      </nav>
      <button className="logout" onClick={logout}><Icon name="logout" />Cerrar sesión</button>
    </aside>
    <main className="workspace">
      <header>
        <div className="mobile-brand"><Brand /></div>
        <h1>{pages[page]}</h1>
        <Simulated />
        <button className="avatar" aria-label="Ver perfil" onClick={() => navigate('user')}>{initial}</button>
      </header>
      {page === 'user' ? <section className="panel profile">
        <div className="row"><span className="avatar">{initial}</span><strong>{user.email}</strong></div>
        <Reference label="ID de usuario" value={user.id} />
        <button className="secondary" onClick={logout}><Icon name="logout" />Cerrar sesión</button>
      </section> : failed ? <div className="empty panel">
        <ErrorMessage message={failed} />
        <button className="secondary" onClick={() => data.refresh()}>Volver a consultar</button>
      </div> : loading ? <Loading /> : !accounts.length ? <section className="empty panel">
        <span className="symbol"><Icon name="wallet" size={26} /></span>
        <h2>Crea tu primera cuenta</h2><span>Recibirás un identificador único y un saldo inicial de 0,00 XTS.</span>
        <button className="primary" onClick={create}><Icon name="plus" />Crear cuenta</button>
      </section> : page === 'wallet' ? accountList : page === 'history' ? <>
        <label className="selector">Cuenta
          <select value={selected} onChange={event => data.select(event.target.value)}>
            {accounts.map(account => <option key={account.id} value={account.id}>{account.id}</option>)}
          </select>
        </label>
        <Movements key={selected} data={data} />
      </> : <>
        <div className="overview">
          <Balance data={data} start={setModal} />
          {accountList}
        </div>
        <Movements key={selected} data={data} openHistory={() => navigate('history')} />
      </>}
    </main>
    {actions[modal] ? <Operation kind={modal} data={data} close={close} onError={onError} />
      : modal && <Dialog title={modal === 'logout' ? 'Cerrar sesión' : 'Nueva cuenta'} close={close} busy={busy}>
        <p>{modal === 'logout' ? '¿Quieres cerrar tu sesión de Nexus Pay?' : modal === 'check'
          ? 'Revisa el listado de cuentas antes de solicitar otra creación.'
          : 'Se creará una cuenta a tu nombre con saldo inicial de 0,00 XTS.'}</p>
        <ErrorMessage message={error} />
        <div className="buttons">
          <button className="secondary" onClick={close} disabled={busy}>{modal === 'check' ? 'Cerrar' : 'Cancelar'}</button>
          {modal !== 'check' && <button className="primary" disabled={busy} onClick={confirm}>
            {busy ? 'Procesando…' : modal === 'logout' ? 'Cerrar sesión' : 'Confirmar creación'}
          </button>}
        </div>
      </Dialog>}
  </div>
}
