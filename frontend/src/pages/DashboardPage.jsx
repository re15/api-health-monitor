import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../api.js';
import { formatDuration, formatInterval, formatMs, formatPercent, hostOf, timeAgo } from '../format.js';
import Alert from '../components/Alert.jsx';
import MonitorForm from '../components/MonitorForm.jsx';
import Sparkline from '../components/Sparkline.jsx';
import StatusBadge from '../components/StatusBadge.jsx';

const REFRESH_MS = 15000;

function SummaryTiles({ summary }) {
  if (!summary) return null;
  const s = summary.byStatus || {};
  return (
    <div className="tiles">
      <div className="tile"><span className="tile-label">Monitors</span><span className="tile-value">{summary.total}</span></div>
      <div className="tile"><span className="tile-label">Up</span><span className="tile-value text-good">● {s.UP || 0}</span></div>
      <div className="tile"><span className="tile-label">Down</span><span className={`tile-value${s.DOWN ? ' text-critical' : ''}`}>▲ {s.DOWN || 0}</span></div>
      <div className="tile"><span className="tile-label">Open incidents</span><span className="tile-value">{summary.openIncidents}</span></div>
      <div className="tile"><span className="tile-label">Uptime, 24h</span><span className="tile-value">{formatPercent(summary.uptime24h)}</span>
        <span className="tile-sub">{summary.checks24h?.toLocaleString()} checks</span></div>
    </div>
  );
}

export default function DashboardPage() {
  const [cards, setCards] = useState(null);
  const [summary, setSummary] = useState(null);
  const [incidents, setIncidents] = useState([]);
  const [error, setError] = useState(null);
  const [adding, setAdding] = useState(false);
  const navigate = useNavigate();

  const load = useCallback(() => {
    api('/api/monitors').then((c) => { setCards(c); setError(null); }).catch(setError);
    api('/api/dashboard').then(setSummary).catch(() => {});
    api('/api/incidents').then((i) => setIncidents(i.slice(0, 5))).catch(() => {});
  }, []);

  useEffect(() => {
    load();
    const timer = setInterval(load, REFRESH_MS);
    return () => clearInterval(timer);
  }, [load]);

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <h1>Monitors</h1>
          <p className="muted small">Refreshes every {REFRESH_MS / 1000} seconds</p>
        </div>
        {!adding && <button className="btn btn-primary" onClick={() => setAdding(true)}>+ Add monitor</button>}
      </div>
      {adding && <MonitorForm onSaved={(m) => navigate(`/monitors/${m.id}`)} onCancel={() => setAdding(false)} />}
      <Alert error={error} />
      <SummaryTiles summary={summary} />
      {cards === null && !error && <p className="muted">Loading monitors…</p>}
      {cards?.length === 0 && !adding && (
        <div className="card empty">
          <p>No monitors yet. Add your first endpoint to start tracking uptime.</p>
          <button className="btn btn-primary" onClick={() => setAdding(true)}>Add a monitor</button>
        </div>
      )}
      {cards?.length > 0 && (
        <div className="card monitor-table" role="table" aria-label="Monitors">
          <div className="monitor-row header" role="row">
            <span role="columnheader">Monitor</span><span role="columnheader">Status</span>
            <span role="columnheader">Last 30 checks</span><span role="columnheader">Uptime 24h</span>
            <span role="columnheader">Avg 24h</span><span role="columnheader">Last check</span>
          </div>
          {cards.map(({ monitor: m, uptime24h, avgLatencyMs24h, recent }) => (
            <Link key={m.id} to={`/monitors/${m.id}`} className="monitor-row" role="row">
              <span className="monitor-name">
                <strong>{m.name}</strong>
                <span className="muted small">{m.method} {hostOf(m.url)} · every {formatInterval(m.intervalSeconds)}</span>
                {m.sslDaysLeft != null && m.sslDaysLeft < 21 && <span className="badge badge-warning">⚠ SSL expires in {m.sslDaysLeft}d</span>}
              </span>
              <span><StatusBadge status={m.status} /></span>
              <span><Sparkline checks={recent} /></span>
              <span>{formatPercent(uptime24h)}</span>
              <span>{formatMs(avgLatencyMs24h)}</span>
              <span className="small muted" title={m.lastError || ''}>{timeAgo(m.lastCheckedAt)}</span>
            </Link>
          ))}
        </div>
      )}
      {incidents.length > 0 && (
        <section className="card">
          <h3>Recent incidents</h3>
          <ul className="list">
            {incidents.map((i) => (
              <li key={i.id} className="list-row">
                <div>
                  <Link to={`/monitors/${i.monitorId}`}><strong>{i.monitorName}</strong></Link>
                  <div className="muted small">{i.cause}</div>
                </div>
                <div className="right small">
                  {i.open ? <span className="status status-down">▲ Ongoing</span> : <span className="status status-up">✓ Resolved</span>}
                  <div className="muted">{timeAgo(i.startedAt)} · {formatDuration(i.durationSeconds)}</div>
                </div>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
