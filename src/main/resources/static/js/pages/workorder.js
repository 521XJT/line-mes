import { get, post } from '../api.js';
import { esc, $, tableHtml, pagerHtml, statusTag, progressHtml, openModal, formHtml, readForm,
    toast, showError, confirmModal, fmtTime, debounce } from '../ui.js';

export const title = '工单管理';

let state = { pageNum: 1, pageSize: 10, status: '', keyword: '' };

export async function render(root) {
    root.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部状态</option>
                    <option value="CREATED">已创建（待齐套）</option>
                    <option value="KIT_OK">齐套通过（待换线）</option>
                    <option value="LINE_OK">换线通过（待开工）</option>
                    <option value="RUNNING">生产中</option>
                    <option value="PAUSED">已暂停</option>
                    <option value="CLOSED">已完工</option>
                </select>
                <input id="keyword" placeholder="工单号 / 产品型号" style="width:220px">
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn" id="line-change-history">换线防错记录</button>
                <button class="btn btn-primary" id="create-btn">+ 新建工单</button>
            </div>
            <div id="table"></div>
            <div id="pager"></div>
        </div>
        <div class="notice notice-info">
            <strong>工单标准流程：</strong>创建工单 → ① 物料齐套校验 → ② 换线防错校验（程序/物料/料站三者一致）→ ③ 开工并生成产品二维码 → 扫码过站生产 → ④ 完工关单。
            未通过换线校验的工单，系统会拒绝开工。
        </div>
    `;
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
    root.querySelector('#keyword').onkeydown = ev => {
        if (ev.key === 'Enter') {
            root.querySelector('#search-btn').click();
        }
    };
    root.querySelector('#create-btn').onclick = () => openCreate(root);
    root.querySelector('#line-change-history').onclick = () => openLineChangeHistory();
    await load(root);
}

async function load(root) {
    const res = await get(`/api/work-order/page?pageNum=${state.pageNum}&pageSize=${state.pageSize}`
        + `&status=${encodeURIComponent(state.status)}&keyword=${encodeURIComponent(state.keyword)}`);
    const page = res.data;
    const columns = [
        { title: '工单号', render: r => '<strong>' + esc(r.woNo) + '</strong>' },
        { title: '产品型号', render: r => esc(r.productCode) + '<div style="font-size:12px;color:#97a5b8">'
            + esc(r.productName) + '</div>' },
        { title: '计划', key: 'planQty' },
        { title: '完成 / 进度', render: r => esc(r.doneQty) + ' 台' + progressHtml(r.progress) },
        { title: '良品 / 不良', render: r => `<span style="color:#17b26a">${r.goodQty}</span> /
            <span style="color:#e5484d">${r.defectQty}</span>` },
        { title: '不良率', render: r => `<span class="tag ${r.defectRate > 3 ? 'tag-red' : 'tag-green'}">${r.defectRate}%</span>` },
        { title: '程序版本', key: 'programVersion' },
        { title: '状态', render: r => statusTag(r.status) },
        { title: '计划时间', render: r => fmtTime(r.planStartTime).substring(0, 10) + ' ~ '
            + fmtTime(r.planEndTime).substring(0, 10) },
        { title: '操作', render: r => actionsHtml(r) }
    ];
    root.querySelector('#table').innerHTML = tableHtml(columns, page.records, '暂无工单');
    root.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
    root.querySelectorAll('#pager button[data-page]').forEach(btn => {
        btn.onclick = () => {
            const p = Number(btn.dataset.page);
            if (p >= 1) {
                state.pageNum = p;
                load(root);
            }
        };
    });
    root.querySelectorAll('button[data-act]').forEach(btn => {
        btn.onclick = () => handleAction(root, btn.dataset.act, btn.dataset.wo, btn.dataset.extra);
    });
}

function actionsHtml(wo) {
    const btns = [];
    if (wo.status === 'CREATED') {
        btns.push(['kit-check', 'btn btn-sm', '齐套校验']);
    }
    if (wo.status === 'CREATED' || wo.status === 'KIT_OK') {
        btns.push(['line-change', 'btn btn-sm btn-primary', '换线校验']);
    }
    if (wo.status === 'LINE_OK' || wo.status === 'PAUSED') {
        btns.push(['start', 'btn btn-sm btn-warn', '开工']);
    }
    if (wo.status === 'RUNNING' || wo.status === 'LINE_OK') {
        btns.push(['create-wip', 'btn btn-sm', '开工建码']);
    }
    if (wo.status === 'RUNNING') {
        btns.push(['pause', 'btn btn-sm', '暂停']);
        btns.push(['close', 'btn btn-sm', '关单']);
    }
    if (wo.status === 'PAUSED') {
        btns.push(['resume', 'btn btn-sm', '恢复生产']);
    }
    btns.push(['detail', 'btn btn-sm btn-ghost', '详情']);
    return '<div class="actions">' + btns.map(b =>
        `<button class="${b[1]}" data-act="${b[0]}" data-wo="${esc(wo.woNo)}">${b[2]}</button>`).join('') + '</div>';
}

async function handleAction(root, act, woNo, extra) {
    try {
        if (act === 'kit-check') {
            const res = await post(`/api/work-order/${woNo}/kit-check`);
            const d = res.data;
            const rows = d.items.map(i => `
                <tr><td>${esc(i.materialCode)}</td><td>${esc(i.materialName)}</td>
                <td>${i.qtyPer}</td><td>${i.required}</td><td>${i.stock}</td>
                <td>${i.enough ? '<span class="tag tag-green">充足</span>'
                    : '<span class="tag tag-red">缺 ' + i.shortage + '</span>'}</td></tr>`).join('');
            openModal({
                title: '物料齐套校验结果 · ' + woNo,
                wide: true,
                body: `<div class="notice ${d.result === 'PASS' ? 'notice-ok' : 'notice-err'}">${esc(d.message)}</div>
                    <div class="table-wrap"><table class="data"><thead><tr>
                    <th>物料编码</th><th>物料名称</th><th>单台用量</th><th>需求数量</th><th>当前库存</th><th>结论</th>
                    </tr></thead><tbody>${rows}</tbody></table></div>`,
                actions: [{ text: '知道了', cls: 'btn btn-primary' }]
            });
            await load(root);
            return;
        }
        if (act === 'line-change') {
            openLineChange(root, woNo);
            return;
        }
        if (act === 'start') {
            const res = await post(`/api/work-order/${woNo}/start`);
            toast(res.msg || '已开工', 'ok');
            await load(root);
            return;
        }
        if (act === 'create-wip') {
            openCreateWip(root, woNo);
            return;
        }
        if (act === 'pause') {
            await post(`/api/work-order/${woNo}/status`, { status: 'PAUSED' });
            toast('工单已暂停', 'warn');
            await load(root);
            return;
        }
        if (act === 'resume') {
            const res = await post(`/api/work-order/${woNo}/start`);
            toast(res.msg || '已恢复生产', 'ok');
            await load(root);
            return;
        }
        if (act === 'close') {
            confirmModal('关单确认', '确定要关闭工单 ' + woNo + ' 吗？关闭后不能再报工与过站。', async () => {
                await post(`/api/work-order/${woNo}/status`, { status: 'CLOSED' });
                toast('工单已关闭', 'ok');
                await load(root);
            });
            return;
        }
        if (act === 'detail') {
            const res = await get('/api/work-order/' + woNo);
            const wo = res.data;
            openModal({
                title: '工单详情 · ' + woNo,
                body: `<table class="data"><tbody>
                    <tr><th>产品型号</th><td>${esc(wo.productCode)} / ${esc(wo.productName)}</td></tr>
                    <tr><th>客户</th><td>${esc(wo.customer || '-')}</td></tr>
                    <tr><th>计划产量</th><td>${wo.planQty} 台</td></tr>
                    <tr><th>完成 / 良品 / 不良</th><td>${wo.doneQty} / ${wo.goodQty} / ${wo.defectQty}</td></tr>
                    <tr><th>程序版本</th><td>${esc(wo.programVersion)}</td></tr>
                    <tr><th>齐套校验</th><td>${wo.kitCheckResult || '未校验'} ${fmtTime(wo.kitCheckTime)}</td></tr>
                    <tr><th>计划开工</th><td>${fmtTime(wo.planStartTime)}</td></tr>
                    <tr><th>实际开工</th><td>${fmtTime(wo.actualStartTime)}</td></tr>
                    <tr><th>创建人</th><td>${esc(wo.createdBy)}</td></tr>
                    </tbody></table>`,
                actions: [{ text: '关闭', cls: 'btn btn-primary' }]
            });
        }
    } catch (e) {
        if (e.code === 409 || (e.msg && e.msg.indexOf('拦截') >= 0)) {
            openModal({
                title: '🛑 防错拦截',
                body: `<div class="notice notice-err" style="font-size:15px">${esc(e.msg)}</div>
                    <div style="font-size:13px;color:#5b6b80">系统已按防错规则阻止该操作，请确认物料 / 程序 / 料站后重试。</div>`,
                actions: [{ text: '知道了', cls: 'btn btn-danger' }]
            });
        } else {
            showError(e);
        }
    }
}

function openLineChange(root, woNo) {
    const fields = [
        { key: 'programVersion', label: '设备实际加载的程序版本', required: true,
          hint: '必须与工单要求一致。故意填错可以看到防错拦截效果。' },
        { key: 'lastProductCode', label: '上一产品型号（换线前）' },
        { key: 'remark', label: '备注' }
    ];
    get('/api/work-order/' + woNo).then(res => {
        const wo = res.data;
        openModal({
            title: '换线防错校验 · ' + woNo,
            body: `<div class="notice notice-info">工单要求程序版本：<strong>${esc(wo.programVersion)}</strong>；
                校验项：程序版本 + BOM 物料是否全部扫码上料 + 料站位置是否正确。</div>`
                + formHtml(fields, { programVersion: wo.programVersion, lastProductCode: '' }),
            actions: [
                { text: '取消', cls: 'btn' },
                {
                    text: '执行校验', cls: 'btn btn-primary',
                    onClick: async (close, bodyEl) => {
                        const data = readForm(bodyEl, fields);
                        data.woNo = woNo;
                        data.lineCode = wo.lineCode;
                        try {
                            const r = await post('/api/work-order/line-change-check', data);
                            const d = r.data;
                            close();
                            openModal({
                                title: d.result === 'PASS' ? '✅ 换线校验通过' : '🛑 换线校验拦截',
                                body: `<div class="notice ${d.result === 'PASS' ? 'notice-ok' : 'notice-err'}">${esc(d.message)}</div>
                                    <table class="data"><tbody>
                                    <tr><th>程序版本比对</th><td>${d.programCheck === 'OK' ? '✅ 一致' : '❌ 不一致'}</td></tr>
                                    <tr><th>BOM 物料上料</th><td>${d.materialCheck === 'OK' ? '✅ 全部已上料' : '❌ 有物料未上料'}</td></tr>
                                    <tr><th>料站位置比对</th><td>${d.feederCheck === 'OK' ? '✅ 正确' : '❌ 料站错误'}</td></tr>
                                    ${d.failReason ? '<tr><th>拦截原因</th><td style="color:#e5484d">' + esc(d.failReason) + '</td></tr>' : ''}
                                    </tbody></table>`,
                                actions: [{ text: '知道了', cls: 'btn btn-primary' }]
                            });
                            await load(root);
                        } catch (e) {
                            showError(e);
                        }
                    }
                }
            ]
        });
    });
}

function openCreateWip(root, woNo) {
    const fields = [{ key: 'qty', label: '生成产品二维码数量', type: 'number', number: true, required: true,
        hint: '每个二维码对应一台产品，是全程追溯的载体' }];
    get('/api/work-order/' + woNo).then(res => {
        const wo = res.data;
        openModal({
            title: '开工建码 · ' + woNo,
            body: `<div class="notice notice-info">产品：${esc(wo.productName)} ｜ 计划产量：${wo.planQty} 台</div>`
                + formHtml(fields, { qty: 10 }),
            actions: [
                { text: '取消', cls: 'btn' },
                {
                    text: '生成二维码', cls: 'btn btn-primary',
                    onClick: async (close, bodyEl) => {
                        try {
                            const data = readForm(bodyEl, fields);
                            const r = await post(`/api/work-order/${woNo}/create-wip`, { qty: data.qty });
                            close();
                            const list = r.data || [];
                            openModal({
                                title: '已生成产品二维码',
                                body: `<div class="notice notice-ok">共生成 ${list.length} 个二维码，可到"扫码过站"页面用这些 SN 模拟生产。</div>
                                    <div style="font-family:Consolas,monospace;font-size:13px;line-height:1.9;max-height:280px;overflow:auto">
                                    ${list.map(w => esc(w.sn) + '（首工序：' + esc(w.currentProcessCode) + '）').join('<br>')}</div>`,
                                actions: [{ text: '知道了', cls: 'btn btn-primary' }]
                            });
                            await load(root);
                        } catch (e) {
                            showError(e);
                        }
                    }
                }
            ]
        });
    });
}

async function openLineChangeHistory() {
    const res = await get('/api/work-order/line-change-history');
    const rows = (res.data || []).map(r => `<tr>
        <td>${esc(r.woNo)}</td><td>${esc(r.newProductCode)}</td><td>${esc(r.programVersion)}</td>
        <td>${r.programCheck === 'OK' ? '✅' : '❌'} / ${r.materialCheck === 'OK' ? '✅' : '❌'} / ${r.feederCheck === 'OK' ? '✅' : '❌'}</td>
        <td>${statusTag(r.result)}</td><td>${esc(r.operator)}</td><td>${fmtTime(r.checkTime)}</td></tr>`).join('');
    openModal({
        title: '换线防错校验记录',
        wide: true,
        body: '<div class="table-wrap"><table class="data"><thead><tr><th>工单号</th><th>产品</th><th>程序版本</th>'
            + '<th>程序/物料/料站</th><th>结果</th><th>操作人</th><th>校验时间</th></tr></thead><tbody>'
            + (rows || '<tr><td colspan="7" class="empty">暂无记录</td></tr>') + '</tbody></table></div>',
        actions: [{ text: '关闭', cls: 'btn btn-primary' }]
    });
}

function openCreate(root) {
    get('/api/product/list').then(res => {
        const fields = [
            { key: 'productCode', label: '产品型号', type: 'select', required: true,
              options: (res.data || []).map(p => ({ value: p.productCode, label: p.productCode + ' ' + p.productName })) },
            { key: 'planQty', label: '计划产量（台）', type: 'number', number: true, required: true },
            { key: 'customer', label: '客户' },
            { key: 'programVersion', label: '设备程序版本', hint: '不填则按产品自动生成，例如 PRG-CAM-2M-01-V1.0' },
            { key: 'planStartTime', label: '计划开工时间', placeholder: '2026-09-25 08:00:00' },
            { key: 'planEndTime', label: '计划完工时间', placeholder: '2026-09-26 20:00:00' }
        ];
        openModal({
            title: '新建生产工单',
            body: formHtml(fields, { planQty: 100 }),
            actions: [
                { text: '取消', cls: 'btn' },
                {
                    text: '创建工单', cls: 'btn btn-primary',
                    onClick: async (close, bodyEl) => {
                        const data = readForm(bodyEl, fields);
                        if (!data.productCode) {
                            toast('请选择产品型号', 'err');
                            return;
                        }
                        if (!data.planQty || data.planQty <= 0) {
                            toast('计划产量必须大于 0', 'err');
                            return;
                        }
                        try {
                            const r = await post('/api/work-order', data);
                            close();
                            toast('工单 ' + r.data.woNo + ' 创建成功，请先做物料齐套校验', 'ok');
                            await load(root);
                        } catch (e) {
                            showError(e);
                        }
                    }
                }
            ]
        });
    });
}
