import { useState } from "react";
import { formatInrCompact, formatInrExact } from "../../util/formatCurrency";
import "./ActualVsPredictedChart.css";

const ActualVsPredictedChart = ({ series = [], report = null }) => {
  const [selectedIndex, setSelectedIndex] = useState(null);
  if (!Array.isArray(series) || series.length === 0) {
    return (
      <div className="p-3 rounded-3 bg-dark border border-secondary text-secondary small">
        Not enough sales history yet to plot Actual vs Predicted revenue.
      </div>
    );
  }

  const width = 680;
  const height = 210;
  const padL = 52;
  const padR = 16;
  const padT = 18;
  const padB = 30;
  const innerW = width - padL - padR;
  const innerH = height - padT - padB;

  const maxVal = Math.max(
    1,
    ...series.map((p) => Math.max(Number(p.actualSales) || 0, Number(p.predictedSales) || 0))
  );

  const xFor = (idx) =>
    series.length <= 1 ? padL + innerW / 2 : padL + (idx / (series.length - 1)) * innerW;
  const yFor = (val) => padT + innerH - (Math.max(0, Number(val) || 0) / maxVal) * innerH;

  const predPoints = series.map((p, i) => `${xFor(i).toFixed(1)},${yFor(p.predictedSales).toFixed(1)}`).join(" ");
  const actualSegments = [];
  series.forEach((p, i) => {
    if (p.actualSales !== null && p.actualSales !== undefined) {
      actualSegments.push(`${xFor(i).toFixed(1)},${yFor(p.actualSales).toFixed(1)}`);
    }
  });

  const forecastStartIdx = series.findIndex((p) => p.type === "FORECAST");
  const forecastDividerX = forecastStartIdx > 0 ? (xFor(forecastStartIdx - 1) + xFor(forecastStartIdx)) / 2 : null;
  const selectedPoint = selectedIndex === null ? null : series[selectedIndex];
  const reportAccuracy = Number(report?.accuracyPercent);
  const accuracyBadgeClass = reportAccuracy >= 80
    ? "bg-success text-white"
    : reportAccuracy >= 50 ? "bg-warning text-dark" : "bg-danger text-white";
  const selectPoint = (index) => setSelectedIndex(index);
  const selectPointFromKeyboard = (event, index) => {
    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      selectPoint(index);
    }
  };
  const selectedDate = selectedPoint?.date
    ? new Intl.DateTimeFormat(undefined, { day: "numeric", month: "short", year: "numeric" })
      .format(new Date(`${selectedPoint.date}T00:00:00`))
    : selectedPoint?.label;
  const hasActual = selectedPoint?.actualSales !== null && selectedPoint?.actualSales !== undefined;
  const absoluteDifference = hasActual && !selectedPoint?.actualIsPartial
    ? Math.abs(Number(selectedPoint.actualSales) - Number(selectedPoint.predictedSales))
    : null;

  return (
    <div className="p-3 rounded-4 bg-dark border border-secondary">
      <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 mb-2">
        <div>
          <h6 className="mb-0 text-light fw-bold">
            <i className="bi bi-activity me-2 text-info"></i>
            Actual vs Predicted Sales
          </h6>
        </div>
        <div className="d-flex flex-wrap align-items-center gap-2 small">
          <span className="d-inline-flex align-items-center gap-1 text-warning">
            <span style={{ width: 12, height: 3, background: "#f59e0b", display: "inline-block" }} />
            Actual
          </span>
          <span className="d-inline-flex align-items-center gap-1 text-info">
            <span style={{ width: 12, height: 0, borderTop: "2px dashed #38bdf8", display: "inline-block" }} />
            Predicted
          </span>
        </div>
      </div>

      {report && (
        <div className="d-flex flex-wrap gap-2 mb-2">
          <span className="badge bg-info text-dark">
            Next 7d Forecast: {formatInrCompact(report.next7DaysPredictedRevenue || 0)}
          </span>
          {report.accuracyPercent !== null && report.accuracyPercent !== undefined && Number(report.accuracyPercent) > 0 && (
            <span className={`badge ${accuracyBadgeClass} bg-opacity-75`} title="Measured against actual sales on the completed historical forecast days.">
              Forecast accuracy: {report.accuracyPercent}%
            </span>
          )}
          <span className="badge bg-secondary" title={`Mean absolute sales difference across ${report.evaluatedDays || 0} completed backtest days. Zero-sales days are included; today's partial sales are excluded.`}>
            Avg daily forecast error: {formatInrCompact(report.maeRupees || 0)}
          </span>
        </div>
      )}
      <div className="chart-selection-hint"><i className="bi bi-cursor" aria-hidden="true" /> Select any dot to inspect its sales values.</div>
      <div className="w-100 overflow-x-auto">
        <svg viewBox={`0 0 ${width} ${height}`} className="w-100" style={{ minWidth: "460px", maxHeight: "220px" }}>
          {[0, 0.5, 1].map((ratio) => {
            const y = padT + innerH * (1 - ratio);
            const val = maxVal * ratio;
            return (
              <g key={ratio}>
                <line x1={padL} y1={y} x2={width - padR} y2={y} stroke="rgba(148,163,184,0.18)" strokeWidth="1" />
                <text x={padL - 6} y={y + 4} textAnchor="end" fill="#94a3b8" fontSize="10">
                  {formatInrCompact(val)}
                </text>
              </g>
            );
          })}

          {forecastDividerX !== null && (
            <g>
              <rect
                x={forecastDividerX}
                y={padT}
                width={width - padR - forecastDividerX}
                height={innerH}
                fill="rgba(56, 189, 248, 0.06)"
              />
              <line
                x1={forecastDividerX}
                y1={padT}
                x2={forecastDividerX}
                y2={height - padB}
                stroke="rgba(56,189,248,0.45)"
                strokeDasharray="4 4"
              />
              <text x={forecastDividerX + 6} y={padT + 12} fill="#7dd3fc" fontSize="10" fontWeight="600">
                7-Day Forecast →
              </text>
            </g>
          )}

          <polyline
            fill="none"
            stroke="#38bdf8"
            strokeWidth="2.2"
            strokeDasharray="5 4"
            points={predPoints}
          />
          {actualSegments.length > 1 && (
            <polyline
              fill="none"
              stroke="#f59e0b"
              strokeWidth="2.5"
              points={actualSegments.join(" ")}
            />
          )}

          {series.map((p, i) => {
            const cx = xFor(i);
            const showLabel = i % 3 === 0 || i === series.length - 1;
            return (
              <g key={p.date || i}>
                <circle
                  className={`chart-point-hit-area ${selectedIndex === i ? "selected" : ""}`}
                  cx={cx}
                  cy={yFor(p.predictedSales)}
                  r="9"
                  role="button"
                  tabIndex={0}
                  aria-label={`${p.date}: predicted sales ${formatInrExact(p.predictedSales)}. Select for details.`}
                  onClick={() => selectPoint(i)}
                  onKeyDown={(event) => selectPointFromKeyboard(event, i)}
                />
                <circle cx={cx} cy={yFor(p.predictedSales)} r="3.4" fill="#38bdf8" className="chart-point-visible">
                  <title>{`${p.date}: Predicted ${formatInrExact(p.predictedSales)}`}</title>
                </circle>
                {p.actualSales !== null && p.actualSales !== undefined && (
                  <>
                    <circle
                      className={`chart-point-hit-area ${selectedIndex === i ? "selected" : ""}`}
                      cx={cx}
                      cy={yFor(p.actualSales)}
                      r="9"
                      role="button"
                      tabIndex={0}
                      aria-label={`${p.date}: actual sales ${formatInrExact(p.actualSales)}${p.actualIsPartial ? " so far" : ""}. Select for details.`}
                      onClick={() => selectPoint(i)}
                      onKeyDown={(event) => selectPointFromKeyboard(event, i)}
                    />
                    <circle cx={cx} cy={yFor(p.actualSales)} r="3.8" fill="#f59e0b" className="chart-point-visible">
                    <title>{`${p.date}: Actual ${formatInrExact(p.actualSales)}`}</title>
                    </circle>
                  </>
                )}
                {showLabel && (
                  <text x={cx} y={height - 8} textAnchor="middle" fill="#94a3b8" fontSize="9.5">
                    {p.label}
                  </text>
                )}
              </g>
            );
          })}
        </svg>
      </div>

      {selectedPoint && (
        <div className="chart-point-detail" aria-live="polite">
          <div className="chart-point-date">
            <span>{selectedPoint.type === "FORECAST" ? "FORECAST DATE" : "SELECTED DATE"}</span>
            <strong>{selectedDate}</strong>
          </div>
          <div className="chart-point-value actual">
            <span>{selectedPoint.actualIsPartial ? "Sales so far" : "Actual sales"}</span>
            <strong>{hasActual ? formatInrExact(selectedPoint.actualSales) : "Not available yet"}</strong>
          </div>
          <div className="chart-point-value predicted">
            <span>Predicted sales</span>
            <strong>{formatInrExact(selectedPoint.predictedSales)}</strong>
          </div>
          {absoluteDifference !== null && (
            <div className="chart-point-value difference">
              <span>Absolute difference</span>
              <strong>{formatInrExact(absoluteDifference)}</strong>
            </div>
          )}
          <button type="button" className="chart-point-clear" onClick={() => setSelectedIndex(null)} aria-label="Close point details">
            <i className="bi bi-x-lg" aria-hidden="true" />
          </button>
        </div>
      )}
    </div>
  );
};

export default ActualVsPredictedChart;
