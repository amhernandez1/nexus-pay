import { useState } from 'react'
import { api } from '../api/client.js'
import { Brand, ErrorMessage, Icon, Simulated } from '../components/UI.jsx'
import Wave from '../components/Wave.jsx'

export default function Auth({ message, onLogin }) {
  const [register, setRegister] = useState(false)
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState(message)
  const [notice, setNotice] = useState('')
  const [email, setEmail] = useState('')

  function changeMode() {
    setRegister(!register)
    setVisible(false)
    setError('')
    setNotice('')
  }

  async function submit(event) {
    event.preventDefault()
    if (busy) return
    const form = event.currentTarget
    const password = form.elements.password.value
    setBusy(true)
    setError('')
    setNotice('')
    try {
      if (register) {
        if ([...password].length < 12 || !password.trim() || new TextEncoder().encode(password).length > 72) {
          throw new Error('Usa al menos 12 caracteres, hasta 72 bytes y algún carácter distinto de un espacio.')
        }
        await api.register({ email, password })
        changeMode()
        setNotice('Registro completado. Inicia sesión para continuar.')
      } else {
        onLogin(await api.login({ email, password }))
      }
    } catch (failure) {
      setError(failure.message)
    } finally {
      form.elements.password.value = ''
      setVisible(false)
      setBusy(false)
    }
  }

  return <main className="auth">
    <section className="cover">
      <Brand />
      <div className="intro">
        <h1>Tu dinero,<br />en movimiento.</h1>
        <p>Gestiona tus cuentas y practica operaciones financieras en un entorno de simulación.</p>
      </div>
      <Wave />
      <Simulated />
    </section>
    <section className="access">
      <form onSubmit={submit}>
        <div className="mobile-brand"><Brand /><Simulated /></div>
        <h2>{register ? 'Crea tu perfil' : 'Iniciar sesión'}</h2>
        <p>{register ? 'Regístrate para empezar a usar Nexus Pay.' : 'Accede a tu espacio en Nexus Pay.'}</p>
        <label htmlFor="email">Correo electrónico</label>
        <div className="input"><Icon name="mail" />
          <input id="email" type="email" name="email" required maxLength={254} autoComplete="email"
            value={email} onChange={event => setEmail(event.target.value)} disabled={busy} placeholder="correo@ejemplo.com" />
        </div>
        <label htmlFor="password">Contraseña</label>
        <div className="input"><Icon name="lock" />
          <input id="password" type={visible ? 'text' : 'password'} name="password" required disabled={busy}
            autoComplete={register ? 'new-password' : 'current-password'} placeholder="Escribe tu contraseña" />
          <button className="icon" type="button" aria-label={visible ? 'Ocultar contraseña' : 'Mostrar contraseña'}
            onClick={() => setVisible(!visible)}><Icon name={visible ? 'hide' : 'eye'} /></button>
        </div>
        {register && <small>Al menos 12 caracteres y hasta 72 bytes.</small>}
        <ErrorMessage message={error} />
        {notice && <p role="status" className="success">{notice}</p>}
        <button disabled={busy} className="primary wide">
          {busy ? 'Procesando…' : register ? 'Registrarme' : 'Iniciar sesión'}
        </button>
        <div className="switch">{register ? '¿Ya tienes perfil?' : '¿Primera vez en Nexus Pay?'}
          <button type="button" className="link" disabled={busy} onClick={changeMode}>
            {register ? 'Iniciar sesión' : 'Regístrate'}
          </button>
        </div>
      </form>
    </section>
  </main>
}
