import React, { useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { api, problem } from './api';
import { Alert, Facts, Heading, human, money, Status, Table, useGet } from './shared';

const receipts = [['Reference','reference'],['Installment','sequence'],['Payment date','date'],['Method',p=>human(p.method)],
  ['Payment',p=>money(p.amount)],['Principal',p=>money(p.principal)],['Penalty',p=>money(p.penalty)]];

export function Billing() {
  const { number } = useParams();
  return <Account key={number} number={number}/>;
}
function Account({ number }) {
  const base = `/policies/${encodeURIComponent(number)}`;
  const [revision, refresh] = useState(0), [posted, setPosted] = useState(null);
  const policy = useGet(base,revision), installments = useGet(`${base}/installments`,revision), history = useGet(`${base}/payments`,revision);
  return <><Heading tag="Premium account" title={`Policy ${number}`}>Review your schedule, record payments and check transaction history.</Heading>
    <Link to="/search">Find another policy →</Link>
    <section><h2>Policy summary</h2><Status state={policy}>{p=><Facts values={[
      ['Policyholder',p.customerName],['Product',p.name],['Type',p.type],['Term',`${p.termMonths} months`],['Start',p.startDate],['Maturity',p.maturityDate],
      ['Coverage',p.coverageStatus],['Payment status',human(p.paymentStatus)],['Total base premium',money(p.totalBasePremium)],
      ['Principal paid',money(p.principalPaid)],['Principal remaining',money(p.principalRemaining)],['Penalty remaining',money(p.penaltyRemaining)],['Total outstanding',money(p.totalOutstanding)]
    ]}/>}</Status></section>
    {posted && <section className="confirmation" role="status"><h2>Payment recorded</h2><Table label="Payment receipt" rows={posted} columns={receipts}/></section>}
    <section><h2>Installment schedule</h2><p>Select installments to record a payment. This does not transfer funds.</p>
      <Status state={installments}>{rows=><PayForm rows={rows} base={base} onPosted={r=>{setPosted(r); refresh(v=>v+1);}}/>}</Status></section>
    <section><h2>Payment history</h2><Status state={history}>{rows=><Table label="Payment history" rows={rows} columns={receipts} empty="No payments have been recorded."/>}</Status></section></>;
}
export function PayForm({ rows, base, onPosted }) {
  const [amounts, setAmounts] = useState({}), [method,setMethod] = useState('UPI'), [busy,setBusy] = useState(false), [error,setError] = useState('');
  const retry = useRef(null);
  const selected = r => Object.hasOwn(amounts,r.id);
  const toggle = r => {
    const next = {...amounts};
    if (selected(r)) delete next[r.id]; else next[r.id] = r.outstanding;
    setAmounts(next);
  };
  async function post(e) {
    e.preventDefault();
    const items = rows.filter(selected).map(r=>({installmentId:r.id, amount:amounts[r.id]}));
    if (!items.length) return;
    const body = {method,items}, fingerprint = JSON.stringify(body);
    if (retry.current?.fingerprint !== fingerprint) retry.current = {fingerprint,key:crypto.randomUUID()};
    setBusy(true); setError('');
    try {
      const response = await api.post(`${base}/payments`,body,{headers:{'Idempotency-Key':retry.current.key}});
      retry.current = null; setAmounts({}); onPosted(response.data);
    } catch (e) { setError(e.response ? problem(e) : 'Payment not confirmed. Retry without changing the details to check the same request.'); }
    finally { setBusy(false); }
  }
  return <form onSubmit={post}><Table label="Installments" rows={rows} empty="No installments on this policy." columns={[
    ['Select',r=><input type="checkbox" aria-label={`Select installment ${r.sequence}`} checked={selected(r)} disabled={busy || r.status === 'PAID'} onChange={()=>toggle(r)}/>],
    ['No.','sequence'],['Due','dueDate'],['Grace end','graceEnd'],['Premium',r=>money(r.premium)],['Principal paid',r=>money(r.principalPaid)],
    ['Principal remaining',r=>money(r.principalRemaining)],['Penalty assessed',r=>money(r.penaltyAssessed)],['Penalty remaining',r=>money(r.penaltyRemaining)],
    ['Outstanding',r=>money(r.outstanding)],['Status',r=>human(r.status)],
    ['Payment amount',r=>selected(r) ? <input type="number" required aria-label={`Amount for installment ${r.sequence}`} min="0.01" step="0.01" max={r.outstanding} value={amounts[r.id]} disabled={busy} onChange={e=>setAmounts({...amounts,[r.id]:e.target.value})}/> : '—']
  ]}/><div className="fields"><label>Payment method<select value={method} disabled={busy} onChange={e=>setMethod(e.target.value)}>{['UPI','CASH','CARD','BANK_TRANSFER','NET_BANKING'].map(v=><option key={v} value={v}>{human(v)}</option>)}</select></label>
    <button disabled={busy || !Object.keys(amounts).length}>{busy ? 'Recording…' : 'Record payment'}</button></div><Alert>{error}</Alert></form>;
}
