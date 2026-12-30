import { get } from '../api.js';
import { esc, fmtTime, statusTag, progressHtml, tableHtml, $ } from '../ui.js';
import { lineChart, paretoChart, donut, gauge } from '../chart.js';

export const title = '生产驾驶舱';

export async function render(root) {
    const res = await get('/api/report/dashboard');
    const data = res.data;
    const kpi = data.kpi;
    const deviceStatus = data.deviceStatus || {};
    const dataDate = data.dataDate || '';
    const dataIsToday = data.dataIsToday !== false;
    const outputLabel = dataIsToday ? '今日产量（整机完工）' : '最近生产日产量';
    const dayWord = dataIsToday ? '今日' : '当日';
    let briefing = null;
    try {
        briefing = (await get('/api/ai/briefing')).data;
    } catch (e) {
        briefing = null;
    }
    let devices = [];
    try {
        devices = (await get('/api/device-base/list')).data || [];
    } catch (e) {
        devices = [];
    }
    // 设备段只用于展示构成，与状态统计使用同一份设备台账。
    const segDefs = [
        { name: 'SMT 贴装 / 检测', types: ['SMT_MOUNT', 'SMT_PRINT', 'SMT_MARK', 'BAKE', 'SPI', 'AOI', 'XRAY'], color: '#2563eb' },
        { name: 'COB 封装', types: ['AA', 'DISPENSE', 'PLASMA', 'UV', 'WIRE_BOND'], color: '#10b981' },
        { name: '测试 / 终检', types: ['TEST'], color: '#f59e0b' },
        { name: '包装入库', types: ['PACK'], color: '#7c3aed' }
    ];
    const knownTypes = new Set(segDefs.flatMap(s => s.types));
    const segCounts = segDefs.map(s => ({ ...s, count: devices.filter(d => s.types.includes(d.deviceType)).length }));
    const otherCount = devices.filter(d => !knownTypes.has(d.deviceType)).length;
    if (otherCount > 0) {
        segCounts.push({ name: '其他设备', types: [], color: '#94a3b8', count: otherCount });
    }
    const segTotal = segCounts.reduce((sum, s) => sum + s.count, 0);
    const segHtml = devices.length ? segCounts.filter(s => s.count > 0).map(s => `
        <div class="device-seg-row">
            <span class="device-seg-name">${esc(s.name)}</span>
            <span class="device-seg-track"><i style="width:${segTotal ? Math.round(s.count * 100 / segTotal) : 0}%;background:${s.color}"></i></span>
            <b>${s.count}</b>
        </div>`).join('') : '<div class="empty" style="padding:8px 0">暂无设备清单</div>';
    const deviceState = {
        RUNNING: { label: '运行中', cls: 'run' }, FAULT: { label: '故障', cls: 'fault' },
        STOP: { label: '停机', cls: 'stop' }, MAINT: { label: '保养中', cls: 'maint' }
    };
    const tilesHtml = devices.map(d => {
        const st = deviceState[d.status] || { label: d.status || '未知', cls: 'stop' };
        return `<div class="device-tile ${st.cls}" title="${esc((d.deviceCode || '') + ' · ' + (d.deviceName || '') + ' · ' + st.label)}"><i></i><span>${esc(d.deviceCode || '')}</span></div>`;
    }).join('');

    const trendLabels = (data.trend || []).map(t => t.date.substring(5));
    const trendGood = (data.trend || []).map(t => t.good);
    const trendYield = (data.trend || []).map(t => t.yield);
    const oeeTrend = data.oeeTrend || [];
    const oeeLabels = oeeTrend.map(t => t.date.substring(5));
    const oeeValues = oeeTrend.map(t => Math.round(Number(t.oee || 0) * 1000) / 10);
    const asOfTag = dataDate ? `<span class="tag tag-gray" style="margin-left:auto;font-weight:400">数据截至 ${esc(dataDate)}</span>` : '';

    root.innerHTML = `
        <div class="grid grid-4" style="margin-bottom:16px">
            <div class="kpi green">
                <div class="kpi-label">${outputLabel}</div>
                <div class="kpi-value">${kpi.todayOutput}<span class="kpi-unit">台</span></div>
                <div class="kpi-sub">${dataIsToday ? '' : '统计日 ' + esc(dataDate) + ' · '}${dayWord}不良 ${kpi.todayDefect} 台 · 良率 ${kpi.todayYield}%</div>
            </div>
            <div class="kpi">
                <div class="kpi-label">在制品（WIP）</div>
                <div class="kpi-value">${kpi.wipCount}<span class="kpi-unit">台</span></div>
                <div class="kpi-sub">生产中工单 ${kpi.runningOrders} 个</div>
            </div>
            <div class="kpi amber">
                <div class="kpi-label">未处理告警</div>
                <div class="kpi-value">${kpi.unreadAlarms}<span class="kpi-unit">条</span></div>
                <div class="kpi-sub">5S 待办 ${kpi.fivesOpen} 条 / 逾期 ${kpi.fivesOverdue} 条</div>
            </div>
            <div class="kpi purple">
                <div class="kpi-label">设备状态</div>
                <div class="kpi-value">${deviceStatus.running || 0}<span class="kpi-unit">/${deviceStatus.total || 0}</span></div>
                <div class="kpi-sub">运行中 · 故障 ${deviceStatus.fault || 0} 台</div>
            </div>
        </div>


        <div class="card focus-card">
            <div class="focus-head">
                <div>
                    <div class="focus-kicker">TODAY · 规则引擎生成</div>
                    <h3>今日关注</h3>
                </div>
                <div class="focus-summary">${briefing ? esc(briefing.summary) : '今日关注暂不可用'}</div>
            </div>
            <div class="focus-list">
                ${briefing && (briefing.items || []).length ? briefing.items.slice(0, 5).map(it => `
                    <a class="focus-item" href="#/${esc(it.route || 'dashboard')}">
                        <span class="focus-sev ${esc(it.severity || 'info')}"></span>
                        <span class="focus-main">
                            <b>${esc(it.title)}</b>
                            <small>${esc(it.detail || '')}</small>
                        </span>
                        <span class="focus-metric">${esc(it.metric || '')}</span>
                        <span class="focus-go">去处理 →</span>
                    </a>`).join('') : '<div class="empty">当前没有需要立即处理的异常。</div>'}
            </div>
            <div class="focus-foot">${briefing ? '生成时间 ' + esc(briefing.generatedAt || '') + ' · 每条都可回到原始记录核对' : ''}</div>
        </div>

        <div class="card">
            <div class="card-title">工单生产看板（实时进度）</div>
            <div class="board-grid" id="board-grid"></div>
        </div>

        <div class="grid grid-2">
            <div class="card">
                <div class="card-title">近 7 日产量与良率趋势 ${asOfTag}</div>
                <div id="trend-chart"></div>
            </div>
            <div class="card">
                <div class="card-title">近 7 日不良柏拉图（TOP 问题） ${asOfTag}</div>
                <div id="pareto-chart"></div>
            </div>
        </div>

        <div class="grid grid-2">
            <div class="card">
                <div class="card-title">实时告警<span class="tag tag-red" style="margin-left:8px">${(data.alarms || []).length} 条未处理</span></div>
                <div id="alarm-list"></div>
            </div>
            <div class="card device-card">
                <div class="card-title">设备运行状态分布<span class="tag tag-gray" style="margin-left:auto;font-weight:400">在册 ${deviceStatus.total || 0} 台</span></div>
                <div class="device-stat-row">
                    <div class="device-stat"><span>设备总数</span><b>${deviceStatus.total || 0}</b><small>在册</small></div>
                    <div class="device-stat green"><span>运行中</span><b>${deviceStatus.running || 0}</b><small>在线</small></div>
                    <div class="device-stat red"><span>故障</span><b>${deviceStatus.fault || 0}</b><small>待处理</small></div>
                    <div class="device-stat gray"><span>停机</span><b>${deviceStatus.stop || 0}</b><small>未运行</small></div>
                </div>
                <div class="device-overview">
                    <div class="device-donut-col" id="device-donut"></div>
                    <div class="device-side-col">
                        <div class="device-mini-title"><span>设备段构成</span><em>按设备类型</em></div>
                        <div id="device-segments">${segHtml}</div>
                        <div class="device-mini-title" style="margin-top:12px"><span>设备状态一览</span><em>${devices.length} 台</em></div>
                        <div id="device-tiles" class="device-tiles">${tilesHtml || '<div class="empty" style="padding:6px 0">暂无设备清单</div>'}</div>
                    </div>
                </div>
                <div class="device-oee-wrap">
                    <div class="device-mini-title"><span>近 7 日平均 OEE</span><em>${dataDate ? '截至 ' + esc(dataDate) : ''}</em></div>
                    <div id="device-oee"></div>
                </div>
            </div>
        </div>
    `;

    // 工单卡片
    $('#board-grid', root).innerHTML = (data.board || []).map(wo => `
        <div class="board-card">
            <h4>${esc(wo.productName || wo.productCode)}</h4>
            <div class="bc-sub">${esc(wo.woNo)} ${statusTag(wo.status)}</div>
            <div class="board-metrics">
                <div><span>计划</span><strong>${wo.planQty}</strong></div>
                <div><span>完成</span><strong style="color:#17b26a">${wo.doneQty}</strong></div>
                <div><span>不良率</span><strong style="color:${wo.defectRate > 3 ? '#e5484d' : '#f4a017'}">${wo.defectRate}%</strong></div>
            </div>
            ${progressHtml(wo.progress)}
            <div class="bc-sub" style="margin:8px 0 0">进度 ${wo.progress}%</div>
        </div>
    `).join('') || '<div class="empty">暂无在产工单</div>';

    $('#trend-chart', root).innerHTML = lineChart({
        labels: trendLabels,
        unit: '',
        series: [
            { name: '良品产量（台）', data: trendGood, color: '#17b26a', area: true },
            { name: '良率（%）', data: trendYield, color: '#1fa9e6' }
        ]
    });

    $('#pareto-chart', root).innerHTML = (data.pareto || []).length
        ? paretoChart({ items: data.pareto })
        : '<div class="empty">暂无不良数据</div>';

    const alarms = data.alarms || [];
    $('#alarm-list', root).innerHTML = alarms.length ? alarms.map(a => `
        <div style="padding:10px 0;border-bottom:1px solid #eef2f7;display:flex;gap:10px;align-items:flex-start">
            ${statusTag(a.alarmLevel)}
            <div style="flex:1">
                <div style="font-weight:600">${esc(a.title)}</div>
                <div style="font-size:12.5px;color:#5b6b80;margin-top:2px">${esc(a.content || '')}</div>
                <div style="font-size:12px;color:#97a5b8;margin-top:3px">${fmtTime(a.createTime)}</div>
            </div>
        </div>
    `).join('') : '<div class="empty">当前没有未处理告警 👍</div>';

    $('#device-donut', root).innerHTML = donut({
        items: [
            { name: '运行中', value: deviceStatus.running || 0, color: '#17b26a' },
            { name: '故障', value: deviceStatus.fault || 0, color: '#e5484d' },
            { name: '停机', value: deviceStatus.stop || 0, color: '#97a5b8' }
        ],
        size: 150,
        thickness: 22,
        centerLabel: '设备总数',
        centerValue: deviceStatus.total || 0
    });
    $('#device-oee', root).innerHTML = oeeTrend.length ? lineChart({
        labels: oeeLabels,
        unit: '%',
        height: 170,
        series: [{ name: '平均 OEE（%）', data: oeeValues, color: '#7c5cff', area: true }]
    }) : '<div class="empty">暂无 OEE 趋势数据</div>';
}
