import { get, post } from '../api.js';
import { esc, $, $$, tableHtml, pagerHtml, statusTag, levelTag, openModal, formHtml, readForm,
    toast, showError, fmtTime, rateTag } from '../ui.js';
import { paretoChart, controlChart, barChart } from '../chart.js';

export const title = '品质管理';

let tab = new URLSearchParams((location.hash.split('?')[1] || '')).get('tab') || 'inspect';
let cache = { params: [], defects: [], devices: [], processes: [] };

export async function render(root) {
    const [params, defects, devices, processes] = await Promise.all([
        get('/api/spc-param/list'),
        get('/api/defect-type/list'),
        get('/api/device-base/list'),
        get('/api/process/list')
    ]);
    cache.params = params.data || [];
    cache.defects = defects.data || [];
    cache.devices = devices.data || [];
    cache.processes = processes.data || [];

    root.innerHTML = `
        <div class="tabs">
            <div class="tab ${tab === 'inspect' ? 'active' : ''}" data-tab="inspect">检测记录</div>
            <div class="tab ${tab === 'defect' ? 'active' : ''}" data-tab="defect">不良管理与闭环</div>
            <div class="tab ${tab === 'spc' ? 'active' : ''}" data-tab="spc">SPC 管制图</div>
            <div class="tab ${tab === 'pareto' ? 'active' : ''}" data-tab="pareto">不良柏拉图</div>
        </div>
        <div id="tab-body"></div>`;
    $$('.tab', root).forEach(el => {
        el.onclick = () => {
            tab = el.dataset.tab;
            render(root);
        };
    });
    if (tab === 'inspect') {
        await renderInspect(root);
    } else if (tab === 'defect') {
        await renderDefect(root);
    } else if (tab === 'spc') {
        await renderSpc(root);
    } else {
        await renderPareto(root);
    }
}

async function renderInspect(root) {
    const body = root.querySelector('#tab-body');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="type-filter">
                    <option value="">全部类型</option>
                    <option value="SPI">SPI</option><option value="AOI">AOI</option>
                    <option value="XRAY">X-Ray</option><option value="FIRST_ARTICLE">首件</option>
                    <option value="PATROL">巡检</option><option value="FINAL">终检</option>
                </select>
                <select id="result-filter">
                    <option value="">全部结论</option><option value="PASS">合格</option><option value="NG">不合格</option>
                </select>
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn btn-primary" id="add-btn">+ 录入检测结果</button>
            </div>
            <div id="table"></div>
            <div id="pager"></div>
        </div>`;
    let pageNum = 1;
    const load = async () => {
        const res = await get(`/api/qc/inspect/page?pageNum=${pageNum}&pageSize=15`
            + `&type=${body.querySelector('#type-filter').value}&result=${body.querySelector('#result-filter').value}`);
        const page = res.data;
        body.querySelector('#table').innerHTML = tableHtml([
            { title: '产品二维码', key: 'sn' },
            { title: '工单号', key: 'woNo' },
            { title: '检测类型', key: 'inspectType' },
            { title: '工序', key: 'processCode' },
            { title: '抽样/不良', render: r => r.sampleQty + ' / ' + r.defectQty },
            { title: '结论', render: r => statusTag(r.result) },
            { title: '不良描述', render: r => esc(r.defectDesc || '-') },
            { title: '检验员', key: 'inspector' },
            { title: '检测时间', render: r => fmtTime(r.inspectTime) }
        ], page.records, '暂无检测记录');
        body.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
        body.querySelectorAll('#pager button[data-page]').forEach(btn => {
            btn.onclick = () => {
                pageNum = Number(btn.dataset.page);
                load();
            };
        });
    };
    body.querySelector('#search-btn').onclick = load;
    body.querySelector('#add-btn').onclick = () => openInspect(root, load);
    await load();
}

function openInspect(root, reload) {
    const fields = [
        { key: 'sn', label: '产品二维码（SN）', placeholder: '可留空做抽检记录' },
        { key: 'inspectType', label: '检测类型', type: 'select', required: true, options: [
            'SPI', 'AOI', 'XRAY', 'FIRST_ARTICLE', 'PATROL', 'FINAL'] },
        { key: 'processCode', label: '工序', type: 'select',
          options: cache.processes.map(p => ({ value: p.processCode, label: p.processName })) },
        { key: 'deviceCode', label: '检测设备', type: 'select',
          options: [{ value: '', label: '不指定' }].concat(cache.devices.map(d => ({ value: d.deviceCode, label: d.deviceName }))) },
        { key: 'sampleQty', label: '抽样数量', type: 'number', number: true },
        { key: 'defectQty', label: '不良数量', type: 'number', number: true },
        { key: 'result', label: '判定结论', type: 'select', options: [
            { value: 'PASS', label: 'PASS 合格' }, { value: 'NG', label: 'NG 不合格' }] },
        { key: 'defectDesc', label: '不良描述（NG 时填写）' },
        { key: 'remark', label: '备注', type: 'textarea' }
    ];
    openModal({
        title: '录入检测结果',
        body: formHtml(fields, { sampleQty: 5, defectQty: 0, result: 'PASS' }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '保存', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    const data = readForm(bodyEl, fields);
                    if (data.result === 'NG' && !data.defectDesc) {
                        toast('判 NG 时必须填写不良描述', 'err');
                        return;
                    }
                    try {
                        await post('/api/qc/inspect', data);
                        close();
                        toast(data.result === 'NG' ? '已记录 NG，并自动生成不良单待处理' : '检测记录已保存', 'ok');
                        await reload();
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}

async function renderDefect(root) {
    const body = root.querySelector('#tab-body');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部状态</option>
                    <option value="OPEN">待处理</option>
                    <option value="HANDLING">处理中</option>
                    <option value="CLOSED">已闭环</option>
                </select>
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn btn-primary" id="add-btn">+ 登记不良</button>
            </div>
            <div id="table"></div>
            <div id="pager"></div>
        </div>`;
    let pageNum = 1;
    const load = async () => {
        const res = await get(`/api/qc/defect/page?pageNum=${pageNum}&pageSize=15&status=`
            + body.querySelector('#status-filter').value);
        const page = res.data;
        body.querySelector('#table').innerHTML = tableHtml([
            { title: '不良单号', key: 'defectNo' },
            { title: '产品二维码', key: 'sn' },
            { title: '不良现象', render: r => esc(r.defectName) + '<div style="font-size:12px;color:#97a5b8">'
                + esc(r.defectCode) + '</div>' },
            { title: '工序', key: 'processCode' },
            { title: '数量', key: 'defectQty' },
            { title: '处置方式', render: r => r.handleType
                ? ({ REPAIR: '返修', SCRAP: '报废', CONCESSION: '让步接收' }[r.handleType] || r.handleType) : '-' },
            { title: '状态', render: r => statusTag(r.handleStatus) },
            { title: '发现时间', render: r => fmtTime(r.discoverTime) },
            { title: '操作', render: r => `<div class="actions">
                <button class="btn btn-sm" data-act="detail" data-id="${r.id}">详情</button>
                <button class="btn btn-sm btn-primary" data-act="handle" data-id="${r.id}">处置</button>
                <button class="btn btn-sm" data-act="why" data-id="${r.id}">5Why</button>
                <button class="btn btn-sm" data-act="verify" data-id="${r.id}">验证闭环</button></div>` }
        ], page.records, '暂无不良记录 👍');
        body.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
        body.querySelectorAll('#pager button[data-page]').forEach(btn => {
            btn.onclick = () => {
                pageNum = Number(btn.dataset.page);
                load();
            };
        });
        body.querySelectorAll('button[data-act]').forEach(btn => {
            btn.onclick = () => handleDefectAction(load, btn.dataset.act, btn.dataset.id);
        });
    };
    body.querySelector('#search-btn').onclick = load;
    body.querySelector('#add-btn').onclick = () => openAddDefect(load);
    await load();
}

async function handleDefectAction(reload, act, id) {
    try {
        const res = await get('/api/qc/defect/' + id);
        const d = res.data;
        if (act === 'detail') {
            openModal({
                title: '不良记录详情 · ' + d.defectNo,
                wide: true,
                body: `<div class="grid grid-2" style="gap:16px">
                    <table class="data"><tbody>
                        <tr><th>产品二维码</th><td>${esc(d.sn || '-')}</td></tr>
                        <tr><th>工单号</th><td>${esc(d.woNo || '-')}</td></tr>
                        <tr><th>不良现象</th><td>${esc(d.defectName)}（${esc(d.defectCode)}）</td></tr>
                        <tr><th>发生工序</th><td>${esc(d.processCode || '-')}</td></tr>
                        <tr><th>不良数量</th><td>${d.defectQty}</td></tr>
                        <tr><th>发现人 / 时间</th><td>${esc(d.discoverer)} / ${fmtTime(d.discoverTime)}</td></tr>
                        <tr><th>处置方式</th><td>${esc(d.handleType || '未处置')}</td></tr>
                        <tr><th>当前状态</th><td>${statusTag(d.handleStatus)}</td></tr>
                    </tbody></table>
                    <div>
                        <div class="card-title">5Why 根因分析</div>
                        ${[d.why1, d.why2, d.why3, d.why4, d.why5].map((w, i) =>
                            '<div style="padding:6px 0;border-bottom:1px dashed #eef2f7;font-size:13.5px">'
                            + '<strong>WHY ' + (i + 1) + '：</strong>' + esc(w || '未填写') + '</div>').join('')}
                        <div style="margin-top:12px;font-size:13.5px"><strong>根本原因：</strong>${esc(d.rootCause || '未填写')}</div>
                        <div style="margin-top:8px;font-size:13.5px"><strong>改善对策：</strong>${esc(d.countermeasure || '未填写')}</div>
                        <div style="margin-top:8px;font-size:13.5px"><strong>验证结果：</strong>${esc(d.verifyResult || '未验证')}</div>
                    </div>
                </div>`,
                actions: [{ text: '关闭', cls: 'btn btn-primary' }]
            });
            return;
        }
        if (act === 'handle') {
            const fields = [
                { key: 'handleType', label: '处置方式', type: 'select', required: true, options: [
                    { value: 'REPAIR', label: '返修（放行后可由操作员重新过站复测）' },
                    { value: 'SCRAP', label: '报废（产品终止流转）' },
                    { value: 'CONCESSION', label: '让步接收（继续正常流转）' }] },
                { key: 'remark', label: '处置说明', type: 'textarea' }
            ];
            openModal({
                title: '不良处置 · ' + d.defectNo,
                body: `<div class="notice notice-info">产品 ${esc(d.sn || '-')}：返修 → 在制品标记为返修中，操作员可重新过站；
                    报废 → 计入工单报废数并终止流转。</div>` + formHtml(fields, { handleType: 'REPAIR' }),
                actions: [
                    { text: '取消', cls: 'btn' },
                    {
                        text: '确认处置', cls: 'btn btn-primary',
                        onClick: async (close, bodyEl) => {
                            try {
                                await post(`/api/qc/defect/${id}/handle`, readForm(bodyEl, fields));
                                close();
                                toast('处置完成', 'ok');
                                await reload();
                            } catch (e) {
                                showError(e);
                            }
                        }
                    }
                ]
            });
            return;
        }
        if (act === 'why') {
            const fields = [
                { key: 'why1', label: 'WHY 1：为什么会出现这个问题？', type: 'textarea' },
                { key: 'why2', label: 'WHY 2：为什么会出现 WHY1 的原因？', type: 'textarea' },
                { key: 'why3', label: 'WHY 3：为什么会出现 WHY2 的原因？', type: 'textarea' },
                { key: 'why4', label: 'WHY 4：为什么会出现 WHY3 的原因？', type: 'textarea' },
                { key: 'why5', label: 'WHY 5：为什么会出现 WHY4 的原因？', type: 'textarea' },
                { key: 'rootCause', label: '根本原因', type: 'textarea' },
                { key: 'countermeasure', label: '改善对策', type: 'textarea' },
                { key: 'owner', label: '责任工程师' },
                { key: 'dueDate', label: '改善期限', placeholder: '2026-10-02 18:00:00' }
            ];
            openModal({
                title: '5Why 根因分析 · ' + d.defectNo,
                wide: true,
                body: formHtml(fields, d),
                actions: [
                    { text: '取消', cls: 'btn' },
                    {
                        text: '保存分析', cls: 'btn btn-primary',
                        onClick: async (close, bodyEl) => {
                            try {
                                await post(`/api/qc/defect/${id}/five-why`, readForm(bodyEl, fields));
                                close();
                                toast('根因分析已保存', 'ok');
                                await reload();
                            } catch (e) {
                                showError(e);
                            }
                        }
                    }
                ]
            });
            return;
        }
        if (act === 'verify') {
            const fields = [{ key: 'verifyResult', label: '改善效果验证结论', type: 'textarea', required: true }];
            openModal({
                title: '改善效果验证 · ' + d.defectNo,
                body: formHtml(fields, { verifyResult: '改善后连续 50 颗实测合格，问题不再复现' }),
                actions: [
                    { text: '取消', cls: 'btn' },
                    {
                        text: '验证通过并闭环', cls: 'btn btn-primary',
                        onClick: async (close, bodyEl) => {
                            try {
                                await post(`/api/qc/defect/${id}/verify`, readForm(bodyEl, fields));
                                close();
                                toast('问题已闭环', 'ok');
                                await reload();
                            } catch (e) {
                                showError(e);
                            }
                        }
                    }
                ]
            });
        }
    } catch (e) {
        showError(e);
    }
}

function openAddDefect(reload) {
    const fields = [
        { key: 'sn', label: '产品二维码（SN）', placeholder: '输入 SN 可自动关联工单与当前工序' },
        { key: 'defectCode', label: '不良现象', type: 'select', required: true,
          options: cache.defects.map(d => ({ value: d.defectCode, label: d.defectName + '（' + d.processCode + '）' })) },
        { key: 'processCode', label: '发生工序', type: 'select',
          options: cache.processes.map(p => ({ value: p.processCode, label: p.processName })) },
        { key: 'defectQty', label: '不良数量', type: 'number', number: true },
        { key: 'defectDesc', label: '不良描述', type: 'textarea' }
    ];
    openModal({
        title: '登记不良',
        body: formHtml(fields, { defectQty: 1 }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '保存', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    const data = readForm(bodyEl, fields);
                    if (!data.defectCode) {
                        toast('请选择不良现象', 'err');
                        return;
                    }
                    const type = cache.defects.find(t => t.defectCode === data.defectCode);
                    data.defectName = type ? type.defectName : data.defectCode;
                    try {
                        await post('/api/qc/defect', data);
                        close();
                        toast('不良已登记', 'ok');
                        await reload();
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}

async function renderSpc(root) {
    const body = root.querySelector('#tab-body');
    const options = cache.params.map(p => `<option value="${esc(p.paramCode)}">${esc(p.paramName)}（${esc(p.paramCode)}）</option>`).join('');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="param">${options}</select>
                <select id="limit">
                    <option value="20">最近 20 点</option>
                    <option value="30" selected>最近 30 点</option>
                    <option value="50">最近 50 点</option>
                </select>
                <button class="btn" id="load-btn">刷新管制图</button>
                <div class="spacer"></div>
                <button class="btn btn-primary" id="add-btn">+ 录入过程数据</button>
            </div>
            <div id="chart"></div>
            <div id="summary"></div>
        </div>`;
    const load = async () => {
        const paramCode = body.querySelector('#param').value;
        const limit = body.querySelector('#limit').value;
        const res = await get(`/api/qc/spc/chart?paramCode=${encodeURIComponent(paramCode)}&limit=${limit}`);
        const c = res.data;
        if (!c.points || !c.points.length) {
            body.querySelector('#chart').innerHTML = '<div class="empty">该参数暂无数据，可先"录入过程数据"或使用"模拟设备上报数据"</div>';
            body.querySelector('#summary').innerHTML = '';
            return;
        }
        body.querySelector('#chart').innerHTML = controlChart(c);
        const capability = c.cpk === undefined ? '' : `
            <div class="kpi ${c.cpk >= 1.33 ? 'green' : (c.cpk >= 1 ? 'amber' : 'red')}">
                <div class="kpi-label">Cpk 过程能力指数</div>
                <div class="kpi-value">${c.cpk}</div>
                <div class="kpi-sub">${esc(c.capability || '')}（Cp = ${c.cp}）</div>
            </div>`;
        body.querySelector('#summary').innerHTML = `
            <div class="grid grid-4" style="margin-top:16px">
                <div class="kpi"><div class="kpi-label">中心线 CL / σ</div>
                    <div class="kpi-value" style="font-size:22px">${c.cl}</div>
                    <div class="kpi-sub">σ = ${c.sigma} ${c.unit || ''}</div></div>
                <div class="kpi"><div class="kpi-label">控制限 UCL / LCL</div>
                    <div class="kpi-value" style="font-size:22px">${c.ucl} / ${c.lcl}</div>
                    <div class="kpi-sub">规格限 ${c.lsl} ~ ${c.usl} ${c.unit || ''}</div></div>
                <div class="kpi ${c.violationCount ? 'red' : 'green'}"><div class="kpi-label">判异点数</div>
                    <div class="kpi-value">${c.violationCount}</div>
                    <div class="kpi-sub">共 ${c.qty} 个数据点</div></div>
                ${capability}
            </div>
            ${c.violations && c.violations.length ? `
            <div class="card" style="margin-top:16px">
                <div class="card-title">判异明细（控制图判异规则）</div>
                <div class="notice notice-warn">
                    ${c.violations.map(v => '· ' + esc(v)).join('<br>')}
                </div>
                <div style="font-size:12.5px;color:#5b6b80">判异规则：① 单点超出 3σ 控制限；② 连续 7 点在中心线同一侧；
                    ③ 连续 7 点单调递增/递减；④ 连续 3 点中 2 点超出 2σ（预警）。</div>
            </div>` : '<div class="notice notice-ok" style="margin-top:16px">过程受控，未发现异常点 ✅</div>'}`;
    };
    body.querySelector('#load-btn').onclick = load;
    body.querySelector('#param').onchange = load;
    body.querySelector('#limit').onchange = load;
    body.querySelector('#add-btn').onclick = () => openAddSpc(load);
    await load();
}

function openAddSpc(reload) {
    const fields = [
        { key: 'paramCode', label: '监控参数', type: 'select', required: true,
          options: cache.params.map(p => ({ value: p.paramCode, label: p.paramName + '（规格 ' + p.lsl + ' ~ ' + p.usl + ' ' + (p.unit || '') + '）' })) },
        { key: 'paramValue', label: '实测值', type: 'number', number: true, required: true },
        { key: 'sn', label: '产品二维码（可选）' },
        { key: 'dataSource', label: '数据来源', type: 'select', options: [
            { value: 'MANUAL', label: '人工填报' }, { value: 'DEVICE', label: '设备采集' }] }
    ];
    openModal({
        title: '录入 SPC 过程数据',
        body: `<div class="notice notice-info">超出规格限的数据会自动触发告警；每条数据都会纳入管制图判异分析。</div>`
            + formHtml(fields, { dataSource: 'MANUAL' }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '保存', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    try {
                        await post('/api/qc/spc', readForm(bodyEl, fields));
                        close();
                        toast('数据已录入', 'ok');
                        await reload();
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}

async function renderPareto(root) {
    const body = root.querySelector('#tab-body');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="days">
                    <option value="7" selected>近 7 天</option>
                    <option value="30">近 30 天</option>
                    <option value="90">近 90 天</option>
                </select>
                <button class="btn" id="refresh-btn">刷新</button>
            </div>
            <div id="pareto"></div>
        </div>
        <div class="card">
            <div class="card-title">不良发生工序分布</div>
            <div id="by-process"></div>
        </div>`;
    const load = async () => {
        const days = body.querySelector('#days').value;
        const [pareto, byProcess] = await Promise.all([
            get('/api/qc/pareto?days=' + days),
            get('/api/qc/defect-by-process?days=' + days)
        ]);
        const paretoData = pareto.data || {};
        const items = paretoData.items || [];
        const asOf = paretoData.asOf ? `统计截至 ${paretoData.asOf}；` : '';
        body.querySelector('#pareto').innerHTML = items.length
            ? `<div class="notice notice-warn">${asOf}共 ${paretoData.total} 件不良，其中前 3 类占比
                ${items.length >= 3 ? items[2].cumulative : items[items.length - 1].cumulative}%，
                应优先解决这些关键少数问题（QC 七大手法之柏拉图）。</div>`
                + paretoChart({ items })
            : '<div class="empty">该时间段没有不良记录；可切换到近 30 天查看历史数据。</div>';
        const list = byProcess.data || [];
        body.querySelector('#by-process').innerHTML = list.length
            ? barChart({
                labels: list.map(i => (cache.processes.find(p => p.processCode === i.processCode) || {}).processName || i.processCode),
                values: list.map(i => i.count),
                unit: ' 件'
            })
            : '<div class="empty">暂无数据</div>';
    };
    body.querySelector('#refresh-btn').onclick = load;
    body.querySelector('#days').onchange = load;
    await load();
}
