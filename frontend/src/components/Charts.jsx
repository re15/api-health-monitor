import { Area, AreaChart, Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { formatDateTime, formatTick } from '../format.js';

const SERIES = '#257de0';
const CRITICAL = '#dc3c3d';
const GRID = '#e7e7e7';
const AXIS = '#c2c2c2';
const tickStyle = { fontSize: 12, fill: '#64707d' };

function LatencyTooltip({ active, payload }) {
  if (!active || !payload?.length) return null;
  const p = payload[0].payload;
  return (
    <div className="chart-tooltip">
      <div className="muted small">{formatDateTime(p.bucket)}</div>
      <div><strong>{p.avgLatencyMs == null ? '—' : `${Math.round(p.avgLatencyMs)} ms`}</strong> average</div>
      {p.maxLatencyMs != null && <div className="small">{p.maxLatencyMs} ms slowest</div>}
      <div className="small">{p.total} checks{p.total - p.successful > 0 ? `, ${p.total - p.successful} failed` : ''}</div>
    </div>
  );
}

/** Average response time per bucket. One series, so no legend; the axis label names it. */
export function LatencyChart({ series, range }) {
  return (
    <ResponsiveContainer width="100%" height={240}>
      <AreaChart data={series} margin={{ top: 8, right: 12, bottom: 0, left: 0 }}>
        <defs>
          <linearGradient id="latencyFill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor={SERIES} stopOpacity={0.25} />
            <stop offset="100%" stopColor={SERIES} stopOpacity={0.02} />
          </linearGradient>
        </defs>
        <CartesianGrid stroke={GRID} vertical={false} />
        <XAxis dataKey="bucket" tickFormatter={(v) => formatTick(v, range)} tick={tickStyle} stroke={AXIS}
               minTickGap={40} />
        <YAxis tick={tickStyle} stroke={AXIS} width={56} unit=" ms" allowDecimals={false} />
        <Tooltip content={<LatencyTooltip />} cursor={{ stroke: AXIS }} />
        <Area type="monotone" dataKey="avgLatencyMs" stroke={SERIES} strokeWidth={2} fill="url(#latencyFill)"
              connectNulls={false} isAnimationActive={false} dot={false} activeDot={{ r: 4, strokeWidth: 2, stroke: '#fff' }} />
      </AreaChart>
    </ResponsiveContainer>
  );
}

/** Failed checks per bucket, a separate chart rather than a second y-axis. */
export function FailuresChart({ series, range }) {
  const data = series.map((p) => ({ ...p, failed: p.total - p.successful }));
  if (!data.some((p) => p.failed > 0)) {
    return <p className="muted small">✓ No failed checks in this period.</p>;
  }
  return (
    <ResponsiveContainer width="100%" height={110}>
      <BarChart data={data} margin={{ top: 4, right: 12, bottom: 0, left: 0 }} barCategoryGap={2}>
        <CartesianGrid stroke={GRID} vertical={false} />
        <XAxis dataKey="bucket" tickFormatter={(v) => formatTick(v, range)} tick={tickStyle} stroke={AXIS}
               minTickGap={40} />
        <YAxis tick={tickStyle} stroke={AXIS} width={56} allowDecimals={false} />
        <Tooltip formatter={(v) => [`${v} failed`, '']} labelFormatter={(v) => formatDateTime(v)}
                 separator="" cursor={{ fill: 'rgba(0,0,0,0.04)' }} />
        <Bar dataKey="failed" fill={CRITICAL} radius={[3, 3, 0, 0]} isAnimationActive={false} />
      </BarChart>
    </ResponsiveContainer>
  );
}
