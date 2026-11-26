import React, { useEffect, useState } from 'react';
import { api, problem } from './api';

export function useGet(path, revision = 0) {
  const [state, setState] = useState({});
  const key = `${path}:${revision}`;
  useEffect(() => {
    const c = new AbortController();
    api.get(path, { signal: c.signal }).then(r => {
      if (!c.signal.aborted) setState({ key, data: r.data });
    }).catch(e => { if (!c.signal.aborted) setState({ key, error: problem(e) }); });
    return () => c.abort();
  }, [path, key]);
  return state.key === key ? state : {};
}
export function Status({ state, children }) {
  if (state.error) return <Alert>{state.error}</Alert>;
  return state.data == null ? <p role="status">Loading…</p> : children(state.data);
}
export function Alert({ children }) { return children ? <p className="alert" role="alert">{children}</p> : null; }
export function Heading({ tag, title, children }) {
  return <header className="heading"><span className="eyebrow">{tag}</span><h1>{title}</h1>{children && <p>{children}</p>}</header>;
}
export function Table({ columns, rows, empty, label }) {
  if (!rows.length) return <p className="empty">{empty}</p>;
  return <div className="scroll" role="region" aria-label={label} tabIndex="0"><table aria-label={label}>
    <thead><tr>{columns.map(([title]) => <th key={title} scope="col">{title}</th>)}</tr></thead>
    <tbody>{rows.map((row, i) => <tr key={row.id ?? row.reference ?? row.number ?? i}>
      {columns.map(([title, field]) => <td key={title}>{typeof field === 'function' ? field(row) : row[field]}</td>)}
    </tr>)}</tbody></table></div>;
}
export const money = value => value == null ? '—' : `₹${String(value)}`;
export const human = value => value?.replaceAll('_', ' ').toLowerCase();
export const businessDate = () => new Intl.DateTimeFormat('en-CA', {
  timeZone: 'Asia/Kolkata', year: 'numeric', month: '2-digit', day: '2-digit'
}).format(new Date());
export function Facts({ values }) {
  return <dl className="facts">{values.map(([label, value]) =>
    <div key={label}><dt>{label}</dt><dd>{value ?? '—'}</dd></div>)}</dl>;
}
