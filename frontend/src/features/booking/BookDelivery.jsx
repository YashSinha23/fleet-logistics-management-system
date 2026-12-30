import React, { useEffect, useMemo, useRef, useState } from 'react'
import DeliverySheet from '../../pages/Customer/DeliverySheet'
import { ProfilePrompt } from '../profile/Profile'
import api from '../../services/apiClient'
import DeliveryDetails from './DeliveryDetails'
import DeliveryReview from './DeliveryReview'
import { requestQuote, useQuote } from './useQuote'
import { miles, money } from './quote'
import { reconcileDetails } from './bookingDraft'
import AddressField from './AddressField'
import { usePinMove } from './usePinMove'
import { confirmed, usePreview } from './usePreview'
import styles from './Booking.module.css'

export default function BookDelivery({ token, account, draft, setDraft, submission }) {
  const { locations = {}, details = {}, step = 'locations' } = draft
  const selecting = step === 'locations'
  const reviewing = step === 'review'
  const nameRef = useRef(null)
  const [invalid, setInvalid] = useState(false)
  const [prompt, setPrompt] = useState(false)
  const [completed, setCompleted] = useState(false)
  const { busy, error: submitError } = submission
  const [shuffling, setShuffling] = useState(false)
  const [error, setError] = useState('')
  const active = useRef(true)
  const shuffleRequest = useRef(null)
  const pickupInput = useRef(null)
  const deliveryInput = useRef(null)
  const autoExpanded = useRef(false)
  const { pickup, delivery, route, loading, message, retry, acceptRoute } = usePreview(token, locations)
  const booking = useMemo(() => ({ pickup, delivery, route }), [pickup, delivery, route])
  const review = useQuote(token, draft, reviewing && !!route)
  const { quote, pending, error: quoteError } = review
  const editing = !selecting && !quote
  const pins = usePinMove(token, locations, movePin, busy || shuffling || loading || prompt || pending)
  const locked = busy || shuffling || pins.moving || !!pending

  useEffect(() => {
    active.current = true
    return () => { active.current = false; shuffleRequest.current?.abort() }
  }, [])

  useEffect(() => {
    if ((quoteError || submitError)?.reason === 'PROFILE_INCOMPLETE') {
      account.markIncomplete()
      setPrompt(true)
    }
  }, [quoteError, submitError])

  function changeDetails(next) {
    setInvalid(false)
    setError('')
    setDraft({ ...draft, step: 'details', details: next })
  }

  function goTo(step) {
    autoExpanded.current = false
    setError('')
    setInvalid(false)
    setDraft({ ...draft, step })
  }

  function update(pair, swapped = false) {
    const next = swapped ? { ...details, pickup: details.delivery, delivery: details.pickup }
      : reconcileDetails(details, pair)
    if (!next) return false
    setError('')
    setCompleted(false)
    setDraft({ ...draft, locations: pair, details: next })
    return true
  }

  async function movePin(pair, route, signal) {
    const next = reconcileDetails(details, pair)
    if (!next) return false
    const candidate = { ...draft, locations: pair, details: next }
    if (reviewing && route) {
      const data = await requestQuote(token, candidate, signal)
      if (signal.aborted) return false
      review.acceptQuote(candidate, data)
    }
    if (route) acceptRoute(pair, route)
    setError('')
    setCompleted(false)
    setDraft(candidate)
    return true
  }

  async function shuffle() {
    autoExpanded.current = false
    setShuffling(true)
    setError('')
    const controller = new AbortController()
    shuffleRequest.current = controller
    try {
      const pair = await api('orders/locations/shuffle', token, null, controller.signal)
      if (active.current) update(pair)
    } catch {
      if (active.current) setError('Couldn’t shuffle locations. Try again.')
    } finally {
      if (active.current) setShuffling(false)
    }
  }

  function create() {
    if (!route || locked) return
    setCompleted(false)
    setError('')
    if (!account.profile?.profileComplete) {
      setPrompt(true)
      return
    }
    if (selecting) {
      goTo('details')
      return
    }
    if (details.type === 'OTHER' && !details.name?.trim()) {
      setInvalid(true)
      nameRef.current?.focus()
      return
    }
    if (!reviewing) {
      goTo('review')
      return
    }
    if (quoteError) {
      review.retry()
      return
    }
    if (quote) submission.submit(review.request)
  }

  const bookingError = submitError && submitError.reason !== 'PROFILE_INCOMPLETE'
    ? submitError.code === 400 ? 'Check both delivery locations.' : 'Booking failed. Check My Orders before retrying.'
    : ''

  const shuffleButton = <button className={styles.shuffle} disabled={locked} onClick={shuffle}>
    <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M3 6h2c6 0 8 12 14 12h2m-3-3 3 3-3 3M3 18h2c2 0 3-1 5-3m4-6c2-2 3-3 5-3h2m-3-3 3 3-3 3"/>
    </svg>{shuffling ? 'Shuffling…' : 'Shuffle'}
  </button>

  const previous = quote ? 'details' : 'locations'
  const action = pins.moving ? 'Updating stop…' : busy ? 'Booking delivery…' : loading ? 'Calculating route…'
    : pending ? 'Calculating quote…' : quoteError ? 'Retry quote' : quote ? 'Book delivery'
    : selecting ? 'Continue' : 'Review delivery'

  return <>
    <DeliverySheet step={step} pins={pins} booking={booking} onSheetToggle={() => { autoExpanded.current = false }} heading={<>
      <div className={styles.heading}>
        {!selecting && <button className={styles.back} disabled={locked} aria-label={'Back to ' + previous}
          onClick={() => goTo(previous)}>←</button>}
        <h1>{quote ? 'Review delivery' : editing ? 'Delivery details' : 'Book a delivery'}</h1>
        {selecting && <div className={styles.mobile}>{shuffleButton}</div>}
      </div>
      <div className={styles.progress}>
        {!selecting ? <button disabled={locked} onClick={() => goTo('locations')}>✓ Locations</button>
          : <strong aria-current="step">1 · Locations</strong>}
        <i aria-hidden="true" />
        {quote ? <button disabled={locked} onClick={() => goTo('details')}>✓ Details</button>
          : editing ? <strong aria-current="step">2 · Details</strong> : <span>2 · Details</span>}
        <i aria-hidden="true" />
        {quote ? <strong aria-current="step">3 · Review</strong> : <span>3 · Review</span>}
      </div>
    </>} footer={<div className={styles.footer} data-sheet-footer>
      {quoteError && <div role="alert" className={styles.problem}>
        {quoteError.code === 422 ? 'No driving route. Edit your locations and try again.'
          : quoteError.code === 400 ? 'Check your stops and delivery details.'
          : quoteError.reason === 'PROFILE_INCOMPLETE' ? 'Complete your profile to get a quote.'
          : 'Couldn’t calculate your quote. Your details are saved.'}
      </div>}
      {bookingError && <div role="alert" className={styles.problem}>{bookingError}</div>}
      {quote && !pins.moving && !account.loadError &&
        <span className={styles.amount} id="booking-total">Total {money(quote.pricing.totalCents)}</span>}
      {account.loadError ? <button onClick={account.retry}>Retry loading profile</button> :
        <button aria-describedby={quote && !pins.moving ? 'booking-total' : undefined}
          disabled={locked || !route || !account.profile || account.saving} onClick={create}>
          {action}
        </button>}
    </div>}>
      {({ view, setView }) => {
        function focus() {
          if (view === 'split' && matchMedia('(max-width: 750px)').matches) {
            autoExpanded.current = true
            setView('stats')
          }
        }
        function change(key, stop) {
          if (!update({ ...locations, [key]: stop })) return
          if (!confirmed(stop)) return
          if (key === 'pickup' && !delivery) deliveryInput.current.focus()
          else if (key === 'delivery' && !pickup) pickupInput.current.focus()
          else if (autoExpanded.current) {
            setView('split')
            autoExpanded.current = false
          }
        }
        return <div className={styles.form}>
          {quote ? <DeliveryReview quote={quote} goTo={goTo} locked={locked} />
            : editing ? <DeliveryDetails sender={account.profile?.fullName} locations={locations} details={details}
            change={changeDetails} disabled={busy || pins.moving} invalid={invalid} nameRef={nameRef} onFocus={focus} /> : <>
            <div className={styles.stops}>
              <AddressField label="Pickup" letter="A" inputRef={pickupInput} token={token} value={locations.pickup}
                disabled={locked} onFocus={focus} onChange={stop => change('pickup', stop)} />
              <button aria-label="Swap locations" className={styles.swap} disabled={locked || !pickup || !delivery}
                onClick={() => update({ pickup: delivery, delivery: pickup }, true)}>⇅</button>
              <AddressField label="Drop-off" letter="B" inputRef={deliveryInput} token={token} value={locations.delivery}
                disabled={locked} onFocus={focus} onChange={stop => change('delivery', stop)} />
            </div>
            <div className={styles.desktop}>{shuffleButton}</div>
            {route && !pins.moving && <div className={styles.summary} role="status">
              <div>Distance<strong>{miles(route.distanceMeters)} mi</strong></div>
              <div>Drive time<strong>~{Math.max(1, Math.round(route.durationSeconds / 60))} min</strong></div>
            </div>}
            {!route && !loading && !message && <p>Choose two stops in Manhattan or try Shuffle.</p>}
          </>}
          {message && !pins.moving && <p role="alert">{message} {retry && <button className={styles.retry} disabled={locked} onClick={retry}>Retry</button>}</p>}
          {error && selecting && <p role="alert">{error}</p>}
          {completed && <p role="status">Profile saved. Check your details before booking.</p>}
        </div>
      }}
    </DeliverySheet>
    {prompt && <ProfilePrompt account={account} onCancel={() => setPrompt(false)}
      onSaved={() => { setPrompt(false); goTo('details'); setCompleted(true) }} />}
  </>
}
