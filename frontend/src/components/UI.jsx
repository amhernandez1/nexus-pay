import { useEffect, useRef, useState } from 'react'

const paths = {
  home: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  wallet: 'M20 9V6a2 2 0 0 0-2-2H5a2 2 0 0 0 0 4h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6M21 12h-5a2 2 0 0 0 0 4h5',
  history: 'M3 10a9 9 0 1 1 1 7M3 4v6h6M12 7v5l3 2',
  user: 'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21a8 7 0 0 1 16 0',
  logout: 'M10 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h5M10 12h11m-4-4 4 4-4 4',
  copy: 'M9 9h12v12H9zM15 6V3H3v12h3',
  plus: 'M12 4v16M4 12h16',
  down: 'M6 6l12 12M6 18h12V6',
  up: 'M6 18 18 6M6 6h12v12',
  transfer: 'M3 8h18l-4-4M21 16H3l4 4',
  next: 'm9 6 6 6-6 6',
  back: 'm15 6-6 6 6 6',
  close: 'M6 6l12 12M18 6 6 18',
  check: 'm4 12 5 5 11-11',
  lock: 'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3M12 14v3',
  mail: 'M3 5h18v14H3zM3 6l9 7 9-7',
  eye: 'M2 12Q12 -3 22 12Q12 27 2 12Zm13 0a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  hide: 'M3 3l18 18M6 7Q3 10 2 12q6 9 14 6M10 5q7-1 12 7l-2 3',
  refresh: 'M4 9a8 8 0 0 1 14-3l2 3M20 3v6h-6M20 15a8 8 0 0 1-14 3l-2-3M4 21v-6h6',
}

export function Icon({ name, size = 20 }) {
  return <svg aria-hidden="true" width={size} height={size} viewBox="0 0 24 24" fill="none"
    stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
    <path d={paths[name]} />
  </svg>
}

export function Brand() {
  return <div className="brand"><span className="mark" aria-hidden="true" />Nexus Pay</div>
}

export function Simulated() {
  return <span className="simulated">Dinero simulado</span>
}

export function Copy({ value }) {
  const [feedback, setFeedback] = useState('')
  useEffect(() => {
    if (!feedback) return
    const timer = setTimeout(() => setFeedback(''), 2000)
    return () => clearTimeout(timer)
  }, [feedback])

  async function copy() {
    try {
      await navigator.clipboard.writeText(value)
      setFeedback('Copiado')
    } catch {
      setFeedback('Selecciona el ID para copiarlo')
    }
  }
  return <button type="button" className="copy" aria-label="Copiar identificador" title="Copiar identificador" onClick={copy}>
    <Icon name={feedback === 'Copiado' ? 'check' : 'copy'} size={16} />
    {feedback && <span role="status">{feedback}</span>}
  </button>
}

export function Dialog({ title, close, busy, children }) {
  const dialog = useRef(null)
  useEffect(() => {
    const element = dialog.current
    element.showModal()
    return () => element.close()
  }, [])
  return <dialog ref={dialog} aria-labelledby="dialog-title" onCancel={event => {
    event.preventDefault()
    if (!busy) close()
  }}>
    <div className="row"><h2 id="dialog-title">{title}</h2>
      <button className="icon" aria-label="Cerrar" onClick={close} disabled={busy}><Icon name="close" /></button>
    </div>
    {children}
  </dialog>
}

export function Loading() {
  return <div className="loading" role="status"><span />Cargando…</div>
}

export function ErrorMessage({ message }) {
  return message && <p role="alert" className="error">{message}</p>
}

export function Pager({ data, change }) {
  if (data.totalPages < 2) return null
  return <div className="pager">
    <button className="icon" disabled={data.first} onClick={() => change(data.page - 1)} aria-label="Página anterior">
      <Icon name="back" />
    </button>
    <span>Página {data.page + 1} de {data.totalPages}</span>
    <button className="icon" disabled={data.last} onClick={() => change(data.page + 1)} aria-label="Página siguiente">
      <Icon name="next" />
    </button>
  </div>
}
