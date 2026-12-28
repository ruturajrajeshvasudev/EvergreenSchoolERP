// Shared code of all load tests: settings, distinct users, login, and one realistic journey for each role.
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';

export const BASE = __ENV.BASE_URL || 'http://127.0.0.1:8099';
// Never the real backend (8081) or the proxy in front of it (80, 8080)
if (!/^http:\/\/127\.0\.0\.1:8099$/.test(BASE)) throw new Error('Only the test backend on port 8099 is allowed.');
const PASSWORD = __ENV.PERF_PASSWORD;
if (!PASSWORD) throw new Error('Set PERF_PASSWORD.');

export const loginOk = new Rate('login_ok');
export const refreshOk = new Rate('refresh_ok');
export const limited = new Counter('rate_limited_429');
export const journeyTime = new Trend('journey_requests_ms', true);

// Smaller result files, and less work for k6 on the same computer
export const common = {
  discardResponseBodies: true,
  noCookiesReset: true,
  systemTags: ['status', 'method', 'name', 'scenario', 'expected_response', 'error_code'],
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};
// Stops a run that is clearly overloaded
export const abort = {
  http_req_failed: [{ threshold: 'rate<0.10', abortOnFail: true, delayAbortEval: '20s' }],
  http_req_duration: [{ threshold: 'p(95)<8000', abortOnFail: true, delayAbortEval: '30s' }],
};

// 50 people of a school, in an order where also small runs have several roles. Staff numbers: 1-2 Super
// Admin, 3-5 HR, 6-9 accountant, 10-12 coordinator, 13-15 registrar, 16-69 teacher (see k6/seed/seed.sql).
const T = Array.from({ length: 35 }, (_, i) => 16 + i);
const OFFICE = [6, 3, 13, 1, 10, 7, 4, 14, 2, 11, 8, 5, 15, 12, 9];
export const ORDER = [];
for (let i = 0, t = 0, o = 0; ORDER.length < 50; i++) { ORDER.push(T[t++]); ORDER.push(T[t++]); if (o < 15) ORDER.push(OFFICE[o++]); if (i % 3 === 0 && t < 35) ORDER.push(T[t++]); if (t >= 35) while (o < 15) ORDER.push(OFFICE[o++]); }
const roleOf = (k) => (k < 3 ? 'super' : k < 6 ? 'hr' : k < 10 ? 'accountant' : k < 13 ? 'coordinator' : k < 16 ? 'registrar' : 'teacher');

// Virtual user number 0-999 -> one person, different for every number
export function person(n) {
  const j = n % 50, block = Math.floor(n / 50), s = ((j + block) % 20) + 1, k = ORDER[j];
  const p = { s, k, role: roleOf(k), id: s * 1000 + k, username: `s${s}u${k}` };
  if (p.role === 'teacher') {
    const t = k - 16;
    p.ownClass = t < 30 ? s * 100 + t + 1 : null; // class teacher of this class
    for (let sub = 0; sub < 6 && p.subjectId === undefined; sub++)
      for (let c = 0; c < 30; c++) if ((c + 9 * sub) % 54 === t) { p.classId = s * 100 + c + 1; p.subjectId = s * 1000 + c * 6 + sub + 1; p.c = c; break; }
  }
  return p;
}

export const rnd = (a, b) => a + Math.floor(Math.random() * (b - a + 1));
export const pick = (list) => list[rnd(0, list.length - 1)];
const chance = (percent) => Math.random() * 100 < percent;
export const today = () => new Date(Date.now() + 5.5 * 3600e3).toISOString().slice(0, 10);
const futureDay = () => { // a working day of 2027
  const d = new Date(Date.UTC(2027, 0, 4) + rnd(0, 140) * 864e5);
  if (d.getUTCDay() === 0) d.setUTCDate(d.getUTCDate() + 1);
  return d.toISOString().slice(0, 10);
};
const classStudents = (classId) => { const s = Math.floor(classId / 100), c = (classId % 100) - 1; return Array.from({ length: 40 }, (_, i) => s * 10000 + c * 40 + i + 1); };

// ---- login ----
let session = null;
export const getSession = () => session;
const json = { 'Content-Type': 'application/json' };

export function login(p) {
  const c = http.get(`${BASE}/api/auth/csrf`, { tags: { name: 'GET /api/auth/csrf' }, responseType: 'text' });
  if (c.status !== 200) { loginOk.add(false); return false; }
  const csrf = c.json('token');
  const r = http.post(`${BASE}/api/auth/login`, JSON.stringify({ username: p.username, password: PASSWORD }),
    { headers: { ...json, 'X-XSRF-TOKEN': csrf }, tags: { name: 'POST /api/auth/login' }, responseType: 'text' });
  if (r.status === 429) limited.add(1, { name: 'login' });
  const ok = check(r, { 'login: 200 and token': (x) => x.status === 200 && !!x.json('accessToken') });
  loginOk.add(ok);
  if (!ok) return false;
  session = { p, csrf, token: r.json('accessToken'), at: Date.now() };
  return true;
}

export function refresh() {
  // The backend deletes the CSRF cookie after a login, so a new token is needed first, as in the UI
  const c = http.get(`${BASE}/api/auth/csrf`, { tags: { name: 'GET /api/auth/csrf' }, responseType: 'text' });
  if (c.status === 200) session.csrf = c.json('token');
  const r = http.post(`${BASE}/api/auth/refresh`, null, { headers: { 'X-XSRF-TOKEN': session.csrf }, tags: { name: 'POST /api/auth/refresh' }, responseType: 'text' });
  const ok = check(r, { 'refresh: 200 and token': (x) => x.status === 200 && !!x.json('accessToken') });
  refreshOk.add(ok);
  if (!ok && __ENV.DEBUG) console.error(`refresh ${r.status} ${r.body}`);
  if (ok) { session.token = r.json('accessToken'); session.at = Date.now(); } else session = null;
  return ok;
}

// ---- one API call: name is the route with its placeholders, so that all calls of a route count together ----
export function api(method, name, path, body, { read = false, ok = [200, 201, 204] } = {}) {
  const r = http.request(method, BASE + path, body === undefined ? null : JSON.stringify(body), {
    headers: { ...json, Authorization: `Bearer ${session.token}` },
    tags: { name: `${method} ${name}` }, responseType: read ? 'text' : 'none',
    responseCallback: http.expectedStatuses(...ok),
  });
  if (r.status === 429) limited.add(1, { name });
  if (!ok.includes(r.status) && __ENV.DEBUG) console.error(`${r.status} ${method} ${path} ${r.body}`);
  check(r, { 'expected status': (x) => ok.includes(x.status) });
  return r;
}

const THINK = __ENV.THINK === undefined ? 1 : Number(__ENV.THINK);
export const think = (a = 3, b = 8) => sleep((a + Math.random() * (b - a)) * THINK);

// ---- pages ----
const S = (p) => `/school/${p.s}`;
const home = (p) => {
  api('GET', '/users/me', '/api/v1/users/me');
  api('GET', '/calendar/school/{id}/upcoming', `/api/v1/calendar${S(p)}/upcoming`);
};
export const takeClassAttendance = (p, classId, listFirst = true) => {
  let ids = classStudents(classId);
  if (listFirst) {
    const r = api('GET', '/attendance/classes/{id}/students', `/api/v1/attendance/classes/${classId}/students`, undefined, { read: true });
    if (r.status !== 200) return;
    ids = r.json('students.#.studentId');
    think();
  }
  const absent = ids.filter(() => chance(5));
  api('PUT', '/attendance/classes/{id}', `/api/v1/attendance/classes/${classId}`, { date: today(), presentStudentIds: ids.filter((x) => !absent.includes(x)), absentStudentIds: absent });
};
export const enterMarks = (p) => {
  const ids = classStudents(p.classId), exam = p.s * 10 + 2;
  api('PUT', '/exams/school/{id}/{exam}/classes/{class}/subjects/{subject}/marks', `/api/v1/exams${S(p)}/${exam}/classes/${p.classId}/subjects/${p.subjectId}/marks`,
    { marks: ids.map((studentId) => ({ studentId, theory: rnd(30, 100) })) });
};
const students = (p) => {
  const q = pick([`page=${rnd(0, 50)}`, `classId=${p.s * 100 + rnd(1, 30)}&size=50`, `search=${pick(['pat', 'aarav', 'ADM-01', 'kam', 'gauri'])}`]);
  api('GET', '/students/school/{id}', `/api/v1/students${S(p)}?${q}`);
  think();
  api('GET', '/students/school/{id}/{student}', `/api/v1/students${S(p)}/${p.s * 10000 + rnd(1, 1200)}`);
};
const myHr = (p) => {
  api('GET', '/hrms/me/leave-balance', '/api/v1/hrms/me/leave-balance');
  api('GET', '/hrms/me/leaves', '/api/v1/hrms/me/leaves');
  think();
  api('GET', '/hrms/me/attendance', '/api/v1/hrms/me/attendance');
  if (chance(30)) {
    think();
    const d = futureDay(); // 409: this person already has a leave on that day
    const r = api('POST', '/hrms/me/leaves', '/api/v1/hrms/me/leaves', { leaveTypeId: p.s * 10 + rnd(1, 2), startDate: d, endDate: d, reason: 'Load test' }, { read: true, ok: [201, 200, 409] });
    if (r.status < 300 && chance(60)) api('PATCH', '/hrms/leaves/{id}/cancel', `/api/v1/hrms/leaves/${r.json('id')}/cancel`, undefined, { ok: [200, 409] });
  }
};
const results = (p, classId) => {
  api('GET', '/exams/school/{id}/{exam}/classes/{class}/results', `/api/v1/exams${S(p)}/${p.s * 10 + 1}/classes/${classId}/results`);
  think();
  api('GET', '/exams/school/{id}/{exam}/students/{student}/report-card', `/api/v1/exams${S(p)}/${p.s * 10 + 1}/students/${pick(classStudents(classId))}/report-card`);
};

// Each role: [weight, page]
const pages = {
  teacher: [
    [25, (p) => (p.ownClass ? takeClassAttendance(p, p.ownClass) : students(p))],
    [20, (p) => {
      api('GET', '/exams/school/{id}', `/api/v1/exams${S(p)}`); think();
      const base = `/api/v1/exams${S(p)}/${p.s * 10 + 2}/classes/${p.classId}`;
      api('GET', '/exams/school/{id}/{exam}/classes/{class}', base); think();
      api('GET', '/exams/school/{id}/{exam}/classes/{class}/subjects/{subject}/marks', `${base}/subjects/${p.subjectId}/marks`); think();
      enterMarks(p);
    }],
    [20, (p) => {
      api('GET', '/timetable/school/{id}/teachers/{teacher}', `/api/v1/timetable${S(p)}/teachers/${p.id}`); think();
      api('GET', '/timetable/school/{id}/classes/{class}', `/api/v1/timetable${S(p)}/classes/${p.classId}`);
    }],
    [13, students],
    [10, myHr],
    [5, (p) => (p.ownClass ? results(p, p.ownClass) : home(p))],
    [4, (p) => { api('GET', '/academics/school/{id}/subjects/mine', `/api/v1/academics${S(p)}/subjects/mine`); }],
    [3, (p) => { if (p.ownClass) api('GET', '/promotions/school/{id}/classes/{class}', `/api/v1/promotions${S(p)}/classes/${p.ownClass}`); else home(p); }],
  ],
  super: [
    [20, (p) => {
      api('GET', '/calendar/school/{id}', `/api/v1/calendar${S(p)}`); think();
      const d = futureDay();
      const r = api('POST', '/calendar/school/{id}/events', `/api/v1/calendar${S(p)}/events`, { heading: `Load ${__VU}-${__ITER}-${rnd(1, 1e6)}`, description: 'Load test', startDate: d }, { read: true });
      if (r.status < 300) { think(); api('DELETE', '/calendar/school/{id}/events/{event}', `/api/v1/calendar${S(p)}/events/${r.json('id')}`); }
    }],
    [20, (p) => {
      const r = api('GET', '/hrms/approvals', '/api/v1/hrms/approvals', undefined, { read: true }); think();
      const id = r.status === 200 ? r.json('content.0.id') : null; // 409: cancelled or decided in the meantime
      if (id) api('PATCH', '/hrms/leaves/{id}/decision', `/api/v1/hrms/leaves/${id}/decision`, { decision: 'APPROVED' }, { ok: [200, 409] });
    }],
    [20, (p) => { api('GET', '/exams/school/{id}/{exam}', `/api/v1/exams${S(p)}/${p.s * 10 + 2}`); think(); api('GET', '/exams/school/{id}/grades', `/api/v1/exams${S(p)}/grades`); }],
    [15, (p) => { api('GET', '/promotions/school/{id}/requests', `/api/v1/promotions${S(p)}/requests`); }],
    [15, (p) => { api('GET', '/users/school/{id}', `/api/v1/users${S(p)}?size=50`); think(); api('GET', '/users/{id}', `/api/v1/users/${p.s * 1000 + rnd(1, 69)}`); }],
    [10, (p) => { api('GET', '/schools/{id}', `/api/v1/schools/${p.s}`); api('GET', '/timetable/school/{id}/timings', `/api/v1/timetable${S(p)}/timings`); api('GET', '/school-modules/{school}', `/api/v1/school-modules/${p.s}`); }],
  ],
  hr: [
    [30, (p) => {
      const r = api('GET', '/hrms/school/{id}/attendance', `/api/v1/hrms${S(p)}/attendance`, undefined, { read: true }); think();
      if (r.status === 200 && !r.json('dayOff')) saveStaffAttendance(p, r.json('employees').filter((e) => e.status !== 'ON_LEAVE').map((e) => e.userId || e.id));
    }],
    [20, (p) => { api('GET', '/hrms/school/{id}/attendance/report', `/api/v1/hrms${S(p)}/attendance/report`); }],
    [20, (p) => { api('GET', '/hrms/school/{id}/leaves', `/api/v1/hrms${S(p)}/leaves`); think(); api('GET', '/hrms/school/{id}/leave-balances', `/api/v1/hrms${S(p)}/leave-balances`); }],
    [15, (p) => { api('GET', '/hrms/school/{id}/settings', `/api/v1/hrms${S(p)}/settings`); api('GET', '/hrms/school/{id}/leave-types', `/api/v1/hrms${S(p)}/leave-types`); api('GET', '/hrms/school/{id}/holidays', `/api/v1/hrms${S(p)}/holidays`); }],
    [15, (p) => { api('GET', '/users/school/{id}', `/api/v1/users${S(p)}?page=${rnd(0, 3)}`); }],
  ],
  accountant: [
    [35, (p) => {
      api('GET', '/fees/school/{id}/students', `/api/v1/fees${S(p)}/students?${pick(['onlyDue=true', 'search=pat', `classId=${p.s * 100 + rnd(1, 30)}`, `page=${rnd(0, 50)}`])}`); think();
      const st = p.s * 10000 + rnd(1, 1200);
      api('GET', '/fees/school/{id}/students/{student}', `/api/v1/fees${S(p)}/students/${st}`); think();
      api('POST', '/fees/school/{id}/payments', `/api/v1/fees${S(p)}/payments`, { studentId: st, paymentDate: today(), paymentMode: 'UPI', referenceNumber: `LT${rnd(1e6, 9e6)}`, items: [{ studentFeeId: st * 10 + 1, amount: 10 }] });
    }],
    [30, (p) => { api('GET', '/fees/school/{id}/payments', `/api/v1/fees${S(p)}/payments?page=${rnd(0, 20)}`); }],
    [20, (p) => { api('GET', '/fees/school/{id}/structures', `/api/v1/fees${S(p)}/structures`); think(); api('GET', '/fees/school/{id}/structures/{structure}/students', `/api/v1/fees${S(p)}/structures/${(p.s * 100 + rnd(1, 30)) * 10 + 1}/students`); }],
    [15, (p) => { api('GET', '/fees/school/{id}/types', `/api/v1/fees${S(p)}/types`); }],
  ],
  coordinator: [
    [25, (p) => { api('GET', '/academics/school/{id}/years', `/api/v1/academics${S(p)}/years`); api('GET', '/academics/school/{id}/summary', `/api/v1/academics${S(p)}/summary`); }],
    [25, (p) => { api('GET', '/academics/school/{id}/classes', `/api/v1/academics${S(p)}/classes`); think(); api('GET', '/academics/school/{id}/options', `/api/v1/academics${S(p)}/options`); }],
    [25, (p) => {
      api('GET', '/academics/school/{id}/subjects', `/api/v1/academics${S(p)}/subjects`); api('GET', '/academics/school/{id}/subjects/teachers', `/api/v1/academics${S(p)}/subjects/teachers`); think();
      const t = rnd(0, 29); // the same teacher again, so that the timetable stays valid
      api('PATCH', '/academics/school/{id}/subjects/{subject}/teacher', `/api/v1/academics${S(p)}/subjects/${p.s * 1000 + t * 6 + 1}/teacher`, { teacherId: p.s * 1000 + 16 + t });
    }],
    [25, students],
  ],
  registrar: [
    [40, students],
    [25, (p) => {
      api('POST', '/students/school/{id}', `/api/v1/students${S(p)}`, {
        admissionNumber: `LT-${__VU}-${Date.now()}`, admissionDate: today(), firstName: 'Load', lastName: 'Test', gender: 'FEMALE', dateOfBirth: '2015-06-12',
        guardians: [{ guardianName: 'Dummy Parent', relationship: 'FATHER', mobile: '+91 00000 00000', isPrimaryContact: true }], academicMapping: { academicYearId: 20 + p.s, classId: 2030 + (p.s - 1) * 31 + rnd(1, 30) },
      });
    }],
    [20, (p) => { api('GET', '/school-roles/school/{id}', `/api/v1/school-roles${S(p)}`); think(); api('GET', '/school-roles/{role}/modules', `/api/v1/school-roles/${p.s * 10 + 6}/modules`); }],
    [15, (p) => { api('GET', '/users/school/{id}', `/api/v1/users${S(p)}`); }],
  ],
};
export function saveStaffAttendance(p, ids) {
  api('PUT', '/hrms/school/{id}/attendance', `/api/v1/hrms${S(p)}/attendance`, { date: today(), entries: ids.map((userId) => ({ userId, status: pick(['PRESENT', 'PRESENT', 'PRESENT', 'PRESENT', 'HALF_DAY', 'ABSENT']) })) });
}

export function onePage(p) {
  const list = pages[p.role];
  let x = Math.random() * list.reduce((a, b) => a + b[0], 0);
  for (const [w, page] of list) { x -= w; if (x <= 0) { page(p); return; } }
}
export const allPages = (p) => pages[p.role].forEach(([, page]) => page(p));

// One person at work: logs in once, then opens page after page. The access token lives 15 minutes.
export function work(n) {
  const p = person(n);
  if (!session) {
    if (!login(p)) { sleep(5 + Math.random() * 3); return; } // the server asks for 5 seconds
    home(p); think();
    return;
  }
  if (Date.now() - session.at > 13 * 60e3 || chance(2)) { if (!refresh()) return; }
  onePage(p);
  if (chance(8)) { think(); api('GET', '/api/auth/me', '/api/auth/me'); home(p); }
  think();
}
export { home, students };
export const setSession = (s) => { session = s; };
