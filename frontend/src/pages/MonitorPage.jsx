import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../api.js';
import { formatDateTime, formatDuration, formatInterval, formatMs, formatPercent, timeAgo } from '../format.js';
import Alert from '../components/Alert.jsx';
import { FailuresChart, LatencyChart } from '../components/Charts.jsx';
import MonitorForm from '../components/MonitorForm.jsx';
import StatusBadge from '../components/StatusBadge.jsx';

const RANGES = ['24h', '7d', '30d'];

function ChecksTable({ id }) {
  const [page, setPage] = useState(0);
  const [failuresOnly, setFailuresOnly] = useState(false);
  const [data, setData] = useState(null);

  useEffect(() => {
    api(`/api/monitors/${id}/checks?page=${page}&size=15&failuresOnly=${failuresOnly}`).then(setData).catch(() => {});
  }, [id, page, failuresOnly]);

  return (
    <section className="card">
      <div className="row-between">
        <h3>Check log</h3>
        <label className="checkbox small">
          <input type="checkbox" checked={failuresOnly} onChange={(e) => { setFailuresOnly(e.target.checked); setPage(0); }} />
          Failures only
        </label>
      </div>
      <table className="table">
        <thead><tr><th>Time</th><th>Result</th><th>HTTP</th><th>Latency</th><th>Details</th></tr></thead>
        <tbody>
          {data?.items.map((c) => (
            <tr key={c.checkedAt}>
              <td>{formatDateTime(c.checkedAt)}</td>
              <td>{c.success ? <span className="status status-up">✓ OK</span> : <span className="status status-down">✕ Failed</span>}</td>
              <td>{c.statusCode ?? '—'}</td>
              <td>{formatMs(c.latencyMs)}</td>
              <td className="muted small">{c.error || ''}</td>
            </tr>
          ))}
          {data?.items.length === 0 && <tr><td colSpan={5} className="muted">No checks to show.</td></tr>}
        </tbody>
      </table>
      {data && data.totalPages > 1 && (
        <div className="row-end small">
          <button className="btn btn-small" disabled={page === 0} onClick={() => setPage(page - 1)}>← Newer</button>
          <span className="muted">Page {page + 1} of {data.totalPages}</span>
          <button className="btn btn-small" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Older →</button>
        </div>
      )}
    </section>
  );
}

export default function MonitorPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [monitor, setMonitor] = useState(null);
  const [range, setRange] = useState('24h');
  const [stats, setStats] = useState(null);
  const [incidents, setIncidents] = useState([]);
  const [error, setError] = useState(null);
  const [editing, setEditing] = useState(false);
  const [checking, setChecking] = useState(false);
  const [lastResult, setLastResult] = useState(null);
  const [refreshKey, setRefreshKey] = useState(0);

  const base = `/api/monitors/${id}`;
  const reload = useCallback(() => {
    api(base).then(setMonitor).catch(setError);
    api(`${base}/incidents`).then(setIncidents).catch(() => {});
  }, [base]);

  useEffect(reload, [reload]);
  useEffect(() => {
    setStats(null);
    api(`${base}/stats?range=${range}`).then(setStats).catch(setError);
  }, [base, range, refreshKey]);

  const action = async (path) => {
    try {
      setMonitor(await api(`${base}/${path}`, { method: 'POST' }));
      reload();
    } catch (err) {
      setError(err);
    }
  };

  const checkNow = async () => {
    setChecking(true);
    try {
      setLastResult(await api(`${base}/check`, { method: 'POST' }));
      reload();
      setRefreshKey((k) => k + 1);
    } catch (err) {
      setError(err);
    } finally {
      setChecking(false);
    }
  };

  const remove = async () => {
    if (!window.confirm(`Delete "${monitor.name}" and all its history?`)) return;
    try {
      await api(base, { method: 'DELETE' });
      navigate('/');
    } catch (err) {
      setError(err);
    }
  };

  if (error?.status === 404) return <div className="card empty"><p>Monitor not found.</p><Link to="/">Back</Link></div>;
  if (!monitor) return <><Alert error={error} /><p className="muted">Loading…</p></>;

  if (editing) {
    return <MonitorForm monitor={monitor} onCancel={() => setEditing(false)}
                        onSaved={(m) => { setMonitor(m); setEditing(false); setRefreshKey((k) => k + 1); }} />;
  }

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <Link to="/" className="muted small">← All monitors</Link>
          <h1 className="row">{monitor.name} <StatusBadge status={monitor.status} large /></h1>
          <p className="muted small mono">{monitor.method} {monitor.url}</p>
          <p className="muted small">
            Every {formatInterval(monitor.intervalSeconds)} · timeout {monitor.timeoutMs} ms · alert after {monitor.failureThreshold} failures
            {monitor.keyword && <> · must contain “{monitor.keyword}”</>}
            {monitor.expectedStatus && <> · expects HTTP {monitor.expectedStatus}</>}
          </p>
        </div>
        <div className="row wrap">
          <button className="btn" onClick={checkNow} disabled={checking}>{checking ? 'Checking…' : '↻ Check now'}</button>
          {monitor.enabled
            ? <button className="btn" onClick={() => action('pause')}>❚❚ Pause</button>
            : <button className="btn" onClick={() => action('resume')}>▶ Resume</button>}
          <button className="btn" onClick={() => setEditing(true)}>Edit</button>
          <button className="btn btn-danger-ghost" onClick={remove}>Delete</button>
        </div>
      </div>
      <Alert error={error} />
      {lastResult && (
        <Alert kind={lastResult.success ? 'success' : 'error'}>
          {lastResult.success ? `✓ Up: HTTP ${lastResult.statusCode} in ${lastResult.latencyMs} ms` : `✕ Failed: ${lastResult.error}`}
        </Alert>
      )}
      {monitor.status === 'DOWN' && monitor.lastError && <Alert kind="error">▲ Currently failing: {monitor.lastError}</Alert>}

      <div className="tiles">
        <div className="tile"><span className="tile-label">Uptime ({range})</span><span className="tile-value">{formatPercent(stats?.uptimePercent)}</span>
          <span className="tile-sub">{stats ? `${stats.failedChecks} of ${stats.checks} checks failed` : ''}</span></div>
        <div className="tile"><span className="tile-label">Avg response</span><span className="tile-value">{formatMs(stats?.avgLatencyMs)}</span></div>
        <div className="tile"><span className="tile-label">p95 response</span><span className="tile-value">{formatMs(stats?.p95LatencyMs)}</span></div>
        <div className="tile"><span className="tile-label">Last check</span><span className="tile-value small-value">{timeAgo(monitor.lastCheckedAt)}</span>
          <span className="tile-sub">{monitor.enabled ? `next ${timeAgo(monitor.nextCheckAt)}` : 'paused'}</span></div>
        <div className="tile"><span className="tile-label">SSL certificate</span>
          <span className={`tile-value small-value${monitor.sslDaysLeft != null && monitor.sslDaysLeft < 21 ? ' text-warning' : ''}`}>
            {monitor.sslDaysLeft == null ? '—' : `${monitor.sslDaysLeft} days left`}</span></div>
      </div>

      <section className="card">
        <div className="row-between">
          <h3>Response time</h3>
          <div className="segmented" role="tablist" aria-label="Time range">
            {RANGES.map((r) => (
              <button key={r} role="tab" aria-selected={range === r} className={range === r ? 'active' : ''}
                      onClick={() => setRange(r)}>{r}</button>
            ))}
          </div>
        </div>
        {!stats ? <p className="muted">Loading chart…</p>
          : stats.series.length === 0 ? <p className="muted">No checks in this period yet.</p>
            : <LatencyChart series={stats.series} range={range} />}
        <h4 className="chart-title">Failed checks</h4>
        {stats && <FailuresChart series={stats.series} range={range} />}
      </section>

      <section className="card">
        <h3>Incidents</h3>
        {incidents.length === 0 && <p className="muted">No incidents recorded. 🎉</p>}
        <ul className="list">
          {incidents.map((i) => (
            <li key={i.id} className="list-row">
              <div>
                {i.open ? <span className="status status-down">▲ Ongoing</span> : <span className="status status-up">✓ Resolved</span>}
                <span className="small"> {i.cause}</span>
              </div>
              <div className="right small muted">
                {formatDateTime(i.startedAt)} · lasted {formatDuration(i.durationSeconds)} · {i.failedChecks} failed checks
              </div>
            </li>
          ))}
        </ul>
      </section>
      <ChecksTable id={id} key={refreshKey} />
    </div>
  );
}
