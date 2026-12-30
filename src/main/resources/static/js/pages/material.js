import { get, post } from '../api.js';
import { esc, $, $$, tableHtml, pagerHtml, statusTag, openModal, formHtml, readForm,
    toast, showError, fmtTime, confirmModal } from '../ui.js';

export const title = '物料防错';

let tab = 'feed';
let state = { pageNum: 1, pageSize: 10, woNo: '', result: '' };
let cache = { materials: [], orders: [], devices: [] };

export async function render(root) {
    root.innerHTML = `
        <div class="tabs">
            <div class="tab ${tab === 'feed' ? 'active' : ''}" data-tab="feed">扫码上料（防错）</div>
            <div class="tab ${tab === 'record' ? 'active' : ''}" data-tab="record">上料记录</div>
            <div class="tab ${tab === 'stock' ? 'active' : ''}" data-tab="stock">库存与齐套校验</div>
        </div>
        <div id="tab-body"></div>
    `;
    $$('.tab', root).forEach(el => {
        el.onclick = () => {
            tab = el.dataset.tab;
            render(root);
        };
    });
    const [materials, orders, devices] = await Promise.all([
        get('/api/material/list'),
        get('/api/work-order/active'),
        get('/api/device-base/list')
    ]);
    cache.materials = materials.data || [];
    cache.orders = orders.data || [];
    cache.devices = devices.data || [];

    if (tab === 'feed') {
        renderFeed(root);
    } else if (tab === 'record') {
        await renderRecord(root);
    } else {
        await renderStock(root);
    }
}

function renderFeed(root) {
    const body = root.querySelector('#tab-body');
    if (!cache.orders.length) {
        body.innerHTML = '<div class="notice notice-warn">当前没有处于"待开工 / 生产中"的工单，请先创建工单并通过换线校验。</div>';
        return;
    }
    body.innerHTML = `
        <div class="scan-panel">
            <h3>上料扫码防错（对标 Fusion 防错系统）</h3>
            <p>扫描料盘二维码后，系统自动比对：物料是否在工单 BOM 内 → 料站位置是否一致 → 库存是否充足。不一致将直接拦截，从源头防止错料。</p>
            <div class="scan-row">
                <div class="field">
                    <label>工单号</label>
                    <select id="wo">${cache.orders.map(o =>
                        `<option value="${esc(o.woNo)}">${esc(o.woNo)} · ${esc(o.productName)}</option>`).join('')}</select>
                </div>
                <div class="field" style="flex:1.4">
                    <label>物料编码（扫码）</label>
                    <input id="material" placeholder="如 CIS-2M-001" autocomplete="off">
                </div>
                <div class="field">
                    <label>物料批次</label>
                    <input id="batch" placeholder="如 B260918-CIS-2M-001" autocomplete="off">
                </div>
                <div class="field">
                    <label>料站位置</label>
                    <input id="slot" placeholder="如 04" autocomplete="off">
                </div>
                <div class="field">
                    <label>上料数量</label>
                    <input id="qty" type="number" value="2000">
                </div>
                <button class="btn btn-primary btn-lg" id="feed-btn">上料校验</button>
            </div>
            <div id="feed-result"></div>
        </div>
        <div class="card">
            <div class="card-title">当前工单 BOM（上料依据）</div>
            <div id="bom-list"></div>
        </div>
    `;
    const wo = cache.orders.find(o => o.woNo === body.querySelector('#wo').value) || cache.orders[0];
    loadBom(body, wo);
    body.querySelector('#wo').onchange = ev => {
        const target = cache.orders.find(o => o.woNo === ev.target.value);
        loadBom(body, target);
    };
    body.querySelector('#feed-btn').onclick = () => doFeed(body);
    body.querySelector('#material').onkeydown = ev => {
        if (ev.key === 'Enter') {
            doFeed(body);
        }
    };
}

async function loadBom(body, wo) {
    if (!wo) {
        return;
    }
    const res = await get('/api/bom/list?keyword=' + encodeURIComponent(wo.productCode));
    const boms = res.data || [];
    body.querySelector('#bom-list').innerHTML = tableHtml([
        { title: '物料编码', render: r => '<strong>' + esc(r.materialCode) + '</strong>' },
        { title: '物料名称', key: 'materialName' },
        { title: '单台用量', render: r => r.qtyPer + ' ' + (r.unit || '') },
        { title: '上料工序', key: 'processCode' },
        { title: '应上料站', render: r => '<span class="tag tag-blue">' + esc(r.slotDesc || '-') + '</span>' },
        { title: '操作', render: r => `<button class="btn btn-sm" data-pick="${esc(r.materialCode)}"
            data-slot="${esc(r.slotDesc || '')}">点此上料</button>` }
    ], boms, '该产品未维护 BOM');
    body.querySelectorAll('button[data-pick]').forEach(btn => {
        btn.onclick = () => {
            body.querySelector('#material').value = btn.dataset.pick;
            body.querySelector('#slot').value = btn.dataset.slot;
            body.querySelector('#material').focus();
        };
    });
}

async function doFeed(body) {
    const materialCode = body.querySelector('#material').value.trim().toUpperCase();
    const box = body.querySelector('#feed-result');
    if (!materialCode) {
        toast('请扫码或输入物料编码', 'err');
        return;
    }
    const payload = {
        woNo: body.querySelector('#wo').value,
        materialCode,
        materialBatch: body.querySelector('#batch').value.trim(),
        slotNo: body.querySelector('#slot').value.trim(),
        reelQty: Number(body.querySelector('#qty').value || 0)
    };
    try {
        const res = await post('/api/material-ops/feed', payload);
        const d = res.data;
        box.className = 'scan-result ok';
        box.innerHTML = `<strong>✅ ${esc(res.msg)}</strong>
            <div>物料：${esc(d.materialCode)} ${esc(d.materialName || '')} ｜ 批次：${esc(payload.materialBatch || '-')}</div>
            <div style="font-size:12.5px;opacity:.85">剩余库存：${d.stockAfter}</div>`;
        body.querySelector('#material').value = '';
        body.querySelector('#material').focus();
        await loadBom(body, cache.orders.find(o => o.woNo === payload.woNo));
    } catch (e) {
        box.className = 'scan-result block';
        box.innerHTML = `<strong>🛑 ${esc(e.msg || '上料校验未通过')}</strong>
            <div style="font-size:12.5px;margin-top:4px">系统已拦截本次上料，并已通知班组长。请核对物料编码与料站位置。</div>`;
    }
}

async function renderRecord(root) {
    const body = root.querySelector('#tab-body');
    body.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="result-filter">
                    <option value="">全部结果</option>
                    <option value="MATCH">比对一致</option>
                    <option value="BLOCK">已拦截</option>
                </select>
                <input id="wo-filter" placeholder="工单号" style="width:200px">
                <button class="btn" id="search-btn">查询</button>
            </div>
            <div id="records"></div>
            <div id="pager"></div>
        </div>`;
    const load = async () => {
        const res = await get(`/api/material-ops/record/page?pageNum=${state.pageNum}&pageSize=${state.pageSize}`
            + `&woNo=${encodeURIComponent(body.querySelector('#wo-filter').value.trim())}`
            + `&result=${encodeURIComponent(body.querySelector('#result-filter').value)}`);
        const page = res.data;
        body.querySelector('#records').innerHTML = tableHtml([
            { title: '工单号', key: 'woNo' },
            { title: '物料', render: r => esc(r.materialCode) + '<div style="font-size:12px;color:#97a5b8">'
                + esc(r.materialName || '') + '</div>' },
            { title: '批次', key: 'materialBatch' },
            { title: '料站', key: 'slotNo' },
            { title: '数量', key: 'reelQty' },
            { title: '防错结论', render: r => statusTag(r.checkResult) },
            { title: '提示信息', render: r => '<span style="color:' + (r.checkResult === 'BLOCK' ? '#e5484d' : '#5b6b80') + '">'
                + esc(r.checkMsg || '物料与 BOM 一致') + '</span>' },
            { title: '操作人', key: 'operator' },
            { title: '上料时间', render: r => fmtTime(r.feedTime) }
        ], page.records, '暂无上料记录');
        body.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
        body.querySelectorAll('#pager button[data-page]').forEach(btn => {
            btn.onclick = () => {
                state.pageNum = Number(btn.dataset.page);
                load();
            };
        });
    };
    body.querySelector('#search-btn').onclick = () => {
        state.pageNum = 1;
        load();
    };
    await load();
}

async function renderStock(root) {
    const body = root.querySelector('#tab-body');
    const [materials, shortage] = await Promise.all([
        get('/api/material/list'),
        get('/api/material-ops/shortage')
    ]);
    const list = materials.data || [];
    const shortList = shortage.data || [];
    body.innerHTML = `
        ${shortList.length ? `<div class="notice notice-warn">⚠ 有 ${shortList.length} 种物料低于安全库存：
            ${shortList.map(m => esc(m.materialName) + '（' + m.stockQty + '/' + m.safetyStock + '）').join('、')}</div>` : ''}
        <div class="card">
            <div class="card-title">物料库存
                <span class="t-left"></span>
                <span><button class="btn btn-sm" id="stock-in-btn">物料入库</button></span></div>
            <div id="stock-table"></div>
        </div>`;
    body.querySelector('#stock-table').innerHTML = tableHtml([
        { title: '物料编码', render: r => '<strong>' + esc(r.materialCode) + '</strong>' },
        { title: '物料名称', key: 'materialName' },
        { title: '规格', key: 'spec' },
        { title: '类型', key: 'materialType' },
        { title: '供应商', key: 'supplier' },
        { title: '库存', render: r => `<strong>${r.stockQty}</strong> ${r.unit || ''}` },
        { title: '安全库存', render: r => r.safetyStock + ' ' + (r.unit || '') },
        { title: '状态', render: r => Number(r.stockQty) < Number(r.safetyStock)
            ? '<span class="tag tag-red">库存偏低</span>' : '<span class="tag tag-green">正常</span>' }
    ], list, '暂无物料');
    body.querySelector('#stock-in-btn').onclick = () => openStockIn(root);
}

function openStockIn(root) {
    const fields = [
        { key: 'materialCode', label: '物料', type: 'select', required: true,
          options: cache.materials.map(m => ({ value: m.materialCode, label: m.materialCode + ' ' + m.materialName })) },
        { key: 'batchNo', label: '批次号', required: true, placeholder: '如 B260925-CIS-2M-001' },
        { key: 'qty', label: '入库数量', type: 'number', number: true, required: true },
        { key: 'supplier', label: '供应商' }
    ];
    openModal({
        title: '物料入库',
        body: formHtml(fields, { qty: 1000 }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '确认入库', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    try {
                        await post('/api/material-ops/stock-in', readForm(bodyEl, fields));
                        close();
                        toast('入库成功', 'ok');
                        render(root);
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}
