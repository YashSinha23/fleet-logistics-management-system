import React, { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import Map from './Map'
import './style.css'

const labels = {PENDING:'Finding a driver', ASSIGNED:'Heading to pickup', IN_TRANSIT:'Out for delivery',
  DELIVERED:'Delivered', CANCELLED:'Cancelled'}
const sample = {
  pickup:{address:'Midtown pickup',latitude:40.758,longitude:-73.98},
  delivery:{address:'Empire State Building',latitude:40.7484,longitude:-73.9857}
}

async function api(path, token, body, signal) {
  const headers = token ? {Authorization:'Bearer ' + token} : {}
  if (body) headers['Content-Type'] = 'application/json'
  const res = await fetch('/api/v1/' + path, {method:body?'POST':'GET',headers,
    body:body ? JSON.stringify(body) : undefined, signal:signal ? AbortSignal.any([signal,AbortSignal.timeout(9000)]) : AbortSignal.timeout(9000)})
  if (!res.ok) {
    const messages = {400:'Check your email and password format.',401:token?'Session expired. Sign in again.':'Check your email and password.',
      403:'This account cannot perform that action.',404:'Order unavailable.',409:'That email is already registered.'}
    throw Object.assign(Error(messages[res.status] || 'Service unavailable. Check the Gateway and services.'), {code:res.status})
  }
  return res.json()
}

function Login({ onLogin }) {
  const [signup,setSignup] = useState(false), [busy,setBusy] = useState(false), [error,setError] = useState('')
  async function submit(event) {
    event.preventDefault()
    const credentials = Object.fromEntries(new FormData(event.currentTarget))
    setBusy(true)
    try {
      if (signup) await api('auth/register',null,credentials)
      onLogin((await api('auth/login',null,credentials)).accessToken)
    } catch (err) { setError(err.message); setBusy(false) }
  }
  return <form onSubmit={submit}>
    <small>MANHATTAN · NEW YORK</small>
    <h1>Track a delivery</h1>
    <p>Follow your simulated parcel from pickup to your door.</p>
    <label>Email<input type="email" name="email" autoComplete="email" required/></label>
    <label>Password<input type="password" name="password" autoComplete={signup?'new-password':'current-password'} required/></label>
    <button disabled={busy}>{signup?'Create account':'Sign in'}</button>
    <button type="button" className="link" disabled={busy} onClick={()=>{setSignup(!signup);setError('')}}>
      {signup?'Already registered? Sign in':'Create a customer account'}</button>
    {error && <p role="alert">{error}</p>}
  </form>
}

function Dashboard({token,logout}) {
  const [orders,setOrders] = useState([]), [id,setId] = useState(''), [view,setView] = useState(null)
  const [error,setError] = useState(''), [busy,setBusy] = useState(true), [page,setPage] = useState(0)
  const [issue,setIssue] = useState('')
  useEffect(()=>{
    const c = new AbortController()
    setBusy(true)
    api('orders?size=20&page='+page,token,null,c.signal).then(rows=>{
      setOrders(rows);setId(rows[0]?.id || '');setError('')
    }).catch(e=>{if(!c.signal.aborted)setError(e.message)}).finally(()=>{if(!c.signal.aborted)setBusy(false)})
    return ()=>c.abort()
  },[token,page])
  useEffect(()=>{
    setView(null); setIssue('')
    if(!id) return
    const c = new AbortController()
    let timer
    async function poll() {
      const start = Date.now()
      try {
        const data = await api('tracking/'+id,token,null,c.signal)
        if(c.signal.aborted) return
        setView(data);setIssue('')
        if(['DELIVERED','CANCELLED'].includes(data.order.status)) return
      } catch(e) {
        if(c.signal.aborted) return
        if([401,403,404].includes(e.code)) {setView(null);setIssue(e.message);return}
        setIssue('Updates paused. Retrying…')
      }
      timer = setTimeout(poll,Math.max(1000,5000-(Date.now()-start)))
    }
    poll()
    return ()=>{c.abort();clearTimeout(timer)}
  },[id,token])
  async function create() {
    setBusy(true);setError('')
    try {
      const item = await api('orders',token,sample)
      setOrders(old=>[item,...old]);setId(item.id)
    } catch(e) {setError(e.message)}
    finally {setBusy(false)}
  }
  const order = view?.order.id === id ? view.order : orders.find(o=>o.id===id)
  const trip = view?.order.id === id ? view.trip : null
  const done = order?.status === 'DELIVERED'
  return <>
    <aside>
      <div className="line"><small>YOUR DELIVERIES</small><button className="link" onClick={logout}>Sign out</button></div>
      {!!orders.length && <select aria-label="Select order" value={id} onChange={e=>setId(e.target.value)}>
        {orders.map(o=><option key={o.id} value={o.id}>#{o.id.slice(0,8)} · {o.delivery.address}</option>)}
      </select>}
      {(page>0 || orders.length>=20) && <div className="line">
        <button className="link" disabled={busy||!page} onClick={()=>setPage(page-1)}>Newer</button>
        <button className="link" disabled={busy||orders.length<20} onClick={()=>setPage(page+1)}>Older</button></div>}
      {order ? <>
        <h1 aria-live="polite">{labels[order.status]}</h1>
        <p>{trip ? (trip.roadMeters/1000).toFixed(2)+' km by road · '+(done?'Final position':'5 s updates') :
          ({PENDING:'Waiting for an available driver.',DELIVERED:'Route history unavailable.',CANCELLED:'This trip was cancelled.'}[order.status] || 'Waiting for the simulated route…')}</p>
        <div className="stops">{['pickup','delivery'].map((key,i)=><div className="stop" key={key}>
          <b className={key}>{i?'B':'A'}</b><div><small>{key.toUpperCase()}</small><div>{order[key].address}</div></div>
        </div>)}</div>
        {trip && <p className="time">Last position · {new Date(trip.observedAt).toLocaleTimeString()}</p>}
      </> : <h1>{busy?'Loading…':'No deliveries here'}</h1>}
      {(error||issue) && <p role="alert">{error||issue}</p>}
      {!page && <div className="sample"><small>SIMULATED DELIVERY</small><p>Midtown → Empire State Building</p>
        <button disabled={busy} onClick={create}>Create sample order</button></div>}
    </aside>
    <Map order={order} trip={trip}/>
  </>
}

function App() {
  const [token,setToken] = useState(null)
  return <main>
    <header><strong><i>↗</i> Fleet</strong><span>MANHATTAN <em>Simulation</em></span></header>
    <article>{token?<Dashboard token={token} logout={()=>setToken(null)}/>:<><aside><Login onLogin={setToken}/></aside><Map/></>}</article>
  </main>
}
createRoot(document.getElementById('root')).render(<App/>)
