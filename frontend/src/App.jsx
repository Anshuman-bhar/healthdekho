import React, { useEffect, useState } from 'react';
import { Navigate, NavLink, Route, Routes } from 'react-router-dom';
import { api, setToken } from './api';
import { Alert } from './shared';
import { Dashboard, Registration } from './Discover';
import { Recommendations, SavedRecommendations } from './Recommendations';
import { Billing } from './Billing';
import { Search } from './Search';

export function Brand() {
  return <span className="brand"><span className="mark" aria-hidden="true">✚</span>HealthDekho</span>;
}
function Login({ onLogin, expired }) {
  const [busy, setBusy] = useState(false), [error, setError] = useState('');
  async function submit(e) {
    e.preventDefault();
    const form = new FormData(e.currentTarget);
    setBusy(true); setError('');
    try {
      const { data } = await api.post('/auth/login', { email: form.get('email').trim(), password: form.get('password') });
      setToken(data.token);
      onLogin((await api.get('/me')).data);
    } catch (err) {
      setToken(null);
      setError(err.response?.status === 401 ? 'Email or password was not accepted.' : 'Unable to sign in. Please try again.');
    } finally { setBusy(false); }
  }
  return <main className="login"><section className="intro"><Brand/><div><span className="eyebrow">Member services</span>
    <h1>Your policies,<br/>in one place.</h1><p>Review your cover, explore products and keep track of every premium.</p></div>
    <small>HealthDekho · Customer portal</small></section>
    <section className="login-form"><span className="eyebrow">Member access</span><h2>Welcome back</h2><p>Sign in with your registered email address.</p>
      <Alert>{error || (expired && 'Your session expired. Sign in again.')}</Alert>
      <form onSubmit={submit}><label>Email address<input autoComplete="username" name="email" type="email" required/></label>
      <label>Password<input autoComplete="current-password" name="password" type="password" required/></label>
      <button disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button></form></section></main>;
}
export default function App() {
  const [me, setMe] = useState(null), [expired, setExpired] = useState(false);
  useEffect(() => {
    const end = () => { setMe(null); setExpired(true); };
    window.addEventListener('session-expired', end);
    return () => window.removeEventListener('session-expired', end);
  }, []);
  if (!me) return <Routes><Route path="/login" element={<Login expired={expired} onLogin={p => { setExpired(false); setMe(p); }}/>}/>
    <Route path="*" element={<Navigate to="/login" replace/>}/></Routes>;
  return <><header className="top"><Brand/><nav aria-label="Member navigation">
    <NavLink to="/" end>Overview</NavLink><NavLink to="/recommendations">Recommendations</NavLink><NavLink to="/search">Policy search</NavLink>
    </nav><button className="quiet" onClick={() => { setToken(null); setMe(null); }}>Sign out</button></header>
    <main className="workspace"><Routes>
      <Route path="/" element={<Dashboard me={me}/>}/><Route path="/register/:id" element={<Registration me={me}/>}/>
      <Route path="/recommendations" element={<Recommendations me={me}/>}/>
      <Route path="/recommendations/:id" element={<SavedRecommendations/>}/>
      <Route path="/policies/:number" element={<Billing/>}/><Route path="/search" element={<Search/>}/>
      <Route path="*" element={<Navigate to="/" replace/>}/></Routes></main></>;
}
