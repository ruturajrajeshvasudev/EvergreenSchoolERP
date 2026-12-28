// USERS different people log in at the same moment, once each, without trying again. BACKGROUND other
// people already work in the system, to see what the login wave does to them.
import { common, login, person, work, home } from './lib.js';
import exec from 'k6/execution';
const users = Number(__ENV.USERS || 100), background = Number(__ENV.BACKGROUND || 0);
const scenarios = { spike: { executor: 'per-vu-iterations', vus: users, iterations: 1, maxDuration: '90s', exec: 'spike', startTime: background ? '40s' : '0s' } };
if (background) scenarios.background = { executor: 'ramping-vus', startVUs: 0, stages: [{ duration: '10s', target: background }, { duration: '80s', target: background }], gracefulStop: '5s', gracefulRampDown: '5s', exec: 'steady' };
export const options = { ...common, scenarios };
export function spike() { const p = person(999 - exec.scenario.iterationInTest); if (login(p)) home(p); }
let n;
export function steady() { if (n === undefined) n = exec.vu.idInTest % background; work(n); }
