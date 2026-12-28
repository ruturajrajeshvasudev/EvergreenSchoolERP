// One user of every role opens every page once. Every answer must be right.
import { common, person, login, home, allPages, refresh, ORDER, api } from './lib.js';
export const options = { ...common, scenarios: { smoke: { executor: 'per-vu-iterations', vus: 6, iterations: 2, maxDuration: '60s' } }, thresholds: { checks: ['rate==1'], http_req_failed: ['rate==0'] } };
export function setup() { const r = ORDER.slice(0, 20).map((k, i) => `${i}:${person(i).role}`); console.log(r.join(' ')); }
let p;
export default function () {
  if (!p) { const seen = {}; for (let i = 0; i < 50; i++) { const q = person(i); if (!seen[q.role]) { seen[q.role] = q; } } p = Object.values(seen)[__VU - 1]; login(p); }
  home(p); allPages(p); refresh(); api('GET', '/api/auth/me', '/api/auth/me');
}
