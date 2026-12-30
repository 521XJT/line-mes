import { get, post } from '../api.js';
import { esc, $, $$, tableHtml, pagerHtml, statusTag, openModal, formHtml, readForm,
    toast, showError, fmtTime, fmtDate, pct } from '../ui.js';
import { lineChart, barChart, paretoChart, gauge } from '../chart.js';

export const title = '设备管理';

let tab = 'check';
let cache = { devices: [] };
const PROCESS_NAMES = {
    PCB_MARK: 'PCB打标', BAKE: '烘烤去潮', PRINT: '锡膏印刷', SPI: 'SPI检测', MOUNT: '贴片',
    AOI: 'AOI检测', XRAY: 'X-Ray焊点检测', PLASMA: '等离子清洗', WIRE_BOND: '焊线（BSOB）',
    DISPENSE: '精密点胶', AA: 'AA主动对准', UV: 'UV固化', FINAL_QA: '终检', PACK: '包装入库'
};

export async function render(root) {
    const devices = await get('/api/device-base/list');
    cache.devices = devices.data || [];
    root.innerHTML = `
        <div class="tabs">
            <div class="tab ${tab === 'check' ? 'active' : ''}" data-tab="check">设备点检</div>
            <div class="tab ${tab === 'maintain' ? 'active' : ''}" data-tab="maintain">保养计划</div>
            <div class="tab ${tab === 'fault' ? 'active' : ''}" data-tab="fault">故障报修</div>
            <div class="tab ${tab === 'oee' ? 'active' : ''}" data-tab="oee">OEE 分析</div>
        </div>
        <div id="tab-body"></div>`;
    $$('.tab', root).forEach(el => {
        el.onclick = () => {
            tab = el.dataset.tab;
            render(root);
        };
    });
    if (tab === 'check') {
        await renderCheck(root);
    } else if (tab === 'maintain') {
        await renderMaintain(root);
    } else if (tab === 'fault') {
        await renderFault(root);
    } else {
        await renderOee(root);
    }
}

async function renderCheck(root) {
    const body = root.querySelector('#tab-body');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部</option>
                    <option value="TODO">待点检</option>
                    <option value="DONE">已完成</option>
                </select>
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn btn-primary" id="gen-btn">生成今日点检任务</button>
            </div>
            <div class="notice notice-info">点检任务按设备点检周期自动生成；操作员每日在平板上填报，异常项会自动通知设备工程师。</div>
            <div id="table"></div>
        </div>`;
    const load = async () => {
        const res = await get('/api/device-ops/check/page?pageNum=1&pageSize=100&status='
            + body.querySelector('#status-filter').value);
        const records = res.data.records || [];
        body.querySelector('#table').innerHTML = tableHtml([
            { title: '设备', render: r => esc(r.deviceName) + '<div style="font-size:12px;color:#97a5b8">'
                + esc(r.deviceCode) + '</div>' },
            { title: '点检类型', render: r => r.checkType === 'DAILY' ? '日点检' : '周点检' },
            { title: '计划日期', render: r => fmtDate(r.planDate) },
            { title: '点检项', render: r => esc((r.checkItems || '').split('|').join('、')) },
            { title: '结果', render: r => r.result ? statusTag(r.result) : '-' },
            { title: '点检人', key: 'checker' },
            { title: '点检时间', render: r => fmtTime(r.checkDate) },
            { title: '状态', render: r => statusTag(r.status) },
            { title: '操作', render: r => r.status === 'TODO'
                ? `<button class="btn btn-sm btn-primary" data-id="${r.id}">填报点检</button>` : '-' }
        ], records, '暂无点检任务');
        body.querySelectorAll('button[data-id]').forEach(btn => {
            btn.onclick = () => {
                const row = records.find(r => String(r.id) === btn.dataset.id);
                openCheckSubmit(load, row);
            };
        });
    };
    body.querySelector('#search-btn').onclick = load;
    body.querySelector('#status-filter').onchange = load;
    body.querySelector('#gen-btn').onclick = async () => {
        try {
            const res = await post('/api/device-ops/check/generate');
            toast(res.msg, 'ok');
            await load();
        } catch (e) {
            showError(e);
        }
    };
    await load();
}

function openCheckSubmit(reload, row) {
    const fields = [
        { key: 'result', label: '点检结论', type: 'select', options: [
            { value: 'OK', label: '正常' }, { value: 'NG', label: '异常' }] },
        { key: 'checkItems', label: '点检项目（可修改）' },
        { key: 'abnormalDesc', label: '异常描述（异常时必填）', type: 'textarea' },
        { key: 'remark', label: '备注' }
    ];
    openModal({
        title: '点检填报 · ' + row.deviceName,
        body: formHtml(fields, { result: 'OK', checkItems: row.checkItems }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '提交点检', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    const data = readForm(bodyEl, fields);
                    data.id = row.id;
                    try {
                        await post('/api/device-ops/check/submit', data);
                        close();
                        toast('点检已提交', 'ok');
                        await reload();
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}

async function renderMaintain(root) {
    const body = root.querySelector('#tab-body');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部</option>
                    <option value="TODO">待保养</option>
                    <option value="DONE">已完成</option>
                </select>
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn btn-primary" id="gen-btn">按周期生成保养任务</button>
            </div>
            <div class="notice notice-info">保养周期按设备档案自动推算（如贴片机每月清洁过滤器、每半年加润滑油；焊线机劈刀寿命 350 万次）。</div>
            <div id="table"></div>
        </div>`;
    const load = async () => {
        const res = await get('/api/device-ops/maintain/page?pageNum=1&pageSize=100&status='
            + body.querySelector('#status-filter').value);
        const records = res.data.records || [];
        body.querySelector('#table').innerHTML = tableHtml([
            { title: '设备', render: r => esc(r.deviceName) + '<div style="font-size:12px;color:#97a5b8">' + esc(r.deviceCode) + '</div>' },
            { title: '保养类型', render: r => ({ MONTHLY: '月度保养', QUARTERLY: '季度保养', HALF_YEAR: '半年保养' }[r.maintainType] || r.maintainType) },
            { title: '计划日期', render: r => fmtDate(r.planDate) },
            { title: '保养项目', render: r => esc((r.items || '').split('|').join('、')) },
            { title: '完成时间', render: r => fmtTime(r.actualDate) },
            { title: '保养人', key: 'maintainer' },
            { title: '费用', render: r => r.cost ? r.cost + ' 元' : '-' },
            { title: '状态', render: r => statusTag(r.status) },
            { title: '操作', render: r => r.status === 'TODO'
                ? `<button class="btn btn-sm btn-primary" data-id="${r.id}">登记保养</button>` : '-' }
        ], records, '暂无保养任务');
        body.querySelectorAll('button[data-id]').forEach(btn => {
            btn.onclick = () => {
                const row = records.find(r => String(r.id) === btn.dataset.id);
                const fields = [
                    { key: 'items', label: '保养项目' },
                    { key: 'cost', label: '费用（元）', type: 'number', number: true },
                    { key: 'remark', label: '保养说明', type: 'textarea' }
                ];
                openModal({
                    title: '保养登记 · ' + row.deviceName,
                    body: formHtml(fields, { items: row.items }),
                    actions: [
                        { text: '取消', cls: 'btn' },
                        {
                            text: '提交', cls: 'btn btn-primary',
                            onClick: async (close, bodyEl) => {
                                const data = readForm(bodyEl, fields);
                                data.id = row.id;
                                try {
                                    await post('/api/device-ops/maintain/submit', data);
                                    close();
                                    toast('保养已登记', 'ok');
                                    await load();
                                } catch (e) {
                                    showError(e);
                                }
                            }
                        }
                    ]
                });
            };
        });
    };
    body.querySelector('#search-btn').onclick = load;
    body.querySelector('#status-filter').onchange = load;
    body.querySelector('#gen-btn').onclick = async () => {
        try {
            const res = await post('/api/device-ops/maintain/generate');
            toast(res.msg, 'ok');
            await load();
        } catch (e) {
            showError(e);
        }
    };
    await load();
}

async function renderFault(root) {
    const body = root.querySelector('#tab-body');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部</option>
                    <option value="OPEN">待处理</option>
                    <option value="CLOSED">已闭环</option>
                </select>
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn btn-primary" id="report-btn">+ 上报设备故障</button>
            </div>
            <div id="fault-rank"></div>
            <div id="table"></div>
        </div>`;
    const load = async () => {
        const [res, rank] = await Promise.all([
            get('/api/device-ops/fault/page?pageNum=1&pageSize=100&status=' + body.querySelector('#status-filter').value),
            get('/api/device-ops/fault-rank?days=60')
        ]);
        const records = res.data.records || [];
        body.querySelector('#table').innerHTML = tableHtml([
            { title: '故障单号', key: 'faultNo' },
            { title: '设备', render: r => esc(r.deviceName) + '<div style="font-size:12px;color:#97a5b8">' + esc(r.deviceCode) + '</div>' },
            { title: '故障类型', key: 'faultType' },
            { title: '等级', render: r => statusTag(r.faultLevel) },
            { title: '故障描述', key: 'faultDesc' },
            { title: '上报人', key: 'reporter' },
            { title: '故障时间', render: r => fmtTime(r.faultTime) },
            { title: '停机时长', render: r => r.downMinutes ? r.downMinutes + ' 分钟' : '-' },
            { title: '状态', render: r => statusTag(r.status) },
            { title: '操作', render: r => r.status !== 'CLOSED'
                ? `<button class="btn btn-sm btn-primary" data-id="${r.id}">闭环处理</button>` : '-' }
        ], records, '暂无故障记录');
        body.querySelectorAll('button[data-id]').forEach(btn => {
            btn.onclick = () => {
                const fields = [{ key: 'handleDesc', label: '处理措施', type: 'textarea', required: true }];
                openModal({
                    title: '故障闭环处理',
                    body: formHtml(fields, { handleDesc: '更换劈刀并重新校机，试焊 20 颗拉力合格后恢复生产' }),
                    actions: [
                        { text: '取消', cls: 'btn' },
                        {
                            text: '确认闭环', cls: 'btn btn-primary',
                            onClick: async (close, bodyEl) => {
                                try {
                                    await post(`/api/device-ops/fault/${btn.dataset.id}/close`,
                                        { engineer: '赵工', handleDesc: readForm(bodyEl, fields).handleDesc });
                                    close();
                                    toast('故障已闭环，设备恢复运行', 'ok');
                                    await load();
                                } catch (e) {
                                    showError(e);
                                }
                            }
                        }
                    ]
                });
            };
        });
        const rankList = rank.data || [];
        body.querySelector('#fault-rank').innerHTML = rankList.length
            ? '<div class="card-title">故障停机 TOP（近 60 天）</div>' + barChart({
                labels: rankList.map(r => r.deviceName),
                values: rankList.map(r => r.downMinutes),
                unit: ' 分钟',
                horizontal: true
            })
            : '';
    };
    body.querySelector('#search-btn').onclick = load;
    body.querySelector('#status-filter').onchange = load;
    body.querySelector('#report-btn').onclick = () => {
        const fields = [
            { key: 'deviceCode', label: '故障设备', type: 'select', required: true,
              options: cache.devices.map(d => ({ value: d.deviceCode, label: d.deviceName + '（' + d.deviceCode + '）' })) },
            { key: 'faultType', label: '故障类型', type: 'select', options: [
                '机械故障', '电气故障', '吸嘴异常', '视觉系统异常', '真空系统异常', '软件/程序异常', '其它'] },
            { key: 'faultLevel', label: '故障等级', type: 'select', options: [
                { value: 'HIGH', label: '高（停线）' }, { value: 'MIDDLE', label: '中' }, { value: 'LOW', label: '低' }] },
            { key: 'faultDesc', label: '故障现象描述', type: 'textarea', required: true }
        ];
        openModal({
            title: '上报设备故障',
            body: formHtml(fields, { faultLevel: 'MIDDLE' }),
            actions: [
                { text: '取消', cls: 'btn' },
                {
                    text: '提交报修', cls: 'btn btn-danger',
                    onClick: async (close, bodyEl) => {
                        try {
                            await post('/api/device-ops/fault', readForm(bodyEl, fields));
                            close();
                            toast('故障已上报，已通知设备工程师', 'ok');
                            await load();
                        } catch (e) {
                            showError(e);
                        }
                    }
                }
            ]
        });
    };
    await load();
}

async function renderOee(root) {
    const body = root.querySelector('#tab-body');
    const [trend, list, pareto, byProcess] = await Promise.all([
        get('/api/device-ops/oee/trend?days=7'),
        get('/api/device-ops/oee/list'),
        get('/api/qc/pareto?days=7').catch(() => ({ data: {} })),
        get('/api/qc/defect-by-process?days=7').catch(() => ({ data: [] }))
    ]);
    const trendData = trend.data || [];
    const rows = list.data || [];
    const paretoData = pareto.data || {};
    const defectItems = paretoData.items || [];
    const defectTotal = Number(paretoData.total || 0);
    const paretoAsOf = paretoData.asOf || '';
    const processDefects = byProcess.data || [];
    const paretoTag = paretoAsOf ? `<span class="tag tag-gray" style="margin-left:auto;font-weight:400">数据截至 ${esc(paretoAsOf)}</span>` : '';
    // 演示库的最后生产日可能不是今天，取库内最新统计日计算平均 OEE，避免仪表盘恒为 0。
    const latestDate = rows.reduce((max, r) => (r.statDate && r.statDate > max ? r.statDate : max), '');
    const latestRows = latestDate ? rows.filter(r => r.statDate === latestDate) : [];
    const avgOee = latestRows.length
        ? latestRows.reduce((sum, r) => sum + Number(r.oee || 0), 0) / latestRows.length : 0;
    const avgLabel = latestDate ? '最新平均 OEE（' + latestDate.substring(5) + '）' : '今日平均 OEE';
    const pctNum = v => Math.round(Number(v || 0) * 1000) / 10;
    body.innerHTML = `
        <div class="grid grid-3" style="margin-bottom:16px">
            <div class="card" style="text-align:center;display:flex;flex-direction:column;align-items:center;justify-content:center">
                ${gauge(avgOee, '最新平均 OEE')}
                ${latestDate ? `<div style="font-size:12px;color:#97a5b8;margin-top:2px">统计日 ${esc(latestDate)}</div>` : ''}
            </div>
            <div class="card">
                <div class="card-title">OEE 计算公式</div>
                <div style="font-size:14px;line-height:2.1;color:#2a3646">
                    OEE = 稼动率 × 性能 × 良率<br>
                    <span style="color:#5b6b80;font-size:13px">
                    稼动率 = 实际运行时间 / 计划时间<br>
                    性能 = 理论节拍 × 产量 / 实际运行时间<br>
                    良率 = 良品数 / 总产量
                    </span>
                </div>
                <button class="btn btn-primary" id="auto-btn" style="margin-top:10px">自动计算今日 OEE</button>
                <button class="btn" id="oee-note" style="margin-top:10px;margin-left:8px">口径与数据来源</button>
            </div>
            <div class="card">
                <div class="card-title">近 7 日 OEE 趋势</div>
                <div id="oee-trend"></div>
            </div>
        </div>
        <div class="grid grid-2">
            <div class="card">
                <div class="card-title">近 7 日不良柏拉图（TOP 问题） ${paretoTag}</div>
                <div id="oee-pareto"></div>
            </div>
            <div class="card">
                <div class="card-title">不良发生工序分布 ${paretoTag}</div>
                <div id="oee-by-process"></div>
            </div>
        </div>
        <div class="card">
            <div class="card-title">设备 OEE 明细</div>
            <div id="table"></div>
        </div>`;
    body.querySelector('#oee-trend').innerHTML = trendData.length ? lineChart({
        labels: trendData.map(t => t.date.substring(5)),
        unit: '%',
        series: [
            { name: 'OEE', data: trendData.map(t => pctNum(t.oee)), color: '#1fa9e6', area: true },
            { name: '稼动率', data: trendData.map(t => pctNum(t.availability)), color: '#17b26a' },
            { name: '良率', data: trendData.map(t => pctNum(t.quality)), color: '#f4a017' }
        ]
    }) : '<div class="empty">暂无 OEE 数据</div>';
    body.querySelector('#oee-pareto').innerHTML = defectItems.length
        ? `<div class="notice notice-warn">近 7 日共 ${defectTotal} 件不良，前 3 类累计占比 ${defectItems.length >= 3 ? defectItems[2].cumulative : defectItems[defectItems.length - 1].cumulative}%。</div>` + paretoChart({ items: defectItems })
        : '<div class="empty">近 7 日暂无不良记录</div>';
    body.querySelector('#oee-by-process').innerHTML = processDefects.length
        ? barChart({
            labels: processDefects.map(i => PROCESS_NAMES[i.processCode] || i.processCode),
            values: processDefects.map(i => i.count),
            unit: ' 件'
        })
        : '<div class="empty">暂无不良工序数据</div>';
    body.querySelector('#table').innerHTML = tableHtml([
        { title: '日期', render: r => fmtDate(r.statDate) },
        { title: '设备', render: r => esc(r.deviceName) + '<div style="font-size:12px;color:#97a5b8">' + esc(r.deviceCode) + '</div>' },
        { title: '计划/运行(分)', render: r => r.planMinutes + ' / ' + r.runMinutes },
        { title: '停机(分)', key: 'downMinutes' },
        { title: '产量', render: r => r.goodQty + ' / ' + r.totalQty },
        { title: '稼动率', render: r => pct(r.availability) },
        { title: '性能', render: r => pct(r.performance) },
        { title: '良率', render: r => pct(r.quality) },
        { title: 'OEE', render: r => '<strong style="color:' + (Number(r.oee) >= 0.80 ? '#17b26a' : (Number(r.oee) >= 0.60 ? '#f4a017' : '#e5484d')) + '">'
            + pct(r.oee) + '</strong>' }
    ], rows, '暂无 OEE 记录');
    body.querySelector('#oee-note').onclick = () => {
        openModal({
            title: 'OEE 口径与数据来源',
            wide: true,
            body: `<div class="oee-note">
                <h4>1. 指标来源</h4>
                <p>OEE（设备综合效率）是制造业通用指标，本系统按行业通用的三因子口径实现：
                <b>OEE = 稼动率 × 性能 × 良率</b>。它不是本作品自创的算法，代码里也没有用模型去“猜”分数；
                三个因子都能拆回设备运行、过站与检测记录。</p>
                <h4>2. 三因子怎么取数</h4>
                <table class="table">
                    <thead><tr><th>因子</th><th>计算口径</th><th>本系统数据来源</th></tr></thead>
                    <tbody>
                        <tr><td>稼动率</td><td>实际运行时间 ÷ 计划时间</td><td>计划时间取班次计划；停机时间取故障、保养、换线记录</td></tr>
                        <tr><td>性能</td><td>理论节拍 × 产量 ÷ 实际运行时间</td><td>理论节拍取工艺路线 stdCycleTime；产量取整机完工报工</td></tr>
                        <tr><td>良率</td><td>良品数 ÷ 总产量</td><td>良品与不良取 prod_report 的完工报工</td></tr>
                    </tbody>
                </table>
                <h4>3. 阈值与分档</h4>
                <p>默认按 <b>≥80% 良好、60%–80% 需关注、&lt;60% 需改善</b> 三档着色；
                不同产品、不同产线的设备节拍和停机结构差异很大，阈值应作为可配置项，在试点期用客户历史数据校准，
                不能拿同一把尺子套所有产线。</p>
                <h4>4. 演示数据的边界</h4>
                <p>当前 OEE 明细来自系统内置演示库：设备、班次、节拍与停机记录都是构造数据，
                用于验证公式、页面与取数链路，不代表任何真实工厂的实际效率。接入客户 MES / 设备采集后，
                只需替换数据源，计算口径不变。</p>
                <p class="oee-note-foot">本页不把 OEE 当作“AI 评分”；AI 只负责解释指标，不参与计算。</p>
            </div>`,
            actions: [{ text: '关闭', cls: 'btn btn-primary' }]
        });
    };
    body.querySelector('#auto-btn').onclick = async () => {
        try {
            const res = await post('/api/device-ops/oee/auto');
            toast(res.msg, 'ok');
            render(root);
        } catch (e) {
            showError(e);
        }
    };
}
