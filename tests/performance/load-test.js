import http from 'k6/http';
import { check, group, sleep } from 'k6';
import { Rate, Trend } from 'k6/metrics';

// Performance test for the Expense Approval System.
// Exercises the public landing page, the health probe and the authenticated
// read paths that carry real production traffic.
//
// Credentials come from the environment so nothing is pinned in the source:
//   BASE_URL       target base URL
//   LOAD_USER      account used for the authenticated paths
//   LOAD_SECRET    that account's credential

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const LOAD_USER = __ENV.LOAD_USER || 'employee@enterprise.test';
const LOAD_SECRET = __ENV.LOAD_SECRET || 'Employee12345';

const loginFailureRate = new Rate('login_failures');
const dashboardLatency = new Trend('dashboard_latency', true);

export const options = {
  scenarios: {
    ramping_load: {
      executor: 'ramping-vus',
      startVUs: 1,
      stages: [
        { duration: '30s', target: 5 },
        { duration: '60s', target: 15 },
        { duration: '30s', target: 0 },
      ],
      gracefulRampDown: '15s',
    },
  },
  thresholds: {
    // A single t3.small serving JVM + Postgres: these are realistic budgets.
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<1500', 'p(99)<3000'],
    login_failures: ['rate<0.01'],
    dashboard_latency: ['p(95)<1200'],
    checks: ['rate>0.99'],
  },
};

function authenticate() {
  const response = http.post(
    `${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({ email: LOAD_USER, password: LOAD_SECRET }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'login' } }
  );

  const ok = check(response, {
    'login returns 200': (r) => r.status === 200,
  });

  loginFailureRate.add(!ok);

  if (!ok) {
    return null;
  }

  try {
    return response.json('token');
  } catch (error) {
    loginFailureRate.add(true);
    return null;
  }
}

export default function () {
  group('public endpoints', function () {
    const health = http.get(`${BASE_URL}/actuator/health`, { tags: { name: 'health' } });
    check(health, {
      'health returns 200': (r) => r.status === 200,
      'health reports UP': (r) => r.body.indexOf('"status":"UP"') !== -1,
    });

    const home = http.get(`${BASE_URL}/`, { tags: { name: 'home' } });
    check(home, {
      'home returns 200': (r) => r.status === 200,
      'home renders the dashboard': (r) => r.body.indexOf('Expense Approval System') !== -1,
    });
  });

  group('authenticated read paths', function () {
    const token = authenticate();
    if (!token) {
      return;
    }

    const headers = { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' };

    const claims = http.get(`${BASE_URL}/api/v1/claims`, {
      headers: headers,
      tags: { name: 'list_claims' },
    });
    check(claims, { 'claims listing returns 200': (r) => r.status === 200 });

    const dashboard = http.get(`${BASE_URL}/api/v1/dashboard/summary`, {
      headers: headers,
      tags: { name: 'dashboard' },
    });
    check(dashboard, { 'dashboard returns 200': (r) => r.status === 200 });
    dashboardLatency.add(dashboard.timings.duration);
  });

  group('authorization is enforced under load', function () {
    const denied = http.get(`${BASE_URL}/api/v1/admin/users`, { tags: { name: 'admin_denied' } });
    check(denied, { 'admin endpoint rejects anonymous callers': (r) => r.status === 401 });
  });

  sleep(1);
}
