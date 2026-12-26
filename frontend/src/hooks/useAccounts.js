import { useEffect, useState } from 'react'
import { api } from '../api/client.js'

export function useAccounts(onError) {
  const [accounts, setAccounts] = useState(null)
  const [selected, setSelected] = useState('')
  const [revision, setRevision] = useState(0)
  const [page, setPage] = useState(0)
  const [details, setDetails] = useState(null)
  const [loading, setLoading] = useState(true)
  const [failed, setFailed] = useState('')

  useEffect(() => {
    let active = true
    setLoading(true)
    setFailed('')
    async function load() {
      const list = []
      let result
      let nextPage = 0
      do {
        result = await api.accounts(nextPage)
        if (!active) return
        list.push(...result.content)
        nextPage = result.page + 1
      } while (!result.last)
      setAccounts(list)
      setSelected(id => list.find(item => item.id === id)?.id || list[0]?.id || '')
    }
    load().catch(error => {
      if (active) {
        setFailed(error.message)
        onError(error)
      }
    }).finally(() => {
      if (active) setLoading(false)
    })
    return () => { active = false }
  }, [revision, onError])

  useEffect(() => {
    if (!selected || loading || failed) return
    let active = true
    Promise.all([
      api.balance(selected),
      api.movements(selected, page, 5),
    ]).then(([balance, history]) => {
      if (active) setDetails({ id: selected, balance, history })
    }).catch(error => {
      if (active) {
        setFailed(error.message)
        onError(error)
      }
    })
    return () => { active = false }
  }, [selected, page, loading, failed, onError])

  function select(id) {
    setSelected(id)
    setPage(0)
  }

  function refresh(id = selected) {
    select(id)
    setDetails(null)
    setLoading(true)
    setRevision(value => value + 1)
  }

  const current = details?.id === selected ? details : null
  return {
    accounts, selected, select, refresh, failed, loading,
    balance: current?.balance,
    history: current?.history.page === page ? current.history : null,
    setPage,
  }
}
