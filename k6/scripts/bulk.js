// The heavy work of a school day at once: class attendance of all 600 classes, marks of whole classes,
// attendance of all staff, fees for whole classes, and result lists. USERS people, 1-2 s between two actions.
import { common, abort, person, login, api, takeClassAttendance, enterMarks, saveStaffAttendance, rnd, pick, think, getSession, ORDER } from './lib.js';
import exec from 'k6/execution';
const users = Number(__ENV.USERS || 150);
export const options = { ...common, thresholds: abort, scenarios: { bulk: { executor: 'ramping-vus', startVUs: 0, stages: [{ duration: '15s', target: users }, { duration: __ENV.HOLD || '75s', target: users }], gracefulRampDown: '5s', gracefulStop: '10s' } } };
const S = (p) => `/school/${p.s}`;
const work = {
  teacher: (p) => {
    const x = Math.random();
    if (x < 0.45 && p.ownClass) takeClassAttendance(p, p.ownClass, false);
    else if (x < 0.85) enterMarks(p);
    else if (p.ownClass) api('GET', '/exams/school/{id}/{exam}/classes/{class}/results', `/api/v1/exams${S(p)}/${p.s * 10 + 1}/classes/${p.ownClass}/results`);
  },
  hr: (p) => { if (Math.random() < 0.6) saveStaffAttendance(p, Array.from({ length: 69 }, (_, i) => p.s * 1000 + i + 1)); else api('GET', '/hrms/school/{id}/attendance/report', `/api/v1/hrms${S(p)}/attendance/report?size=100`); },
  accountant: (p) => {
    const c = rnd(0, 29);
    api('POST', '/fees/school/{id}/assignments', `/api/v1/fees${S(p)}/assignments`, { studentIds: Array.from({ length: 40 }, (_, i) => p.s * 10000 + c * 40 + i + 1), academicYearId: p.s, feeStructureId: (p.s * 100 + c + 1) * 10 + 2 });
    api('GET', '/fees/school/{id}/students', `/api/v1/fees${S(p)}/students?size=100&page=${rnd(0, 11)}`);
  },
  super: (p) => { api('GET', '/exams/school/{id}/{exam}', `/api/v1/exams${S(p)}/${p.s * 10 + 2}`); api('GET', '/promotions/school/{id}/requests', `/api/v1/promotions${S(p)}/requests`); },
  coordinator: (p) => { api('GET', '/students/school/{id}', `/api/v1/students${S(p)}?size=100&page=${rnd(0, 11)}`); },
};
work.registrar = work.coordinator;
export default function () {
  const p = person(exec.vu.idInTest - 1);
  if (!getSession() && !login(p)) { think(5, 6); return; }
  work[p.role](p); think(1, 2);
}
