import React, { useEffect, useId, useRef, useState } from 'react'
import api from '../../services/apiClient'
import styles from './Booking.module.css'

export default function AddressField({ label, letter, value, token, onChange, onFocus, disabled, inputRef }) {
  const id = useId()
  const [open, setOpen] = useState(false)
  const [results, setResults] = useState(null)
  const [index, setIndex] = useState(-1)
  const list = useRef(null)
  const text = value?.address ?? ''
  const query = open && value?.latitude == null ? text.trim() : ''
  const current = results?.query === query ? results : null
  const matches = current?.items ?? []

  useEffect(() => {
    if (query.length < 3) return
    const controller = new AbortController()
    const { signal } = controller
    const timer = setTimeout(async () => {
      try {
        const items = await api('orders/locations/autocomplete?text=' + encodeURIComponent(query),
          token, null, signal)
        if (!signal.aborted) setResults({ query, items, message: items.length ? '' : 'No matches in Manhattan.' })
      } catch (error) {
        if (!signal.aborted) setResults({ query, message: error.code === 429
          ? 'Please wait a moment and try again.' : 'Search unavailable. Try Shuffle.' })
      }
    }, 450)
    return () => { clearTimeout(timer); controller.abort() }
  }, [query, token])

  function edit(address) {
    setResults(null)
    setIndex(-1)
    setOpen(true)
    onChange(address ? { address } : null)
  }

  function choose(stop) {
    setOpen(false)
    inputRef.current.blur()
    onChange(stop)
  }

  function keyDown(event) {
    if (event.key === 'Escape') {
      setOpen(false)
      setIndex(-1)
      return
    }
    if (!matches.length) return
    if (event.key === 'Enter' && index >= 0) {
      event.preventDefault()
      choose(matches[index])
    } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault()
      const next = event.key === 'ArrowDown' ? (index + 1) % matches.length
        : index <= 0 ? matches.length - 1 : index - 1
      setIndex(next)
      list.current.children[next].scrollIntoView({ block: 'nearest' })
    }
  }

  return <div className={styles.field}>
    <span className={styles.badge} aria-hidden="true">{letter}</span>
    <div className={styles.entry}>
      <label htmlFor={id}>{label}</label>
      <input id={id} ref={inputRef} role="combobox" autoComplete="off" aria-autocomplete="list"
        aria-expanded={!!matches.length} aria-controls={matches.length ? id + '-list' : undefined}
        aria-activedescendant={matches[index] ? id + '-' + index : undefined}
        maxLength={150} placeholder="Search an address" value={text} disabled={disabled}
        onChange={event => edit(event.target.value)} onKeyDown={keyDown}
        onFocus={() => { setOpen(true); onFocus() }}
        onClick={() => setOpen(true)}
        onBlur={() => { setOpen(false); setIndex(-1) }} />
    </div>
    {text && <button className={styles.clear} aria-label={'Clear ' + label} disabled={disabled}
      onClick={() => { edit(''); inputRef.current.focus() }}>×</button>}
    {query.length >= 3 && <div className={styles.results}>
      {matches.length ? <ul ref={list} id={id + '-list'} role="listbox" aria-label={label + ' suggestions'}>
        {matches.map((stop, i) => <li key={i} id={id + '-' + i} role="option"
          aria-selected={i === index} onMouseDown={e => e.preventDefault()}
          onClick={() => choose(stop)}>{stop.address}</li>)}
      </ul> : <div role="status">{current?.message || 'Searching…'}</div>}
      <a href="https://www.geoapify.com/" target="_blank" rel="noreferrer"
        onMouseDown={e => e.preventDefault()}>Powered by Geoapify</a>
    </div>}
  </div>
}
