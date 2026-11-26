import React, { useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { api, problem } from './api';
import { Alert, businessDate, Facts, Heading, human, money, Status, Table, useGet } from './shared';

export const productColumns = [
  ['Code', 'code'], ['Product', 'name'], ['Type', 'type'], ['Term', p => `${p.termMonths} months`],
  ['Sum insured', p => money(p.sumInsured)], ['Frequency', p => human(p.frequency)], ['Installment premium', p => money(p.premium)]
];
export const policyLink = p => <Link to={`/policies/${encodeURIComponent(p.number)}`}>{p.number}</Link>;
export function Dashboard({ me }) {
  const policies = useGet('/policies'), products = useGet('/products');
  return <><Heading tag="Member overview" title={`Welcome, ${me.name}`}>Manage your policies and discover available cover.</Heading>
    <section><h2>Your policies</h2><Status state={policies}>{rows => <Table label="Your policies" rows={rows} empty="You don’t have a policy yet. Explore the catalog below." columns={[
      ['Policy number', policyLink], ...productColumns.slice(1), ['Start', 'startDate'], ['Maturity', 'maturityDate'], ['Coverage', 'coverageStatus']
    ]}/>}</Status></section>
    <section><div className="section-head"><h2>Available products</h2><Link to="/recommendations">Get recommendations →</Link></div>
    <Status state={products}>{rows => <Table rows={rows} label="Available products" empty="No additional products available." columns={[
      ...productColumns, ['Action', p => <Link to={`/register/${p.id}`}>Register</Link>]
    ]}/>}</Status></section></>;
}
export function Registration({ me }) {
  const { id } = useParams(), [params] = useSearchParams();
  const products = useGet('/products');
  return <><Heading tag="New policy" title="Policy registration">Review your details and preview the policy before confirming.</Heading>
    <Status state={products}>{rows => {
      const product = rows.find(p => String(p.id) === id);
      return product ? <RegisterForm key={`${id}:${params}`} me={me} product={product} source={params.get('item')}/> :
        <section><Alert>This product is no longer available for registration.</Alert><Link to="/">Return to overview</Link></section>;
    }}</Status></>;
}
function RegisterForm({ me, product:p, source }) {
  const [date, setDate] = useState(businessDate), [quote, setQuote] = useState(null), [issued, setIssued] = useState(null);
  const [busy, setBusy] = useState(false), [error, setError] = useState('');
  const body = { productId: p.id, startDate: date, ...(source && { recommendationItemId: Number(source) }) };
  async function submit(e) {
    e.preventDefault(); setBusy(true); setError('');
    try {
      if (quote) setIssued((await api.post('/policies', body)).data);
      else setQuote((await api.post('/policies/preview', body)).data);
    } catch (err) { setError(problem(err)); } finally { setBusy(false); }
  }
  if (issued) return <section><span className="eyebrow">Confirmation</span><h2>Policy registered</h2><p>Your policy number is {policyLink(issued)}.</p><Link to="/">Return to overview</Link></section>;
  return <><section><h2>Policyholder</h2><Facts values={[['Name', me.name], ['Date of birth', me.dob], ['Phone', me.phone], ['Email', me.email]]}/></section>
    <section><h2>{p.name}</h2><Facts values={productColumns.filter(([k]) => k !== 'Product').map(([k,f]) => [k, typeof f === 'string' ? p[f] : f(p)])}/>
    <form onSubmit={submit}><label>Policy start date<input required type="date" value={date} disabled={busy} onChange={e => { setDate(e.target.value); setQuote(null); setError(''); }}/></label>
    {quote && <div className="inset"><h3>Policy preview</h3><Facts values={[['Maturity date', quote.maturityDate], ['Installments', quote.installmentCount], ['Total base premium', money(quote.totalBasePremium)]]}/></div>}
    <Alert>{error}</Alert><button disabled={busy}>{busy ? 'Processing…' : quote ? 'Confirm registration' : 'Preview policy'}</button></form></section></>;
}
