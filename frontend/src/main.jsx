import { useCallback, useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { api, clearSession } from './api/client.js'
import { ErrorMessage, Loading } from './components/UI.jsx'
import Auth from './pages/Auth.jsx'
import Wallet from './pages/Wallet.jsx'
import './styles/base.css'
import './styles/layout.css'

function App() {
  const [user, setUser] = useState(undefined)
  const [message, setMessage] = useState('')
  const [failure, setFailure] = useState('')

  useEffect(() => {
    if (user !== undefined) return
    api.currentUser().then(setUser).catch(error => {
      if (error.code === 'SESSION') setUser(null)
      else setFailure(error.message)
    })
  }, [user, failure])

  const endSession = useCallback((notice = '') => {
    clearSession()
    setMessage(notice)
    setUser(null)
  }, [])

  const onError = useCallback(error => {
    if (error.code === 'SESSION') endSession(error.message)
  }, [endSession])

  if (failure) return <main className="empty">
    <ErrorMessage message={failure} />
    <button className="primary" onClick={() => setFailure('')}>Volver a conectar</button>
  </main>
  if (user === undefined) return <Loading />
  if (!user) return <Auth onLogin={setUser} message={message} />
  return <Wallet user={user} onError={onError} onLogout={endSession} />
}

createRoot(document.getElementById('root')).render(<App />)
