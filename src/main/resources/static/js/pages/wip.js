import { get, post } from '../api.js';
import { esc, $, tableHtml, pagerHtml, statusTag, openModal, formHtml, readForm,
    toast, showError, confirmModal, fmtTime } from '../ui.js';

export const title = '扫码过站';

let state = { pageNum: 1, pageSize: 10, status: '', keyword: '' };
let cache = { processes: [], devices: [], orders: [] };

export async function render(root) {
    root.innerHTML = `
        <div class="scan-panel">
            <h3>扫码过站（产品二维码 + 工序 + 设备）</h3>
            <p>系统会自动校验：工序顺序是否正确、是否重复过站、工单是否在生产、工序时效（如等离子清洗后 4 小时内流转）</p>
            <div class="scan-row">
                <div class="field" style="flex:2">
                    <label>产品二维码（SN）</label>
                    <input id="sn" placeholder="扫码枪扫描或手动输入，如 WO20260925002-00061" autocomplete="off">
                </div>
                <div class="field">
                    <label>当前工序</label>
                    <select id="process"></select>
                </div>
                <div class="field">
                    <label>使用设备</label>
                    <select id="device"></select>
                </div>
                <div class="field">
                    <label>判定</label>
                    <select id="result">
                        <option value="PASS">合格 PASS</option>
                        <option value="FAIL">不合格 FAIL</option>
                    </select>
                </div>
                <div class="field hidden" id="defect-field">
                    <label>不良现象</label>
                    <select id="defect-code"></select>
                </div>
                <button class="btn btn-primary btn-lg" id="flow-btn">过站提交</button>
            </div>
            <div id="sn-info" style="margin-top:10px;font-size:13px;color:#9fc4e8"></div>
            <div id="scan-result"></div>
        </div>

        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部状态</option>
                    <option value="WAITING">在制</option>
                    <option value="DEFECT">不良待处理</option>
                    <option value="REPAIR">返修中</option>
                    <option value="FINISHED">已完工</option>
                    <option value="SCRAP">已报废</option>
                </select>
                <input id="keyword" placeholder="SN / 工单号" style="width:220px">
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn" id="report-btn">手工报工</button>
                <button class="btn" id="mock-btn">模拟设备上报数据</button>
            </div>
            <div id="table"></div>
            <div id="pager"></div>
        </div>
    `;

    const [processes, devices, orders, defectTypes] = await Promise.all([
        get('/api/process/list'),
        get('/api/device-base/list'),
        get('/api/work-order/active'),
        get('/api/defect-type/list')
    ]);
    cache.processes = processes.data || [];
    cache.devices = devices.data || [];
    cache.orders = orders.data || [];

    root.querySelector('#process').innerHTML = '<option value="">请选择工序</option>'
        + cache.processes.map(p => `<option value="${p.processCode}">${p.seqNo}. ${p.processName}</option>`).join('');
    root.querySelector('#device').innerHTML = '<option value="">不指定</option>'
        + cache.devices.map(d => `<option value="${d.deviceCode}">${d.deviceName}（${d.deviceCode}）</option>`).join('');
    cache.defectTypes = defectTypes.data || [];
    root.querySelector('#defect-code').innerHTML = '<option value="">请选择不良现象</option>'
        + cache.defectTypes.map(d => `<option value="${esc(d.defectCode)}">${esc(d.defectName)}（${esc(d.processCode)}）</option>`).join('');
    root.querySelector('#result').onchange = ev => {
        root.querySelector('#defect-field').classList.toggle('hidden', ev.target.value !== 'FAIL');
    };

    root.querySelector('#flow-btn').onclick = () => doFlow(root);
    root.querySelector('#sn').onkeydown = ev => {
        if (ev.key === 'Enter') {
            doFlow(root);
        }
    };
    root.querySelector('#sn').onblur = () => lookupSn(root);
    root.querySelector('#status-filter').onchange = ev => {
        state.status = ev.target.value;
        state.pageNum = 1;
        load(root);
    };
    root.querySelector('#search-btn').onclick = () => {
        state.keyword = root.querySelector('#keyword').value.trim();
        state.pageNum = 1;
        load(root);
    };
    root.querySelector('#report-btn').onclick = () => openReport(root);
    root.querySelector('#mock-btn').onclick = () => openMock();
    await load(root);
}

async function lookupSn(root) {
    const sn = root.querySelector('#sn').value.trim();
    const info = root.querySelector('#sn-info');
    if (!sn) {
        info.textContent = '';
        return;
    }
    try {
        const res = await get('/api/wip/' + encodeURIComponent(sn));
        const wip = res.data;
        info.innerHTML = `✅ 产品 ${esc(wip.sn)} ｜ 工单 ${esc(wip.woNo)} ｜ 状态 ${statusTag(wip.status)}
            ｜ 当前应过工序：<strong style="color:#fff">${esc(wip.currentProcessName || '-')}</strong>
            ｜ 进度 ${wip.finishStep}/${wip.totalStep}`;
        if (wip.currentProcessCode) {
            root.querySelector('#process').value = wip.currentProcessCode;
        }
    } catch (e) {
        info.innerHTML = '<span style="color:#ffb4b4">❌ ' + esc(e.msg || '未找到该二维码') + '</span>';
    }
}

async function doFlow(root) {
    const sn = root.querySelector('#sn').value.trim();
    const processCode = root.querySelector('#process').value;
    const deviceCode = root.querySelector('#device').value;
    const result = root.querySelector('#result').value;
    const box = root.querySelector('#scan-result');
    if (!sn) {
        toast('请先扫描或输入产品二维码', 'err');
        return;
    }
    if (!processCode) {
        toast('请选择当前工序', 'err');
        return;
    }
    try {
        const defectCode = root.querySelector('#defect-code').value;
        if (result === 'FAIL' && !defectCode) {
            toast('判不良时请选择不良现象', 'err');
            return;
        }
        const res = await post('/api/wip/flow', { sn, processCode, deviceCode, result, defectCode });
        const d = res.data;
        box.className = 'scan-result ok';
        box.innerHTML = `<strong>${esc(res.msg)}</strong>
            <div>SN：${esc(d.sn)} ｜ 工序：${esc(d.processName)} ｜ 操作人：${esc(d.operator)}</div>
            ${d.nextProcessName ? '<div>下一道工序：<strong>' + esc(d.nextProcessName) + '</strong></div>' : ''}
            ${d.warning ? '<div style="color:#ffe6bd;margin-top:6px">⚠ ' + esc(d.warning) + '</div>' : ''}
            <div style="font-size:12.5px;opacity:.85">完成进度：${d.finishStep}/${d.totalStep}</div>`;
        root.querySelector('#sn').value = '';
        root.querySelector('#sn-info').textContent = '';
        root.querySelector('#sn').focus();
        await load(root);
    } catch (e) {
        box.className = 'scan-result block';
        box.innerHTML = `<strong>🛑 ${esc(e.msg || '过站失败')}</strong>
            <div style="font-size:12.5px;margin-top:4px">请确认产品二维码、当前工序与判定是否正确。</div>`;
    }
}

async function load(root) {
    const res = await get(`/api/wip/page?pageNum=${state.pageNum}&pageSize=${state.pageSize}`
        + `&status=${encodeURIComponent(state.status)}&keyword=${encodeURIComponent(state.keyword)}`);
    const page = res.data;
    const columns = [
        { title: '产品二维码', render: r => '<strong>' + esc(r.sn) + '</strong>' },
        { title: '工单号', key: 'woNo' },
        { title: '产品', key: 'productCode' },
        { title: '当前工序', render: r => esc(r.currentProcessName || '-') },
        { title: '进度', render: r => `${r.finishStep}/${r.totalStep}` },
        { title: '状态', render: r => statusTag(r.status) + (r.holdFlag === 1 ? ' <span class="tag tag-red">已挂起</span>' : '') },
        { title: '最后更新', render: r => fmtTime(r.updateTime) },
        { title: '操作', render: r => `<div class="actions">
            <button class="btn btn-sm" data-act="trace" data-sn="${esc(r.sn)}">追溯</button>
            <button class="btn btn-sm" data-act="hold" data-sn="${esc(r.sn)}" data-hold="${r.holdFlag === 1 ? 0 : 1}">
            ${r.holdFlag === 1 ? '解挂' : '挂起'}</button></div>` }
    ];
    root.querySelector('#table').innerHTML = tableHtml(columns, page.records, '暂无在制品');
    root.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
    root.querySelectorAll('#pager button[data-page]').forEach(btn => {
        btn.onclick = () => {
            state.pageNum = Number(btn.dataset.page);
            load(root);
        };
    });
    root.querySelectorAll('button[data-act]').forEach(btn => {
        btn.onclick = async () => {
            try {
                if (btn.dataset.act === 'hold') {
                    await post('/api/wip/hold', {
                        sn: btn.dataset.sn,
                        hold: btn.dataset.hold === '1',
                        reason: '现场异常，班组长挂起'
                    });
                    toast('操作成功', 'ok');
                    await load(root);
                } else if (btn.dataset.act === 'trace') {
                    location.hash = '#/trace?sn=' + encodeURIComponent(btn.dataset.sn);
                }
            } catch (e) {
                showError(e);
            }
        };
    });
}

function openReport(root) {
    if (!cache.orders.length) {
        toast('当前没有在产工单', 'warn');
        return;
    }
    const fields = [
        { key: 'woNo', label: '工单号', type: 'select', required: true,
          options: cache.orders.map(o => ({ value: o.woNo, label: o.woNo + ' ' + o.productName })) },
        { key: 'processCode', label: '工序', type: 'select',
          options: cache.processes.map(p => ({ value: p.processCode, label: p.processName })) },
        { key: 'goodQty', label: '良品数量', type: 'number', number: true },
        { key: 'defectQty', label: '不良数量', type: 'number', number: true },
        { key: 'scrapQty', label: '报废数量', type: 'number', number: true },
        { key: 'remark', label: '备注', type: 'textarea' }
    ];
    openModal({
        title: '手工报工（设备不支持联网时使用）',
        body: formHtml(fields, { goodQty: 0, defectQty: 0, scrapQty: 0 }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '提交报工', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    try {
                        await post('/api/wip/report', readForm(bodyEl, fields));
                        close();
                        toast('报工成功', 'ok');
                        await load(root);
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}

function openMock() {
    const fields = [
        { key: 'paramCode', label: '监控参数', type: 'select',
          options: [
              { value: '', label: '全部参数' },
              { value: 'WB_TEMP', label: '焊线焊接温度 ℃' },
              { value: 'WB_PULL', label: '金线拉力 gf' },
              { value: 'WB_POWER', label: '焊线功率 mA' },
              { value: 'PLASMA_ANGLE', label: '等离子水滴角' },
              { value: 'AA_CPS', label: 'AA对比度CPS分数' },
              { value: 'AA_CENTER', label: 'AA光学中心偏差' },
              { value: 'MOUNT_VAC', label: '贴片吸嘴真空值' }
          ] },
        { key: 'rounds', label: '模拟条数', type: 'number', number: true },
        { key: 'noise', label: '波动系数（0.01~0.2）', type: 'number', number: true, step: '0.01' }
    ];
    openModal({
        title: '模拟设备上报数据（无硬件阶段的替代方案）',
        body: `<div class="notice notice-info">真实产线上这里对接设备 PLC / 设备软件；当前用模拟数据演示 SPC 管制图与判异告警。</div>`
            + formHtml(fields, { rounds: 12, noise: 0.06 }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '开始模拟', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    const data = readForm(bodyEl, fields);
                    try {
                        const res = await post(`/api/mock/device-data?paramCode=${encodeURIComponent(data.paramCode || '')}`
                            + `&rounds=${data.rounds || 10}&noise=${data.noise || 0.06}`);
                        close();
                        toast(res.data.message, 'ok');
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}
