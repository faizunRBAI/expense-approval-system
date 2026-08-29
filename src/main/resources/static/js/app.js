/* Expense Approval System — dashboard client. */
(function () {
  'use strict';

  var TOKEN_KEY = 'eas.token';
  var ROLE_KEY = 'eas.role';
  var NAME_KEY = 'eas.name';

  var el = function (id) { return document.getElementById(id); };

  function token() { return window.sessionStorage.getItem(TOKEN_KEY); }
  function role() { return window.sessionStorage.getItem(ROLE_KEY); }

  function api(path, options) {
    var opts = options || {};
    var headers = { 'Content-Type': 'application/json' };
    var t = token();
    if (t) { headers.Authorization = 'Bearer ' + t; }
    return fetch(path, {
      method: opts.method || 'GET',
      headers: headers,
      body: opts.body ? JSON.stringify(opts.body) : undefined
    }).then(function (response) {
      if (response.status === 401) { signOut(); throw new Error('Session expired'); }
      if (!response.ok) {
        return response.json().catch(function () { return {}; }).then(function (data) {
          throw new Error(data.message || ('Request failed (' + response.status + ')'));
        });
      }
      if (response.status === 204) { return null; }
      return response.json();
    });
  }

  function money(value) {
    var n = Number(value || 0);
    return n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }

  function showApp() {
    el('loginPanel').hidden = true;
    el('appPanel').hidden = false;
    el('logoutBtn').hidden = false;
    el('whoami').textContent = window.sessionStorage.getItem(NAME_KEY) + ' · ' + role();
    var canApprove = ['MANAGER', 'FINANCE', 'ADMIN'].indexOf(role()) >= 0;
    el('approvalCard').hidden = !canApprove;
    refresh();
  }

  function signOut() {
    window.sessionStorage.clear();
    el('appPanel').hidden = true;
    el('logoutBtn').hidden = true;
    el('loginPanel').hidden = false;
    el('whoami').textContent = 'Not signed in';
  }

  function refresh() {
    api('/api/v1/dashboard/summary').then(function (summary) {
      el('mTotal').textContent = summary.totalClaims;
      el('mApproved').textContent = money(summary.totalApprovedAmount);
      el('mPending').textContent = money(summary.totalPendingAmount);
      el('mAwaiting').textContent = summary.awaitingMyAction;
    }).catch(function () { /* metrics are best-effort */ });

    api('/api/v1/claims').then(renderClaims).catch(function () { /* handled by signOut */ });

    if (['MANAGER', 'FINANCE', 'ADMIN'].indexOf(role()) >= 0) {
      api('/api/v1/approvals/pending').then(renderApprovals).catch(function () { /* noop */ });
    }
  }

  function renderClaims(claims) {
    var body = el('claimsBody');
    body.textContent = '';
    if (!claims || claims.length === 0) {
      var empty = document.createElement('tr');
      var cell = document.createElement('td');
      cell.colSpan = 5;
      cell.className = 'empty';
      cell.textContent = 'No claims yet.';
      empty.appendChild(cell);
      body.appendChild(empty);
      return;
    }
    claims.forEach(function (claim) {
      var row = document.createElement('tr');
      row.appendChild(textCell(claim.reference));
      row.appendChild(textCell(claim.title));
      row.appendChild(textCell(money(claim.totalAmount) + ' ' + claim.currency));

      var statusCell = document.createElement('td');
      var badge = document.createElement('span');
      badge.className = 'status ' + claim.status;
      badge.textContent = claim.status.replace(/_/g, ' ');
      statusCell.appendChild(badge);
      row.appendChild(statusCell);

      var actionCell = document.createElement('td');
      if (claim.status === 'DRAFT') {
        actionCell.appendChild(actionButton('Submit', 'link', function () {
          act('/api/v1/claims/' + claim.id + '/submit', 'Claim submitted for approval.');
        }));
      }
      if (claim.status === 'DRAFT' || claim.status === 'SUBMITTED') {
        actionCell.appendChild(actionButton('Cancel', 'link', function () {
          act('/api/v1/claims/' + claim.id + '/cancel', 'Claim cancelled.');
        }));
      }
      row.appendChild(actionCell);
      body.appendChild(row);
    });
  }

  function renderApprovals(claims) {
    var body = el('approvalsBody');
    body.textContent = '';
    if (!claims || claims.length === 0) {
      var empty = document.createElement('tr');
      var cell = document.createElement('td');
      cell.colSpan = 4;
      cell.className = 'empty';
      cell.textContent = 'Nothing awaiting your decision.';
      empty.appendChild(cell);
      body.appendChild(empty);
      return;
    }
    claims.forEach(function (claim) {
      var row = document.createElement('tr');
      row.appendChild(textCell(claim.reference));
      row.appendChild(textCell(claim.employeeEmail));
      row.appendChild(textCell(money(claim.totalAmount) + ' ' + claim.currency));

      var actionCell = document.createElement('td');
      actionCell.appendChild(actionButton('Approve', 'approve', function () {
        decide(claim.id, true);
      }));
      actionCell.appendChild(actionButton('Reject', 'reject', function () {
        decide(claim.id, false);
      }));
      row.appendChild(actionCell);
      body.appendChild(row);
    });
  }

  function textCell(value) {
    var cell = document.createElement('td');
    cell.textContent = value === null || value === undefined ? '' : String(value);
    return cell;
  }

  function actionButton(label, className, handler) {
    var button = document.createElement('button');
    button.type = 'button';
    button.className = className;
    button.textContent = label;
    button.addEventListener('click', handler);
    return button;
  }

  function act(path, successMessage) {
    api(path, { method: 'POST' }).then(function () {
      message(successMessage);
      refresh();
    }).catch(function (error) { message(error.message, true); });
  }

  function decide(claimId, approve) {
    api('/api/v1/approvals/' + claimId + '/decision', {
      method: 'POST',
      body: { approve: approve, comment: approve ? 'Approved from dashboard' : 'Rejected from dashboard' }
    }).then(function () {
      message(approve ? 'Claim approved.' : 'Claim rejected.');
      refresh();
    }).catch(function (error) { message(error.message, true); });
  }

  function message(text, isError) {
    var node = el('claimMessage');
    node.textContent = text;
    node.className = isError ? 'error' : 'message';
  }

  el('loginForm').addEventListener('submit', function (event) {
    event.preventDefault();
    el('loginError').textContent = '';
    fetch('/api/v1/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: el('email').value, password: el('password').value })
    }).then(function (response) {
      if (!response.ok) { throw new Error('Invalid email or password'); }
      return response.json();
    }).then(function (data) {
      window.sessionStorage.setItem(TOKEN_KEY, data.token);
      window.sessionStorage.setItem(ROLE_KEY, data.role);
      window.sessionStorage.setItem(NAME_KEY, data.fullName);
      showApp();
    }).catch(function (error) { el('loginError').textContent = error.message; });
  });

  el('logoutBtn').addEventListener('click', signOut);

  el('claimForm').addEventListener('submit', function (event) {
    event.preventDefault();
    var payload = {
      title: el('title').value,
      justification: el('justification').value,
      currency: 'USD',
      items: [{
        category: el('category').value,
        description: el('description').value,
        amount: Number(el('amount').value),
        spentOn: el('spentOn').value,
        receiptReference: null
      }]
    };
    api('/api/v1/claims', { method: 'POST', body: payload }).then(function (claim) {
      message('Draft ' + claim.reference + ' created.');
      el('claimForm').reset();
      setToday();
      refresh();
    }).catch(function (error) { message(error.message, true); });
  });

  el('submitLatest').addEventListener('click', function () {
    api('/api/v1/claims?status=DRAFT').then(function (claims) {
      if (!claims || claims.length === 0) { message('No draft claim to submit.', true); return; }
      act('/api/v1/claims/' + claims[0].id + '/submit', 'Claim ' + claims[0].reference + ' submitted.');
    }).catch(function (error) { message(error.message, true); });
  });

  function setToday() {
    el('spentOn').value = new Date().toISOString().slice(0, 10);
  }

  setToday();
  if (token()) { showApp(); }
})();
