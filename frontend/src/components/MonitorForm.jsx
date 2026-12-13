import { useState } from 'react';
import { api } from '../api.js';
import Alert from './Alert.jsx';
import FieldError from './FieldError.jsx';

const INTERVALS = [[60, '1 minute'], [120, '2 minutes'], [300, '5 minutes'], [600, '10 minutes'], [1800, '30 minutes'], [3600, '1 hour']];

const EMPTY = {
  name: '', url: 'https://', method: 'GET', intervalSeconds: 300, timeoutMs: 10000, failureThreshold: 2,
  expectedStatus: '', keyword: '', publicVisible: true, alertEmail: '', webhookUrl: '',
};

export default function MonitorForm({ monitor, onSaved, onCancel }) {
  const [form, setForm] = useState(() => (monitor ? {
    ...EMPTY, ...monitor, expectedStatus: monitor.expectedStatus ?? '', keyword: monitor.keyword ?? '',
    alertEmail: monitor.alertEmail ?? '', webhookUrl: monitor.webhookUrl ?? '',
  } : EMPTY));
  const [advanced, setAdvanced] = useState(Boolean(monitor?.keyword || monitor?.expectedStatus || monitor?.webhookUrl));
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const set = (key, transform = (v) => v) => (e) =>
    setForm({ ...form, [key]: transform(e.target.type === 'checkbox' ? e.target.checked : e.target.value) });

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    const body = {
      name: form.name, url: form.url, method: form.method,
      intervalSeconds: Number(form.intervalSeconds), timeoutMs: Number(form.timeoutMs),
      failureThreshold: Number(form.failureThreshold),
      expectedStatus: form.expectedStatus === '' ? null : Number(form.expectedStatus),
      keyword: form.keyword || null, publicVisible: form.publicVisible,
      alertEmail: form.alertEmail || null, webhookUrl: form.webhookUrl || null,
    };
    try {
      const saved = await api(monitor ? `/api/monitors/${monitor.id}` : '/api/monitors',
        { method: monitor ? 'PUT' : 'POST', body });
      onSaved(saved);
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form className="card stack" onSubmit={submit}>
      <h2>{monitor ? 'Edit monitor' : 'Add a monitor'}</h2>
      <div className="grid-2">
        <label>Name
          <input value={form.name} onChange={set('name')} required maxLength={100} placeholder="Payments API" />
          <FieldError error={error} field="name" />
        </label>
        <label>Check every
          <select value={form.intervalSeconds} onChange={set('intervalSeconds')}>
            {INTERVALS.map(([s, label]) => <option key={s} value={s}>{label}</option>)}
          </select>
        </label>
      </div>
      <div className="grid-url">
        <label>Method
          <select value={form.method} onChange={set('method')}>
            <option>GET</option><option>HEAD</option><option>POST</option>
          </select>
        </label>
        <label>URL
          <input value={form.url} onChange={set('url')} required maxLength={2048} placeholder="https://api.example.com/health" />
          <FieldError error={error} field="url" />
        </label>
      </div>
      <button type="button" className="btn btn-ghost align-start" onClick={() => setAdvanced(!advanced)}>
        {advanced ? '▾' : '▸'} Assertions, timeouts and alerts
      </button>
      {advanced && (
        <div className="stack advanced">
          <div className="grid-3">
            <label>Expected status <span className="muted small">(blank = any 2xx/3xx)</span>
              <input type="number" min="100" max="599" value={form.expectedStatus} onChange={set('expectedStatus')} />
              <FieldError error={error} field="expectedStatus" />
            </label>
            <label>Timeout (ms)
              <input type="number" min="500" max="30000" step="500" value={form.timeoutMs} onChange={set('timeoutMs')} />
              <FieldError error={error} field="timeoutMs" />
            </label>
            <label>Alert after N failures
              <input type="number" min="1" max="10" value={form.failureThreshold} onChange={set('failureThreshold')} />
            </label>
          </div>
          <label>Response must contain <span className="muted small">(optional keyword)</span>
            <input value={form.keyword} onChange={set('keyword')} maxLength={200} placeholder='"status":"ok"' />
          </label>
          <div className="grid-2">
            <label>Alert email <span className="muted small">(needs SMTP configured)</span>
              <input type="email" value={form.alertEmail} onChange={set('alertEmail')} />
              <FieldError error={error} field="alertEmail" />
            </label>
            <label>Webhook URL <span className="muted small">(Slack / Discord / any HTTPS)</span>
              <input value={form.webhookUrl} onChange={set('webhookUrl')} placeholder="https://hooks.slack.com/…" />
            </label>
          </div>
          <label className="checkbox">
            <input type="checkbox" checked={form.publicVisible} onChange={set('publicVisible')} />
            Show on my public status page (the URL itself is never shown)
          </label>
        </div>
      )}
      <Alert error={error && !Object.keys(error.fieldErrors || {}).length ? error : null} />
      <div className="row-end">
        <button type="button" className="btn btn-ghost" onClick={onCancel}>Cancel</button>
        <button className="btn btn-primary" disabled={busy}>{busy ? 'Saving…' : monitor ? 'Save changes' : 'Start monitoring'}</button>
      </div>
    </form>
  );
}
