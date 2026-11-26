import React, { useState } from 'react';
import { api, problem } from './api';
import { policyLink } from './Discover';
import { Alert, Heading, money, Table } from './shared';

const modes = { number:'Policy number', name:'Customer name', both:'Policy number and date of birth' };
export function Search() {
  const [mode, setMode] = useState('number'), [result, setResult] = useState(null), [criteria, setCriteria] = useState(null);
  const [error, setError] = useState(''), [busy, setBusy] = useState(false);
  async function load(params, page) {
    setBusy(true); setError(''); setResult(null);
    try { setResult((await api.get('/policies/search', {params:{ ...params, page, size:10 }})).data); }
    catch (e) { setError(problem(e)); } finally { setBusy(false); }
  }
  function submit(e) {
    e.preventDefault();
    const values = Object.fromEntries([...new FormData(e.currentTarget)].map(([k,v]) => [k,v.trim()]));
    if (!Object.values(values).every(Boolean)) { setError('Enter all required search criteria.'); setResult(null); return; }
    setCriteria(values); load(values, 0);
  }
  return <><Heading tag="Policy records" title="Search your policies">Search by exact policy number, customer name or policy number with date of birth.</Heading>
    <section><form onSubmit={submit}><div className="fields"><label>Search by<select value={mode} disabled={busy} onChange={e => { setMode(e.target.value); setResult(null); setError(''); }}>
      {Object.entries(modes).map(([k,v]) => <option key={k} value={k}>{v}</option>)}</select></label>
    {mode === 'name' ? <label key="name">Customer name<input required name="name"/></label> : <label key="number">Policy number<input required name="number"/></label>}
    {mode === 'both' && <label>Date of birth<input required type="date" name="dob"/></label>}</div>
    <button disabled={busy}>{busy ? 'Searching…' : 'Search'}</button><Alert>{error}</Alert></form></section>
    {result && <section><h2>Search results <small>({result.totalElements})</small></h2><Table label="Search results" rows={result.content} empty="No matching policies found." columns={[
      ['Policy number',policyLink],['Customer','customerName'],['DOB','dob'],['Product','name'],['Type','type'],['Start','startDate'],['Maturity','maturityDate'],
      ['Total base premium',p=>money(p.totalBasePremium)],['Payment status','paymentStatus'],['Principal paid',p=>money(p.principalPaid)],
      ['Principal remaining',p=>money(p.principalRemaining)],['Penalty remaining',p=>money(p.penaltyRemaining)],['Total outstanding',p=>money(p.totalOutstanding)]
    ]}/>{result.totalPages > 1 && <div className="actions"><button disabled={result.number===0} onClick={()=>load(criteria,result.number-1)}>Previous</button>
    <span>Page {result.number+1} of {result.totalPages}</span><button disabled={result.number+1>=result.totalPages} onClick={()=>load(criteria,result.number+1)}>Next</button></div>}</section>}</>;
}
