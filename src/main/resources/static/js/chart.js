// 纯 SVG 图表引擎（无第三方依赖）：折线、柱状、柏拉图、SPC 管制图、环形图
import { esc } from './ui.js';

const PALETTE = ['#1fa9e6', '#17b26a', '#f4a017', '#7c5cff', '#e5484d', '#00b8d9', '#ff8b6b'];

function niceScale(min, max) {
    if (min === max) {
        min -= 1;
        max += 1;
    }
    const range = max - min;
    const step = Math.pow(10, Math.floor(Math.log10(range / 4)));
    const candidates = [1, 2, 2.5, 5, 10];
    let tick = step;
    for (const c of candidates) {
        const t = step * c;
        if (range / t <= 6) {
            tick = t;
            break;
        }
    }
    const lo = Math.floor(min / tick) * tick;
    const hi = Math.ceil(max / tick) * tick;
    const ticks = [];
    for (let v = lo; v <= hi + 1e-9; v += tick) {
        ticks.push(Math.round(v * 1000) / 1000);
    }
    return { lo, hi, ticks };
}

function axisFrame(width, height, pad, yScale, labels, xTickEvery) {
    let svg = '';
    yScale.ticks.forEach(t => {
        const y = yScale.y(t);
        svg += `<line x1="${pad.l}" y1="${y}" x2="${width - pad.r}" y2="${y}" stroke="#eef2f7" stroke-width="1"/>`;
        svg += `<text x="${pad.l - 8}" y="${y + 4}" text-anchor="end" font-size="11" fill="#97a5b8">${t}</text>`;
    });
    const step = xTickEvery || Math.max(1, Math.ceil(labels.length / 8));
    labels.forEach((label, i) => {
        if (i % step !== 0 && i !== labels.length - 1) {
            return;
        }
        const x = pad.l + (labels.length === 1 ? (width - pad.l - pad.r) / 2
            : i * (width - pad.l - pad.r) / (labels.length - 1));
        svg += `<text x="${x}" y="${height - pad.b + 16}" text-anchor="middle" font-size="11" fill="#97a5b8">${esc(label)}</text>`;
    });
    return svg;
}

export function lineChart({ labels, series, height = 250, unit = '', yMin, yMax }) {
    const width = 760;
    const pad = { l: 52, r: 18, t: 16, b: 34 };
    const allValues = series.flatMap(s => s.data).filter(v => v !== null && v !== undefined && !isNaN(v));
    if (allValues.length === 0) {
        return '<div class="empty">暂无数据</div>';
    }
    let min = yMin !== undefined ? yMin : Math.min(...allValues);
    let max = yMax !== undefined ? yMax : Math.max(...allValues);
    const scale = niceScale(min, max);
    const y = v => pad.t + (1 - (v - scale.lo) / (scale.hi - scale.lo || 1)) * (height - pad.t - pad.b);
    const x = i => pad.l + (labels.length === 1 ? (width - pad.l - pad.r) / 2
        : i * (width - pad.l - pad.r) / (labels.length - 1));

    let svg = `<svg viewBox="0 0 ${width} ${height}" xmlns="http://www.w3.org/2000/svg">`;
    svg += axisFrame(width, height, pad, { ticks: scale.ticks, y }, labels);
    series.forEach((s, si) => {
        const color = s.color || PALETTE[si % PALETTE.length];
        const area = s.area && s.data.length > 1;
        const points = s.data.map((v, i) => (v === null || v === undefined) ? null : `${x(i)},${y(v)}`)
            .filter(Boolean);
        if (area) {
            svg += `<path d="M${x(0)},${y(scale.lo)} L${points.join(' L')} L${x(s.data.length - 1)},${y(scale.lo)} Z"
                fill="${color}" opacity="0.12"/>`;
        }
        svg += `<polyline points="${points.join(' ')}" fill="none" stroke="${color}" stroke-width="2.2"
            stroke-linejoin="round" stroke-linecap="round"/>`;
        s.data.forEach((v, i) => {
            if (v === null || v === undefined) {
                return;
            }
            svg += `<circle cx="${x(i)}" cy="${y(v)}" r="3.2" fill="#fff" stroke="${color}" stroke-width="2">
                <title>${esc(s.name)} ${esc(labels[i])}: ${v}${unit}</title></circle>`;
        });
    });
    svg += '</svg>';
    const legend = series.map((s, i) =>
        `<span><i style="background:${s.color || PALETTE[i % PALETTE.length]}"></i>${esc(s.name)}</span>`).join('');
    return '<div class="chart">' + svg + '</div><div class="chart-legend">' + legend + '</div>';
}

export function barChart({ labels, values, unit = '', colors, horizontal = false, height }) {
    if (!values || values.length === 0) {
        return '<div class="empty">暂无数据</div>';
    }
    const width = 760;
    const h = height || (horizontal ? Math.max(160, values.length * 34 + 40) : 260);
    const max = Math.max(...values, 1);
    const scale = niceScale(0, max);
    let svg = `<svg viewBox="0 0 ${width} ${h}" xmlns="http://www.w3.org/2000/svg">`;

    if (horizontal) {
        const longest = Math.max(...labels.map(l => String(l || '').length), 2);
        const pad = { l: Math.min(210, Math.max(60, longest * 12 + 18)), r: 18, t: 16, b: 12 };
        const innerH = h - pad.t - pad.b;
        const barH = innerH / values.length * 0.58;
        values.forEach((v, i) => {
            const yy = pad.t + (i + 0.5) * innerH / values.length;
            const w = (v / (scale.hi || 1)) * (width - pad.l - pad.r - 64);
            const color = (colors && colors[i]) || PALETTE[i % PALETTE.length];
            svg += `<text x="${pad.l - 8}" y="${yy + 4}" text-anchor="end" font-size="11" fill="#5b6b80">${esc(labels[i])}</text>`;
            svg += `<rect x="${pad.l}" y="${yy - barH / 2}" width="${Math.max(w, 1)}" height="${barH}" rx="4" fill="${color}"/>`;
            svg += `<text x="${pad.l + Math.max(w, 1) + 8}" y="${yy + 4}" font-size="11.5" fill="#2a3646">${v}${unit}</text>`;
        });
    } else {
        const pad = { l: 52, r: 18, t: 16, b: 44 };
        const y = v => pad.t + (1 - v / (scale.hi || 1)) * (h - pad.t - pad.b);
        scale.ticks.forEach(t => {
            svg += `<line x1="${pad.l}" y1="${y(t)}" x2="${width - pad.r}" y2="${y(t)}" stroke="#eef2f7"/>`;
            svg += `<text x="${pad.l - 8}" y="${y(t) + 4}" text-anchor="end" font-size="11" fill="#97a5b8">${t}</text>`;
        });
        const slot = (width - pad.l - pad.r) / values.length;
        values.forEach((v, i) => {
            const barW = Math.min(38, slot * 0.58);
            const cx = pad.l + slot * i + slot / 2;
            const color = (colors && colors[i]) || PALETTE[i % PALETTE.length];
            const top = y(v);
            svg += `<rect x="${cx - barW / 2}" y="${top}" width="${barW}" height="${h - pad.b - top}" rx="4" fill="${color}">
                <title>${esc(labels[i])}: ${v}${unit}</title></rect>`;
            svg += `<text x="${cx}" y="${top - 6}" text-anchor="middle" font-size="11.5" fill="#2a3646">${v}</text>`;
            const maxChars = Math.max(2, Math.min(8, Math.floor(slot / 9)));
            const full = String(labels[i] ?? '');
            const short = full.length > maxChars ? full.substring(0, maxChars - 1) + '…' : full;
            svg += `<text x="${cx}" y="${h - pad.b + 16}" text-anchor="middle" font-size="11" fill="#97a5b8">${esc(short)}
                <title>${esc(full)}</title></text>`;
        });
    }
    svg += '</svg>';
    return '<div class="chart">' + svg + '</div>';
}

/** 柏拉图：不良数柱状 + 累计百分比折线 */
export function paretoChart({ items, unit = '件' }) {
    if (!items || items.length === 0) {
        return '<div class="empty">暂无不良数据</div>';
    }
    const width = 760;
    const height = 280;
    const pad = { l: 52, r: 48, t: 18, b: 46 };
    const counts = items.map(i => Number(i.count) || 0);
    const scale = niceScale(0, Math.max(...counts, 1));
    const innerW = width - pad.l - pad.r;
    const innerH = height - pad.t - pad.b;
    const slot = innerW / items.length;
    const yCount = v => pad.t + (1 - v / (scale.hi || 1)) * innerH;
    const yPct = v => pad.t + (1 - v / 100) * innerH;

    let svg = `<svg viewBox="0 0 ${width} ${height}" xmlns="http://www.w3.org/2000/svg">`;
    scale.ticks.forEach(t => {
        svg += `<line x1="${pad.l}" y1="${yCount(t)}" x2="${width - pad.r}" y2="${yCount(t)}" stroke="#eef2f7"/>`;
        svg += `<text x="${pad.l - 8}" y="${yCount(t) + 4}" text-anchor="end" font-size="11" fill="#97a5b8">${t}</text>`;
    });
    [0, 25, 50, 75, 100].forEach(p => {
        svg += `<text x="${width - pad.r + 8}" y="${yPct(p) + 4}" font-size="11" fill="#f4a017">${p}%</text>`;
    });
    const linePoints = [];
    items.forEach((item, i) => {
        const cx = pad.l + slot * i + slot / 2;
        const barW = Math.min(52, slot * 0.62);
        const top = yCount(item.count);
        const isTop = i < 3;
        svg += `<rect x="${cx - barW / 2}" y="${top}" width="${barW}" height="${pad.t + innerH - top}" rx="4"
            fill="${isTop ? '#e5484d' : '#7fa8cd'}" opacity="${isTop ? 0.92 : 0.75}">
            <title>${esc(item.name)}：${item.count}${unit}</title></rect>`;
        svg += `<text x="${cx}" y="${top - 6}" text-anchor="middle" font-size="11.5" fill="#2a3646">${item.count}</text>`;
        // 项数越多每根柱子越窄，标签长度按槽位宽度自适应，避免横轴文字重叠。
        const maxChars = Math.max(2, Math.min(7, Math.floor(slot / 12)));
        const fullName = String(item.name || '');
        const label = fullName.length > maxChars ? fullName.substring(0, maxChars - 1) + '…' : fullName;
        svg += `<text x="${cx}" y="${height - pad.b + 16}" text-anchor="middle" font-size="11" fill="#5b6b80">${esc(label)}
            <title>${esc(item.name)}</title></text>`;
        linePoints.push(`${cx},${yPct(item.cumulative)}`);
    });
    svg += `<polyline points="${linePoints.join(' ')}" fill="none" stroke="#f4a017" stroke-width="2.2"/>`;
    items.forEach((item, i) => {
        const cx = pad.l + slot * i + slot / 2;
        svg += `<circle cx="${cx}" cy="${yPct(item.cumulative)}" r="3.2" fill="#fff" stroke="#f4a017" stroke-width="2">
            <title>累计 ${item.cumulative}%</title></circle>`;
    });
    svg += `<line x1="${pad.l}" y1="${yPct(80)}" x2="${width - pad.r}" y2="${yPct(80)}"
        stroke="#f4a017" stroke-dasharray="5 4" stroke-width="1.2" opacity="0.7"/>`;
    svg += '</svg>';
    return '<div class="chart">' + svg + '</div>'
        + '<div class="chart-legend"><span><i style="background:#e5484d"></i>不良数量（TOP3）</span>'
        + '<span><i style="background:#7fa8cd"></i>其它不良</span>'
        + '<span><i style="background:#f4a017"></i>累计占比</span>'
        + '<span style="color:#f4a017">虚线为 80% 关键少数线</span></div>';
}

/** SPC 管制图：折线 + 控制限 + 判异点标红 */
export function controlChart(chart) {
    const points = (chart.points || []).map(p => p.value);
    if (points.length === 0) {
        return '<div class="empty">该参数暂无 SPC 数据</div>';
    }
    const width = 780;
    const height = 320;
    const pad = { l: 56, r: 100, t: 18, b: 40 };
    const cl = Number(chart.cl);
    const ucl = Number(chart.ucl);
    const lcl = Number(chart.lcl);
    const usl = chart.usl === null || chart.usl === undefined ? null : Number(chart.usl);
    const lsl = chart.lsl === null || chart.lsl === undefined ? null : Number(chart.lsl);
    const candidates = points.concat([ucl, lcl]);
    if (usl !== null) {
        candidates.push(usl);
    }
    if (lsl !== null) {
        candidates.push(lsl);
    }
    const scale = niceScale(Math.min(...candidates), Math.max(...candidates));
    const innerW = width - pad.l - pad.r;
    const innerH = height - pad.t - pad.b;
    const x = i => pad.l + (points.length === 1 ? innerW / 2 : i * innerW / (points.length - 1));
    const y = v => pad.t + (1 - (v - scale.lo) / (scale.hi - scale.lo || 1)) * innerH;

    let svg = `<svg viewBox="0 0 ${width} ${height}" xmlns="http://www.w3.org/2000/svg">`;
    scale.ticks.forEach(t => {
        svg += `<line x1="${pad.l}" y1="${y(t)}" x2="${width - pad.r}" y2="${y(t)}" stroke="#eef2f7"/>`;
        svg += `<text x="${pad.l - 8}" y="${y(t) + 4}" text-anchor="end" font-size="11" fill="#97a5b8">${t}</text>`;
    });
    const limitLine = (v, color, label, dash) => {
        if (v === null || v === undefined || isNaN(v)) {
            return '';
        }
        return `<line x1="${pad.l}" y1="${y(v)}" x2="${width - pad.r}" y2="${y(v)}" stroke="${color}"
            stroke-width="1.4" ${dash ? 'stroke-dasharray="6 4"' : ''}/>
            <text x="${width - pad.r + 8}" y="${y(v) + 4}" font-size="11" fill="${color}">${label} ${Math.round(v * 1000) / 1000}</text>`;
    };
    svg += limitLine(usl, '#e5484d', 'USL', true);
    svg += limitLine(ucl, '#f4a017', 'UCL', false);
    svg += limitLine(cl, '#17b26a', 'CL', true);
    svg += limitLine(lcl, '#f4a017', 'LCL', false);
    svg += limitLine(lsl, '#e5484d', 'LSL', true);

    const line = points.map((v, i) => `${x(i)},${y(v)}`).join(' ');
    svg += `<polyline points="${line}" fill="none" stroke="#1fa9e6" stroke-width="2.1" stroke-linejoin="round"/>`;
    points.forEach((v, i) => {
        const bad = v > ucl || v < lcl;
        svg += `<circle cx="${x(i)}" cy="${y(v)}" r="${bad ? 4.6 : 3}" fill="${bad ? '#e5484d' : '#fff'}"
            stroke="${bad ? '#e5484d' : '#1fa9e6'}" stroke-width="2">
            <title>第${i + 1}点：${v}${chart.unit || ''} ${bad ? '(超出控制限)' : ''}</title></circle>`;
    });
    const step = Math.max(1, Math.ceil(points.length / 10));
    points.forEach((v, i) => {
        if (i % step !== 0 && i !== points.length - 1) {
            return;
        }
        svg += `<text x="${x(i)}" y="${height - pad.b + 16}" text-anchor="middle" font-size="11" fill="#97a5b8">${i + 1}</text>`;
    });
    svg += '</svg>';
    return '<div class="chart">' + svg + '</div>';
}

export function donut({ items, size = 190, thickness = 26, centerLabel, centerValue }) {
    const total = items.reduce((sum, i) => sum + (Number(i.value) || 0), 0);
    if (total <= 0) {
        return '<div class="empty">暂无数据</div>';
    }
    const r = (size - thickness) / 2;
    const cx = size / 2;
    const cy = size / 2;
    const circumference = 2 * Math.PI * r;
    let offset = 0;
    let svg = `<svg viewBox="0 0 ${size} ${size}" width="${size}" height="${size}" xmlns="http://www.w3.org/2000/svg">
        <circle cx="${cx}" cy="${cy}" r="${r}" fill="none" stroke="#eef2f7" stroke-width="${thickness}"/>`;
    items.forEach((item, i) => {
        const value = Number(item.value) || 0;
        if (value <= 0) {
            return;
        }
        const len = value / total * circumference;
        const color = item.color || PALETTE[i % PALETTE.length];
        svg += `<circle cx="${cx}" cy="${cy}" r="${r}" fill="none" stroke="${color}" stroke-width="${thickness}"
            stroke-dasharray="${len} ${circumference - len}" stroke-dashoffset="${-offset}"
            transform="rotate(-90 ${cx} ${cy})" stroke-linecap="butt">
            <title>${esc(item.name)}：${value}</title></circle>`;
        offset += len;
    });
    svg += `<text x="${cx}" y="${cy - 2}" text-anchor="middle" font-size="24" font-weight="700" fill="#2a3646">${esc(centerValue || total)}</text>`;
    svg += `<text x="${cx}" y="${cy + 18}" text-anchor="middle" font-size="11.5" fill="#97a5b8">${esc(centerLabel || '合计')}</text>`;
    svg += '</svg>';
    const legend = items.map((item, i) =>
        `<span><i style="background:${item.color || PALETTE[i % PALETTE.length]}"></i>${esc(item.name)} ${item.value}</span>`).join('');
    return '<div style="display:flex;align-items:center;gap:22px;flex-wrap:wrap">'
        + '<div>' + svg + '</div>'
        + '<div class="chart-legend" style="flex-direction:column;gap:8px;margin-top:0">' + legend + '</div></div>';
}

export function gauge(value, label, size = 170) {
    const v = Math.max(0, Math.min(1, Number(value) || 0));
    const r = size / 2 - 16;
    const cx = size / 2;
    const cy = size / 2;
    const start = Math.PI * 0.75;
    const end = Math.PI * 2.25;
    const angle = start + (end - start) * v;
    const arc = (a0, a1) => {
        const x0 = cx + r * Math.cos(a0);
        const y0 = cy + r * Math.sin(a0);
        const x1 = cx + r * Math.cos(a1);
        const y1 = cy + r * Math.sin(a1);
        const large = (a1 - a0) > Math.PI ? 1 : 0;
        return `M${x0},${y0} A${r},${r} 0 ${large} 1 ${x1},${y1}`;
    };
    const color = v >= 0.85 ? '#17b26a' : (v >= 0.65 ? '#f4a017' : '#e5484d');
    return `<svg viewBox="0 0 ${size} ${size}" width="${size}" height="${size}" xmlns="http://www.w3.org/2000/svg">
        <path d="${arc(start, end)}" fill="none" stroke="#eef2f7" stroke-width="14" stroke-linecap="round"/>
        <path d="${arc(start, angle)}" fill="none" stroke="${color}" stroke-width="14" stroke-linecap="round"/>
        <text x="${cx}" y="${cy + 8}" text-anchor="middle" font-size="26" font-weight="700" fill="${color}">
            ${Math.round(v * 1000) / 10}%</text>
        <text x="${cx}" y="${cy + 30}" text-anchor="middle" font-size="12" fill="#97a5b8">${esc(label || '')}</text>
    </svg>`;
}
