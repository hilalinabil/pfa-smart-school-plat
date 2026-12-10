#!/usr/bin/env -S node --experimental-websocket
// Phase 9 end-to-end check of the Angular application in a real browser (headless Firefox,
// driven over WebDriver BiDi: no npm dependency), through Nginx like a user.
//
//   node --experimental-websocket scripts/e2e-frontend.mjs                     # public pages only
//   E2E_ADMIN_PASSWORD="$(cat ~/.schoolplat-admin2-password)" \
//     node --experimental-websocket scripts/e2e-frontend.mjs                   # full workflow
//
// Full workflow (needs an administrator): the admin creates a student and a department manager
// (API), both activate their account on the /activate page, the student submits a request, the
// manager takes it, asks for information, the student answers, the manager approves; then
// notifications, the admin screens, and refused access. Screenshots of every step go to
// E2E_SCREENSHOTS (default: a new temporary folder). No credentials in this file: the admin email
// comes from E2E_ADMIN_EMAIL or .env BOOTSTRAP_ADMIN_EMAIL, test users get random passwords.
// Options: E2E_BASE_URL (default: .env FRONTEND_DEV_API_TARGET), FIREFOX (binary),
// E2E_SKIP_ASSISTANT=1 (skip the ~20 s assistant question).
import { execFileSync, spawn } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');

function envFile(name) {
  try {
    const line = readFileSync(join(ROOT, '.env'), 'utf8').split('\n').find((l) => l.startsWith(`${name}=`));
    return line?.slice(name.length + 1).trim();
  } catch {
    return undefined;
  }
}

const BASE = process.env.E2E_BASE_URL || envFile('FRONTEND_DEV_API_TARGET');
if (!BASE) {
  console.error('Set E2E_BASE_URL (or FRONTEND_DEV_API_TARGET in .env) to the platform URL.');
  process.exit(2);
}
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL || envFile('BOOTSTRAP_ADMIN_EMAIL');
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD;
const SHOTS = process.env.E2E_SCREENSHOTS || mkdtempSync(join(tmpdir(), 'e2e-frontend-'));
mkdirSync(SHOTS, { recursive: true });
const RUN = new Date().toISOString().slice(11, 19).replace(/:/g, '');
const STUDENT_ROLE = 'a0000000-0000-4000-8000-000000000001';
const MANAGER_ROLE = 'a0000000-0000-4000-8000-000000000003';

const results = [];
function check(ok, label, detail = '') {
  results.push([!!ok, label]);
  console.log(`${ok ? 'PASS' : 'FAIL'} ${label}${ok || !detail ? '' : `  -- ${detail}`}`);
  return ok;
}

// ------------------------------------------------------------------------------ browser (BiDi)
class Browser {
  static async launch() {
    const profile = mkdtempSync(join(tmpdir(), 'e2e-ff-'));
    const port = 9300 + Math.floor(Math.random() * 500);
    const proc = spawn(process.env.FIREFOX || 'firefox', ['--headless', '--no-remote', '--profile', profile, '--remote-debugging-port', String(port)], {
      stdio: ['ignore', 'ignore', 'pipe'],
    });
    await new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error('Firefox did not start')), 30000);
      proc.stderr.on('data', (d) => {
        if (String(d).includes('WebDriver BiDi listening')) {
          clearTimeout(timer);
          resolve();
        }
      });
      proc.on('exit', () => reject(new Error('Firefox exited')));
    });
    const ws = new WebSocket(`ws://127.0.0.1:${port}/session`);
    await new Promise((r, j) => ((ws.onopen = r), (ws.onerror = j)));
    const b = new Browser(proc, ws);
    await b.send('session.new', { capabilities: { alwaysMatch: { acceptInsecureCerts: true } } });
    const tree = await b.send('browsingContext.getTree', {});
    b.context = tree.contexts[0].context;
    await b.send('browsingContext.setViewport', { context: b.context, viewport: { width: 1366, height: 900 } });
    return b;
  }

  constructor(proc, ws) {
    this.proc = proc;
    this.ws = ws;
    this.id = 0;
    this.pending = new Map();
    ws.onmessage = (m) => {
      const msg = JSON.parse(m.data);
      const p = this.pending.get(msg.id);
      if (p) {
        this.pending.delete(msg.id);
        msg.type === 'error' ? p.reject(new Error(`${msg.error}: ${msg.message}`)) : p.resolve(msg.result);
      }
    };
  }

  send(method, params) {
    const id = ++this.id;
    this.ws.send(JSON.stringify({ id, method, params }));
    return new Promise((resolve, reject) => this.pending.set(id, { resolve, reject }));
  }

  async go(path) {
    await this.send('browsingContext.navigate', { context: this.context, url: BASE + path, wait: 'complete' });
  }

  /** Run a function body in the page; returns its (JSON) value. */
  async run(body, ...args) {
    const r = await this.send('script.callFunction', {
      functionDeclaration: `async function(...args) { ${body} }`,
      arguments: args.map((a) => ({ type: 'string', value: JSON.stringify(a) })),
      target: { context: this.context },
      awaitPromise: true,
      resultOwnership: 'none',
    });
    if (r.type === 'exception') {
      throw new Error(r.exceptionDetails.text);
    }
    const v = r.result;
    return v.type === 'string' ? JSON.parse(v.value) : undefined;
  }

  /** Evaluate `expr` (a JS expression) until it is truthy; returns its value or null. */
  async waitFor(expr, timeoutMs = 15000) {
    const deadline = Date.now() + timeoutMs;
    while (Date.now() < deadline) {
      const v = await this.run(`return JSON.stringify((() => { try { return ${expr}; } catch { return null; } })() ?? null);`);
      if (v) {
        return v;
      }
      await sleep(250);
    }
    return null;
  }

  text() {
    return this.run('return JSON.stringify(document.body.innerText);');
  }

  async hasText(t, timeoutMs = 15000) {
    return !!(await this.waitFor(`document.body.innerText.includes(${JSON.stringify(t)})`, timeoutMs));
  }

  path() {
    return this.run('return JSON.stringify(location.pathname + location.search);');
  }

  /** Type into the input/textarea matched by a CSS selector (Angular listens to "input"). */
  fill(selector, value) {
    return this.run(
      `const [sel, val] = args.map(JSON.parse); const el = document.querySelector(sel);
       if (!el) throw new Error('no element ' + sel);
       el.focus(); el.value = val; el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('blur'));
       return JSON.stringify(true);`,
      selector,
      value,
    );
  }

  /** Click the first visible button/link/option/tab whose text contains `label` (optionally within a CSS scope). */
  async click(label, scope = 'body', timeoutMs = 10000) {
    const found = await this.waitFor(
      `(() => { const e = [...document.querySelectorAll(${JSON.stringify(scope)})]
         .flatMap(s => [...s.querySelectorAll('button, a, mat-option, [role=tab], mat-checkbox label, .type')])
         .find(e => e.offsetParent !== null && !e.disabled && e.innerText.replace(/\\s+/g, ' ').includes(${JSON.stringify(label)}));
         if (!e) return null; e.click(); return true; })()`,
      timeoutMs,
    );
    if (!found) {
      throw new Error(`nothing to click: ${label}`);
    }
    await sleep(300);
  }

  /** Open a mat-select (by its label text) and choose an option. */
  async select(fieldLabel, option) {
    await this.run(
      `const [label] = args.map(JSON.parse);
       const field = [...document.querySelectorAll('mat-form-field')].find(f => f.innerText.includes(label));
       if (!field) throw new Error('no field ' + label);
       field.querySelector('mat-select').click(); return JSON.stringify(true);`,
      fieldLabel,
    );
    await sleep(300);
    await this.click(option, '.cdk-overlay-container');
    await this.run(`document.querySelector('.cdk-overlay-backdrop')?.click(); return JSON.stringify(true);`);
    await sleep(300);
  }

  async shot(name) {
    const r = await this.send('browsingContext.captureScreenshot', { context: this.context });
    writeFileSync(join(SHOTS, `${name}.png`), Buffer.from(r.data, 'base64'));
  }

  async signOut() {
    await this.run(`localStorage.clear(); return JSON.stringify(true);`);
    await this.go('/login');
  }

  /** Sign in through the form. Nginx limits sign-in calls (10/min per IP): when the page says
   *  so, wait and try again, like a patient user. */
  async signIn(email, password) {
    for (let attempt = 0; attempt < 4; attempt++) {
      await this.signOut();
      await this.waitFor(`document.querySelector('input[type=email]')`);
      await this.fill('input[type=email]', email);
      await this.fill('input[autocomplete=current-password]', password);
      await this.click('Se connecter');
      const outcome = await this.waitFor(
        `document.querySelector('app-shell') ? 'in' : document.body.innerText.includes('Trop de tentatives') ? 'throttled' : null`);
      if (outcome === 'in') {
        return true;
      }
      if (outcome !== 'throttled') {
        return false;
      }
      console.log('  (sign-in rate limit reached: waiting 30 s)');
      await sleep(30000);
    }
    return false;
  }

  close() {
    try {
      this.ws.close();
    } finally {
      this.proc.kill();
    }
  }
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// ------------------------------------------------------------------------------ API helpers
async function api(method, path, token, body) {
  const res = await fetch(BASE + path, {
    method,
    headers: { ...(body ? { 'Content-Type': 'application/json' } : {}), ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  return [res.status, text ? JSON.parse(text) : null];
}

async function activationToken(email) {
  const pattern = new RegExp(`activation link for ${email.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}: \\S*token=([A-Za-z0-9_-]+)`);
  for (let i = 0; i < 30; i++) {
    const logs = execFileSync('docker', ['compose', 'logs', '--since', '10m', 'identity-service'], { cwd: ROOT, encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
    const m = pattern.exec(logs);
    if (m) {
      return m[1];
    }
    await sleep(2000);
  }
  throw new Error(`no activation link for ${email}`);
}

// ------------------------------------------------------------------------------ checks
async function publicPages(b) {
  await b.go('/requests');
  const redirected = await b.waitFor(`location.pathname === '/login'`);
  const landed = await b.path();
  check(redirected && /returnUrl=(%2F|\/)requests/.test(landed), 'a protected page sends a signed-out visitor to /login (with returnUrl)', landed);
  await b.waitFor(`document.fonts.status === 'loaded' && document.fonts.check('24px "Material Icons"')`, 10000);
  const iconOk = await b.waitFor(`document.querySelector('mat-icon')?.getBoundingClientRect().width > 0 && document.fonts.check('24px "Material Icons"')`);
  check(iconOk, 'icon font loaded from the app itself (no CDN)');
  check(await b.hasText('Se connecter'), 'the sign-in page shows its button label');
  await b.shot('01-login');

  await b.fill('input[type=email]', `nobody.${RUN}@univ.local`);
  await b.fill('input[autocomplete=current-password]', 'wrong-password-123');
  await b.click('Se connecter');
  check(await b.hasText('E-mail ou mot de passe incorrect'), 'a wrong password shows a French error');
  await b.shot('02-login-error');

  await b.click('Mot de passe oublié');
  await b.waitFor(`location.pathname === '/forgot-password'`);
  await b.fill('input[type=email]', `nobody.${RUN}@univ.local`);
  await b.click('Envoyer le lien');
  check(await b.hasText('Si un compte existe pour cette adresse'), 'forgot password: same neutral answer for any address');

  await b.go('/activate');
  check(await b.hasText('Ce lien est incomplet'), '/activate without a token explains the link is incomplete');
  await b.go('/reset-password?token=invalid-token');
  await b.waitFor(`document.querySelectorAll('input[autocomplete=new-password]').length === 2`);
  await b.run(`const [pw] = args.map(JSON.parse); for (const el of document.querySelectorAll('input[autocomplete=new-password]')) { el.value = pw; el.dispatchEvent(new Event('input', { bubbles: true })); } return JSON.stringify(true);`, randomBytes(12).toString('base64url'));
  await b.click('Valider');
  check(await b.hasText('lien de réinitialisation est invalide'), 'an invalid reset link is refused with a French message');
  await b.shot('03-reset-invalid');

  const headers = (await fetch(BASE + '/')).headers;
  check(headers.get('content-security-policy')?.includes("default-src 'self'") && headers.get('x-frame-options') === 'DENY',
    'pages carry the CSP and X-Frame-Options headers');
}

async function fullWorkflow(b) {
  const [st, tokens] = await api('POST', '/api/v1/auth/login', null, { email: ADMIN_EMAIL, password: ADMIN_PASSWORD });
  if (!check(st === 200, 'admin signs in (API)', String(st))) {
    return;
  }
  const admin = tokens.accessToken;
  const password = () => randomBytes(15).toString('base64url') + 'Aa1!';
  const people = {
    student: { email: `e2e9.etudiant.${RUN}@univ.local`, body: { firstName: 'Lina', lastName: 'Phase9', userType: 'STUDENT', programmeCode: 'ing-info', studentNumber: `E9${RUN}`, initialRoles: [{ roleId: STUDENT_ROLE }] } },
    manager: { email: `e2e9.responsable.${RUN}@univ.local`, body: { firstName: 'Omar', lastName: 'Phase9', userType: 'TEACHER', departmentCode: 'info', initialRoles: [{ roleId: MANAGER_ROLE, departmentScope: 'info' }] } },
  };
  for (const p of Object.values(people)) {
    const [s, body] = await api('POST', '/api/v1/users', admin, { email: p.email, ...p.body });
    if (s !== 201) {
      throw new Error(`cannot create ${p.email}: ${s} ${JSON.stringify(body)}`);
    }
    p.id = body.id;
    p.password = password();
    const token = await activationToken(p.email);
    await b.signOut();
    await b.go(`/activate?token=${token}`);
    await b.waitFor(`document.querySelectorAll('input[autocomplete=new-password]').length === 2`);
    await b.run(`const [pw] = args.map(JSON.parse); for (const el of document.querySelectorAll('input[autocomplete=new-password]')) { el.value = pw; el.dispatchEvent(new Event('input', { bubbles: true })); } return JSON.stringify(true);`, p.password);
    await b.click('Valider');
    if (await b.waitFor(`document.body.innerText.includes('Trop de tentatives')`, 3000)) {
      console.log('  (rate limit reached: waiting 30 s)');
      await sleep(30000);
      await b.click('Valider');
    }
    check(await b.hasText('Votre compte est activé'), `${p.body.firstName} activates the account on the /activate page`);
  }
  await b.shot('10-activated');

  // ---- student: home, menu, new request
  check(await b.signIn(people.student.email, people.student.password), 'the student signs in in the browser');
  check(await b.hasText('Bonjour Lina'), 'home greets the student by first name');
  const nav = await b.run(`return JSON.stringify(document.querySelector('mat-sidenav').innerText);`);
  check(nav.includes('Demandes') && nav.includes('Assistant') && !nav.includes('Administration'),
    'the student menu has Demandes and Assistant, no Administration', nav.replace(/\s+/g, ' '));
  await b.shot('11-student-home');

  await b.go('/requests/new');
  await b.click('Réclamation de note');
  await b.fill('input[name=subject]', `Note d'algorithmique ${RUN}`);
  await b.fill('textarea[name=description]', 'Je demande une révision de ma note de l’examen du 12 novembre.');
  await b.shot('12-new-request');
  await b.click('Envoyer la demande');
  const onDetail = await b.waitFor(`/^\\/requests\\/[0-9a-f-]{36}$/.test(location.pathname)`);
  check(onDetail && (await b.hasText('Soumise')) && (await b.hasText('DEM-')), 'submitting opens the request page, status Soumise, reference DEM-…');
  const requestPath = await b.path();
  await b.shot('13-request-submitted');

  // ---- manager: department queue, take it, ask for information
  check(await b.signIn(people.manager.email, people.manager.password), 'the department manager signs in');
  await b.go('/requests');
  check(await b.hasText(`Note d'algorithmique ${RUN}`), 'the request is in the manager’s department queue');
  await b.shot('20-manager-queue');
  await b.go(requestPath);
  await b.click("Me l'assigner");
  check(await b.hasText('Omar Phase9'), 'the manager assigns it to themself');
  await b.click('Prendre en examen');
  check(await b.hasText("En cours d'examen"), 'status → En cours d’examen');
  await b.click('Demander des informations', 'app-request-detail');
  await b.waitFor(`document.querySelector('mat-dialog-container textarea')`);
  await b.fill('mat-dialog-container textarea', 'Précisez le module et joignez votre convocation.');
  await b.click('Demander des informations', 'mat-dialog-container');
  check(await b.hasText('Informations demandées'), 'status → Informations demandées, with a reason (dialog)');
  await b.fill('textarea[name=comment]', 'Note interne : vérifier avec le professeur.');
  await b.click('Note interne', 'app-request-detail');
  await b.click('Envoyer', 'form.composer');
  check(await b.hasText('Note interne : vérifier'), 'the manager writes an internal note');
  await b.shot('21-manager-detail');

  // ---- student: notification, banner, answer
  check(await b.signIn(people.student.email, people.student.password), 'the student signs in again');
  const badge = await b.waitFor(`Number(document.querySelector('.mat-badge-content')?.innerText) > 0 && document.querySelector('.mat-badge-content').innerText`, 20000);
  check(badge, 'the bell shows unread notifications', String(badge));
  await b.go('/notifications');
  check(await b.hasText('Informations demandées') || await b.hasText('Demande DEM-'), 'the status change is in the notifications');
  await b.shot('30-student-notifications');
  await b.go(requestPath);
  check(await b.hasText('Des informations vous sont demandées') && await b.hasText('Précisez le module'), 'a banner shows what is asked, with the reason');
  const sees = await b.text();
  check(!sees.includes('Note interne : vérifier'), 'the student never sees the internal note');
  await b.fill('textarea[name=comment]', 'Module Algorithmique 2, examen du 12 novembre.');
  await b.click('Envoyer', 'form.composer');
  check(await b.hasText("En cours d'examen"), 'the student’s answer puts the request back under review');
  await b.shot('31-student-answered');

  // ---- manager approves
  await b.signIn(people.manager.email, people.manager.password);
  await b.go(requestPath);
  await b.click('Approuver', 'app-request-detail');
  await b.click('Approuver', 'mat-dialog-container');
  check(await b.hasText('Approuvée'), 'the manager approves (confirmation dialog)');
  const history = await b.run(`return JSON.stringify(document.querySelector('.timeline').innerText);`);
  check(['Soumise', "En cours d'examen", 'Informations demandées', 'Approuvée'].every((s) => history.includes(s)), 'the history shows every step');
  await b.shot('40-approved');

  // ---- refused screens
  await b.signIn(people.student.email, people.student.password);
  await b.go('/admin/users');
  check(await b.hasText('Accès refusé'), 'a student opening /admin/users gets the access-refused page');

  // ---- assistant
  if (process.env.E2E_SKIP_ASSISTANT !== '1') {
    await b.go('/assistant');
    await b.fill('textarea[name=question]', 'Quand a lieu la session de rattrapage ?');
    await b.click('send');
    const answered = await b.waitFor(`document.querySelectorAll('.bubble.bot:not(.thinking)').length > 0`, 120000);
    check(answered && (await b.waitFor(`/^\\/assistant\\/[0-9a-f-]{36}$/.test(location.pathname)`)), 'the assistant answers and the conversation gets its own URL');
    await b.shot('50-assistant');
  }

  // ---- admin screens
  check(await b.signIn(ADMIN_EMAIL, ADMIN_PASSWORD), 'the administrator signs in in the browser');
  await b.go('/admin');
  check(await b.hasText('Demandes par statut') && await b.hasText('Utilisateurs'), 'the dashboard shows tiles and requests by status');
  await b.shot('60-dashboard');
  await b.go('/admin/users');
  await b.fill('input[placeholder="Nom, e-mail"]', `e2e9.etudiant.${RUN}`);
  check(await b.hasText('Lina Phase9'), 'the user search finds the new student');
  await b.go(`/admin/users/${people.student.id}`);
  check(await b.hasText('Étudiant') && await b.hasText('Actif'), 'the user page shows the profile, account status and roles');
  await b.shot('61-user');
  await b.go('/admin/roles');
  await b.click('Responsable pédagogique');
  check(await b.hasText('request:assign'), 'the roles page lists permissions');
  await b.go('/admin/request-types');
  check(await b.hasText('Convention de stage'), 'the request types page lists the types');
  await b.go('/admin/audit');
  check(await b.hasText('RequestStatusChanged'), 'the audit log shows request events');
  await b.shot('62-audit');
}

const browser = await Browser.launch();
try {
  console.log(`Screenshots: ${SHOTS}`);
  await publicPages(browser);
  if (ADMIN_PASSWORD && ADMIN_EMAIL) {
    await fullWorkflow(browser);
  } else {
    console.log('(E2E_ADMIN_PASSWORD not set: full workflow skipped)');
  }
} catch (e) {
  check(false, 'unexpected error', e.stack);
  await browser.shot('error').catch(() => undefined);
} finally {
  browser.close();
}
const failed = results.filter(([ok]) => !ok).length;
console.log(`\n${results.length - failed}/${results.length} checks passed`);
process.exit(failed ? 1 : 0);
