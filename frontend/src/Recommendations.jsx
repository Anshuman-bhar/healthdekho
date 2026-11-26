import React, { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api, problem } from './api';
import { Alert, businessDate, Heading, Status, Table, useGet } from './shared';
import { productColumns } from './Discover';

export function Recommendations({ me }) {
  const [result, setResult] = useState(null), [busy, setBusy] = useState(false), [error, setError] = useState('');
  async function submit(e) {
    e.preventDefault(); const body = {};
    for (const [key, value] of new FormData(e.currentTarget)) {
      if (value.trim()) body[key] = key === 'preferredTermMonths' ? Number(value) : value.trim();
    }
    setBusy(true); setError(''); setResult(null);
    try { setResult((await api.post('/recommendations', body)).data); }
    catch (err) { setError(err.response?.status === 503 ? 'Recommendations are unavailable right now. You can still browse available products.' : problem(err)); }
    finally { setBusy(false); }
  }
  return <><Heading tag="Product discovery" title="Recommendations">Explore eligible products using your age and preferences.</Heading>
    <section><h2>Your preferences</h2><form onSubmit={submit}><div className="fields">
    <label>Date of birth<input type="date" name="dob" defaultValue={me.dob} max={businessDate()}/></label>
    <label>Preferred term (months)<input type="number" name="preferredTermMonths" min="1" max="1200" placeholder="Any term"/></label>
    <label>Product type<select name="type"><option value="">Any type</option>{['TERM','HEALTH','SAVINGS'].map(t => <option key={t}>{t}</option>)}</select></label></div>
    <label>Goals or preferences<textarea name="goals" maxLength="240" placeholder="For example, savings or family protection. Do not include personal details."/></label>
    <Alert>{error}</Alert><div className="actions"><button disabled={busy}>{busy ? 'Finding matches…' : 'Find recommendations'}</button><Link to="/">Browse catalog</Link></div></form></section>
    {result && <Results result={result} showLink/>}</>;
}
function Results({result,showLink}) {
  return <section><h2>Recommended products</h2><Table label="Recommended products" rows={result.items} empty="No eligible matches. Try different preferences or browse the catalog." columns={[
      ['Rank','rank'], ...productColumns, ['Reason','rationale'], ['Suitability','suitability'],
      ['Action', i => i.selected ? 'Registered' : <Link to={`/register/${i.productId}?item=${i.id}`}>Register</Link>]
    ]}/>{showLink && result.id && <Link to={`/recommendations/${result.id}`}>Open saved result #{result.id}</Link>}</section>;
}
export function SavedRecommendations() {
  const {id} = useParams(), state = useGet(`/recommendations/${encodeURIComponent(id)}`);
  return <><Heading tag="Product discovery" title="Saved recommendation"/><Link to="/recommendations">Request new recommendations</Link>
    <Status state={state}>{result => <Results result={result}/>}</Status></>;
}
