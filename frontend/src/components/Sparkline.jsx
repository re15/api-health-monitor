/**
 * Last N checks as thin bars: height = latency relative to the slowest, failures drawn full
 * height in the critical colour. Hover shows each check's details.
 */
export default function Sparkline({ checks, width = 180, height = 32 }) {
  if (!checks?.length) return <div className="sparkline-empty muted small">No checks yet</div>;
  const max = Math.max(...checks.map((c) => c.latencyMs || 0), 1);
  const gap = 2;
  const barWidth = Math.max(2, (width - gap * (checks.length - 1)) / checks.length);
  return (
    <svg width={width} height={height} className="sparkline" role="img"
         aria-label={`${checks.filter((c) => !c.success).length} failed of last ${checks.length} checks`}>
      {checks.map((c, i) => {
        const h = c.success ? Math.max(3, ((c.latencyMs || 0) / max) * height) : height;
        return (
          <rect key={i} x={i * (barWidth + gap)} y={height - h} width={barWidth} height={h} rx={1.5}
                className={c.success ? 'spark-ok' : 'spark-fail'}>
            <title>{`${new Date(c.checkedAt).toLocaleString()} · ${c.success ? `${c.latencyMs} ms` : 'failed'}`}</title>
          </rect>
        );
      })}
    </svg>
  );
}
