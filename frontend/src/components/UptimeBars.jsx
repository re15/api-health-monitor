import { formatDay } from '../format.js';

function level(uptime) {
  if (uptime === null || uptime === undefined) return 'none';
  if (uptime >= 99.5) return 'good';
  if (uptime >= 95) return 'warning';
  return 'critical';
}

/** One bar per day (oldest → today), coloured by that day's uptime, with a hover tooltip. */
export default function UptimeBars({ days }) {
  return (
    <div className="uptime-bars" role="list">
      {days.map((d) => (
        <span key={d.date} role="listitem" className={`day day-${level(d.uptimePercent)}`}
              title={`${formatDay(d.date)}: ${d.uptimePercent === null ? 'no data' : `${d.uptimePercent}% uptime`}`} />
      ))}
    </div>
  );
}
