import { get } from '../api.js';
import { esc, $, statusTag, tableHtml, fmtTime, toast, showError, openModal } from '../ui.js';

export const title = '全链路追溯';

let tab = 'sn';

export async function render(root) {
    const params = new URLSearchParams((location.hash.split('?')[1] || ''));
    const presetSn = params.get('sn') || '';
    root.innerHTML = `
        <div class="scan-panel">
            <h3>产品全流程追溯（扫码一键查询）</h3>
            <p>输入产品二维码，可查询：所属工单 → 使用的物料批次 → 每道工序的操作人/设备/时间/结果 → 检测记录 → 不良与返修记录</p>
            <div class="scan-row">
                <div class="field" style="flex:2">
                    <label>产品二维码（SN）</label>
                    <input id="sn-input" placeholder="扫码或输入 SN，如 WO20260925002-00061" value="${esc(presetSn)}" autocomplete="off">
                </div>
                <button class="btn btn-primary btn-lg" id="trace-btn">查询追溯</button>
            </div>
            <div class="scan-row" style="margin-top:12px">
                <div class="field" style="flex:2">
                    <label>或按物料批次反查（来料异常时快速圈定受影响产品）</label>
                    <input id="batch-input" placeholder="输入物料批次号，如 B260918-CIS-2M-001" autocomplete="off">
                </div>
                <button class="btn btn-lg" id="batch-btn">批次反查</button>
            </div>
        </div>
        <div id="result"></div>
    `;
    root.querySelector('#trace-btn').onclick = () => doTrace(root);
    root.querySelector('#sn-input').onkeydown = ev => {
        if (ev.key === 'Enter') {
            doTrace(root);
        }
    };
    root.querySelector('#batch-btn').onclick = () => doBatch(root);
    if (presetSn) {
        await doTrace(root);
    } else {
        await quickExamples(root);
    }
}

async function quickExamples(root) {
    try {
        const res = await get('/api/wip/page?pageNum=1&pageSize=6&keyword=');
        const list = res.data.records || [];
        root.querySelector('#result').innerHTML = `
            <div class="card">
                <div class="card-title">可追溯的在制品示例（点击直接查询）</div>
                <div class="toolbar">${list.map(w =>
                    `<button class="btn" data-sn="${esc(w.sn)}">${esc(w.sn)} · ${esc(w.currentProcessName || '已完工')}</button>`).join('')}
                </div>
                <div class="notice notice-info">说明：每个二维码对应一台产品，系统记录了它的完整制造履历。</div>
            </div>`;
        root.querySelectorAll('button[data-sn]').forEach(btn => {
            btn.onclick = () => {
                root.querySelector('#sn-input').value = btn.dataset.sn;
                doTrace(root);
            };
        });
    } catch (e) {
        root.querySelector('#result').innerHTML = '<div class="notice notice-err">' + esc(e.msg || '加载失败') + '</div>';
    }
}

async function doTrace(root) {
    const sn = root.querySelector('#sn-input').value.trim();
    if (!sn) {
        toast('请输入产品二维码', 'err');
        return;
    }
    const box = root.querySelector('#result');
    box.innerHTML = '<div class="empty">查询中 ...</div>';
    try {
        const res = await get('/api/trace/' + encodeURIComponent(sn));
        const d = res.data;
        const wo = d.workOrder || {};
        const wip = d.wip || {};
        const logs = d.processLogs || [];
        const inspects = d.inspections || [];
        const defects = d.defects || [];
        const materials = d.materials || [];

        const timeline = logs.map(log => `
            <div class="tl-item ${log.result === 'FAIL' ? 'fail' : ''}">
                <div class="tl-head">
                    <span class="tl-seq">${log.seqNo + 1}</span>
                    <strong>${esc(log.processName)}</strong>
                    ${statusTag(log.result)}
                </div>
                <div class="tl-meta">
                    <span>操作人：${esc(log.operator || '-')}</span>
                    <span>设备：${esc(log.deviceName || log.deviceCode || '-')}</span>
                    <span>进站：${fmtTime(log.inTime)}</span>
                    <span>出站：${fmtTime(log.outTime)}</span>
                    <span>用时：${log.durationSec || 0} 秒</span>
                </div>
            </div>`).join('');

        box.innerHTML = `
            <div class="grid grid-4" style="margin-bottom:16px">
                <div class="kpi"><div class="kpi-label">产品二维码</div>
                    <div class="kpi-value" style="font-size:17px;word-break:break-all">${esc(d.sn)}</div>
                    <div class="kpi-sub">${statusTag(wip.status)}</div></div>
                <div class="kpi"><div class="kpi-label">所属工单 / 产品</div>
                    <div class="kpi-value" style="font-size:17px">${esc(wo.woNo || '-')}</div>
                    <div class="kpi-sub">${esc(d.product ? d.product.productName : wip.productCode)}</div></div>
                <div class="kpi green"><div class="kpi-label">制造进度</div>
                    <div class="kpi-value">${d.progress}%</div>
                    <div class="kpi-sub">已完成 ${wip.finishStep}/${wip.totalStep} 道工序</div></div>
                <div class="kpi ${defects.length ? 'red' : 'green'}"><div class="kpi-label">质量记录</div>
                    <div class="kpi-value">${defects.length}<span class="kpi-unit">条不良</span></div>
                    <div class="kpi-sub">检测记录 ${inspects.length} 条</div></div>
            </div>

            <div class="card">
                <div class="card-title">追溯结论</div>
                <div class="notice ${defects.length ? 'notice-warn' : 'notice-ok'}">${esc(d.conclusion)}</div>
            </div>

            <div class="grid grid-2">
                <div class="card">
                    <div class="card-title">工序流转履历（${logs.length} 道）</div>
                    <div class="timeline">${timeline || '<div class="empty">暂无过站记录</div>'}</div>
                </div>
                <div>
                    <div class="card">
                        <div class="card-title">工单信息</div>
                        <table class="data"><tbody>
                            <tr><th>客户</th><td>${esc(wo.customer || '-')}</td></tr>
                            <tr><th>计划 / 完成</th><td>${wo.planQty} / ${wo.doneQty} 台</td></tr>
                            <tr><th>程序版本</th><td>${esc(wo.programVersion || '-')}</td></tr>
                            <tr><th>实际开工</th><td>${fmtTime(wo.actualStartTime)}</td></tr>
                            <tr><th>产线</th><td>${esc(wo.lineCode || '-')}</td></tr>
                        </tbody></table>
                    </div>
                    <div class="card">
                        <div class="card-title">使用物料批次（${materials.length} 项）</div>
                        <div class="table-wrap" style="max-height:280px">
                        <table class="data"><thead><tr><th>物料编码</th><th>物料名称</th><th>批次</th><th>上料时间</th><th>操作人</th></tr></thead>
                        <tbody>${materials.map(m => `<tr><td>${esc(m.materialCode)}</td><td>${esc(m.materialName)}</td>
                            <td>${esc(m.materialBatch || '-')}</td><td>${fmtTime(m.feedTime)}</td><td>${esc(m.operator)}</td></tr>`)
                            .join('') || '<tr><td colspan="5" class="empty">暂无上料记录</td></tr>'}</tbody></table></div>
                    </div>
                </div>
            </div>

            <div class="grid grid-2">
                <div class="card">
                    <div class="card-title">检测记录（${inspects.length} 条）</div>
                    ${tableHtml([
                        { title: '类型', key: 'inspectType' },
                        { title: '工序', key: 'processCode' },
                        { title: '抽样/不良', render: r => r.sampleQty + ' / ' + r.defectQty },
                        { title: '结论', render: r => statusTag(r.result) },
                        { title: '不良描述', render: r => esc(r.defectDesc || '-') },
                        { title: '检验员', key: 'inspector' },
                        { title: '时间', render: r => fmtTime(r.inspectTime) }
                    ], inspects, '暂无检测记录')}
                </div>
                <div class="card">
                    <div class="card-title">不良与返修记录（${defects.length} 条）</div>
                    ${tableHtml([
                        { title: '不良单号', key: 'defectNo' },
                        { title: '不良现象', key: 'defectName' },
                        { title: '工序', key: 'processCode' },
                        { title: '处置', render: r => r.handleType || '-' },
                        { title: '状态', render: r => statusTag(r.handleStatus) },
                        { title: '发现时间', render: r => fmtTime(r.discoverTime) }
                    ], defects, '无不良记录 👍')}
                </div>
            </div>
        `;
    } catch (e) {
        box.innerHTML = '<div class="notice notice-err">' + esc(e.msg || '查询失败') + '</div>';
    }
}

async function doBatch(root) {
    const batchNo = root.querySelector('#batch-input').value.trim();
    if (!batchNo) {
        toast('请输入物料批次号', 'err');
        return;
    }
    const box = root.querySelector('#result');
    try {
        const res = await get('/api/trace/batch/' + encodeURIComponent(batchNo));
        const d = res.data;
        box.innerHTML = `
            <div class="card">
                <div class="card-title">批次反查结果 · ${esc(d.batchNo)}</div>
                <div class="notice notice-warn">该批次物料共影响 <strong>${d.affectedCount}</strong> 个生产工单，出现来料质量问题时可按此快速圈定受影响产品。</div>
                ${tableHtml([
                    { title: '工单号', key: 'woNo' },
                    { title: '产品型号', key: 'productCode' },
                    { title: '产品名称', key: 'productName' },
                    { title: '工单状态', render: r => statusTag(r.woStatus) },
                    { title: '已完成数量', key: 'doneQty' }
                ], d.affectedWorkOrders, '无受影响工单')}
            </div>
            <div class="card">
                <div class="card-title">上料明细（${d.records.length} 条）</div>
                ${tableHtml([
                    { title: '工单号', key: 'woNo' },
                    { title: '物料', render: r => esc(r.materialCode) + ' ' + esc(r.materialName) },
                    { title: '料站', key: 'slotNo' },
                    { title: '上料数量', key: 'reelQty' },
                    { title: '上料时间', render: r => fmtTime(r.feedTime) },
                    { title: '操作人', key: 'operator' },
                    { title: '防错结论', render: r => statusTag(r.checkResult) }
                ], d.records)}
            </div>`;
    } catch (e) {
        box.innerHTML = '<div class="notice notice-err">' + esc(e.msg || '批次查询失败') + '</div>';
    }
}
