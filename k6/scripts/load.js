// Realistic use by USERS people at the same time: RAMP to log in, then HOLD.
import { common, abort, work } from './lib.js';
import exec from 'k6/execution';
const users = Number(__ENV.USERS || 10);
export const options = { ...common, thresholds: abort, scenarios: { load: { executor: 'ramping-vus', startVUs: 0, gracefulRampDown: '5s', gracefulStop: '10s',
  stages: [{ duration: __ENV.RAMP || '15s', target: users }, { duration: __ENV.HOLD || '120s', target: users }] } } };
export default function () { work(exec.vu.idInTest - 1); }
