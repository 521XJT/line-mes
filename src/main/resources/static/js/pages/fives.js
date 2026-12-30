import { get, post } from '../api.js';
import { esc, $, tableHtml, pagerHtml, statusTag, openModal, formHtml, readForm,
    toast, showError, fmtTime } from '../ui.js';
import { barChart } from '../chart.js';

export const title = '5S 整改';

export async function render(root) {
    const stats = await get('/api/fives/stats?days=30');
    const s = stats.data;
    root.innerHTML = `
        <div class="grid grid-4" style="margin-bottom:16px">
            <div class="kpi"><div class="kpi-label">近 30 天问题总数</div>
                <div class="kpi-value">${s.total}<span class="kpi-unit">条</span></div>
                <div class="kpi-sub">已闭环 ${s.closed} 条</div></div>
            <div class="kpi amber"><div class="kpi-label">待处理</div>
                <div class="kpi-value">${s.open}<span class="kpi-unit">条</span></div>
                <div class="kpi-sub">含整改中与待审核</div></div>
            <div class="kpi red"><div class="kpi-label">逾期未整改</div>
                <div class="kpi-value">${s.overdue}<span class="kpi-unit">条</span></div>
                <div class="kpi-sub">超过整改期限自动告警</div></div>
            <div class="kpi green"><div class="kpi-label">平均整改评分</div>
                <div class="kpi-value">${s.avgScore}<span class="kpi-unit">分</span></div>
                <div class="kpi-sub">审核人现场打分</div></div>
        </div>

        <div class="card">
            <div class="card-title">问题类型分布</div>
            <div id="type-chart"></div>
        </div>

        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部状态</option>
                    <option value="REPORTED">已上报（待指派）</option>
                    <option value="ASSIGNED">待整改</option>
                    <option value="SUBMITTED">待复查</option>
                    <option value="REVIEWED">待审核</option>
                    <option value="REJECTED">已驳回</option>
                    <option value="CLOSED">已闭环</option>
                </select>
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn" id="scan-btn">扫描逾期问题</button>
                <button class="btn btn-primary" id="report-btn">+ 上报 5S 问题</button>
            </div>
            <div id="table"></div>
        </div>

        <div class="notice notice-info">
            <strong>5S 整改闭环流程：</strong>问题上报（拍照描述）→ 指派责任人并设定期限 → 责任人提交整改（上传整改后照片）
            → 现场复查 → 审核（通过闭环 / 驳回重整改 / 降级调整）→ 逾期自动告警。
        </div>
    `;
    const typeList = s.typeList || [];
    root.querySelector('#type-chart').innerHTML = typeList.length
        ? barChart({
            labels: typeList.map(t => ({ SEIRI: '整理', SEITON: '整顿', SEISO: '清扫', SEIKETSU: '清洁', SHITSUKE: '素养', SAFETY: '安全' }[t.name] || t.name)),
            values: typeList.map(t => t.count),
            unit: ' 条'
        })
        : '<div class="empty">暂无数据</div>';

    let pageNum = 1;
    const load = async () => {
        const res = await get('/api/fives/page?pageNum=' + pageNum + '&pageSize=10&status='
            + root.querySelector('#status-filter').value);
        const page = res.data;
        root.querySelector('#table').innerHTML = tableHtml([
            { title: '问题单号', key: 'issueNo' },
            { title: '区域 / 类型', render: r => esc(r.area) + '<div style="font-size:12px;color:#97a5b8">'
                + esc(typeName(r.issueType)) + '</div>' },
            { title: '问题描述', key: 'description' },
            { title: '上报人', key: 'reporter' },
            { title: '责任人', render: r => esc(r.owner || '待指派') },
            { title: '整改期限', render: r => fmtTime(r.dueDate) },
            { title: '状态', render: r => statusTag(r.status) + (r.overdueFlag === 1 ? ' <span class="tag tag-red">逾期</span>' : '') },
            { title: '评分', render: r => r.score ? r.score + ' 分' : '-' },
            { title: '操作', render: r => actionsHtml(r) }
        ], page.records, '暂无 5S 问题');
        root.querySelector('#table').insertAdjacentHTML('beforeend',
            pagerHtml(page.total, page.pageNum, page.pageSize));
        root.querySelectorAll('button[data-page]').forEach(btn => {
            btn.onclick = () => {
                pageNum = Number(btn.dataset.page);
                load();
            };
        });
        root.querySelectorAll('button[data-act]').forEach(btn => {
            btn.onclick = () => act(load, btn.dataset.act, page.records.find(r => String(r.id) === btn.dataset.id));
        });
    };
    root.querySelector('#search-btn').onclick = load;
    root.querySelector('#status-filter').onchange = () => {
        pageNum = 1;
        load();
    };
    root.querySelector('#scan-btn').onclick = async () => {
        try {
            const res = await post('/api/fives/overdue-scan');
            toast(res.msg, 'ok');
            await load();
        } catch (e) {
            showError(e);
        }
    };
    root.querySelector('#report-btn').onclick = () => openReport(load);
    await load();
}

function typeName(code) {
    return { SEIRI: '整理', SEITON: '整顿', SEISO: '清扫', SEIKETSU: '清洁', SHITSUKE: '素养', SAFETY: '安全' }[code] || code;
}

function actionsHtml(r) {
    const btns = [];
    if (r.status === 'REPORTED') {
        btns.push(['assign', 'btn btn-sm btn-primary', '指派责任人']);
    }
    if (r.status === 'ASSIGNED' || r.status === 'REJECTED') {
        btns.push(['fix', 'btn btn-sm btn-primary', '提交整改']);
    }
    if (r.status === 'SUBMITTED') {
        btns.push(['review', 'btn btn-sm btn-warn', '现场复查']);
    }
    if (r.status === 'REVIEWED') {
        btns.push(['audit', 'btn btn-sm btn-primary', '审核']);
    }
    btns.push(['detail', 'btn btn-sm btn-ghost', '详情']);
    return '<div class="actions">' + btns.map(b =>
        `<button class="${b[1]}" data-act="${b[0]}" data-id="${r.id}">${b[2]}</button>`).join('') + '</div>';
}

async function act(reload, action, issue) {
    if (!issue) {
        return;
    }
    try {
        if (action === 'assign') {
            const fields = [
                { key: 'owner', label: '责任人', required: true,
                  hint: '可填：王小丽、陈明、赵工、李班长' },
                { key: 'dueDate', label: '整改期限', placeholder: '2026-10-01 18:00:00' }
            ];
            openModal({
                title: '指派整改责任人 · ' + issue.issueNo,
                body: formHtml(fields, { owner: '王小丽' }),
                actions: [
                    { text: '取消', cls: 'btn' },
                    {
                        text: '确认指派', cls: 'btn btn-primary',
                        onClick: async (close, bodyEl) => {
                            try {
                                await post(`/api/fives/${issue.id}/assign`, readForm(bodyEl, fields));
                                close();
                                toast('已指派', 'ok');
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
        if (action === 'fix') {
            const fields = [
                { key: 'fixDesc', label: '整改说明', type: 'textarea', required: true },
                { key: 'fixImageUrl', label: '整改后照片（可填图片地址）' }
            ];
            openModal({
                title: '提交整改 · ' + issue.issueNo,
                body: `<div class="notice notice-info">问题：${esc(issue.description)}</div>`
                    + formHtml(fields, { fixDesc: '已按要求完成整改并上传整改后照片' }),
                actions: [
                    { text: '取消', cls: 'btn' },
                    {
                        text: '提交整改', cls: 'btn btn-primary',
                        onClick: async (close, bodyEl) => {
                            try {
                                await post(`/api/fives/${issue.id}/fix`, readForm(bodyEl, fields));
                                close();
                                toast('整改已提交，等待复查', 'ok');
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
        if (action === 'review') {
            await post(`/api/fives/${issue.id}/review`);
            toast('复查完成，等待审核', 'ok');
            await reload();
            return;
        }
        if (action === 'audit') {
            const fields = [
                { key: 'result', label: '审核结论', type: 'select', options: [
                    { value: 'PASS', label: '通过（闭环）' },
                    { value: 'REJECT', label: '驳回（退回整改）' },
                    { value: 'DOWNGRADE', label: '降级（调整责任/标准）' }] },
                { key: 'score', label: '现场评分（0-15 分）', type: 'number', number: true },
                { key: 'remark', label: '审核意见', type: 'textarea' }
            ];
            openModal({
                title: '审核 · ' + issue.issueNo,
                body: formHtml(fields, { result: 'PASS', score: 10 }),
                actions: [
                    { text: '取消', cls: 'btn' },
                    {
                        text: '提交审核', cls: 'btn btn-primary',
                        onClick: async (close, bodyEl) => {
                            try {
                                await post(`/api/fives/${issue.id}/audit`, readForm(bodyEl, fields));
                                close();
                                toast('审核完成', 'ok');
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
        if (action === 'detail') {
            openModal({
                title: '5S 问题详情 · ' + issue.issueNo,
                body: `<table class="data"><tbody>
                    <tr><th>区域</th><td>${esc(issue.area)}（${esc(issue.lineCode || '-')}）</td></tr>
                    <tr><th>问题类型</th><td>${esc(typeName(issue.issueType))}</td></tr>
                    <tr><th>问题描述</th><td>${esc(issue.description)}</td></tr>
                    <tr><th>上报人 / 时间</th><td>${esc(issue.reporter)} / ${fmtTime(issue.reportTime)}</td></tr>
                    <tr><th>责任人</th><td>${esc(issue.owner || '待指派')}</td></tr>
                    <tr><th>整改期限</th><td>${fmtTime(issue.dueDate)} ${issue.overdueFlag === 1 ? '<span class="tag tag-red">已逾期</span>' : ''}</td></tr>
                    <tr><th>整改说明</th><td>${esc(issue.fixDesc || '未提交')}</td></tr>
                    <tr><th>整改时间</th><td>${fmtTime(issue.fixTime)}</td></tr>
                    <tr><th>审核人 / 结论</th><td>${esc(issue.auditor || '-')} / ${esc(issue.auditResult || '-')}</td></tr>
                    <tr><th>审核意见</th><td>${esc(issue.auditRemark || '-')}</td></tr>
                    <tr><th>评分</th><td>${issue.score || '-'}</td></tr>
                    <tr><th>当前状态</th><td>${statusTag(issue.status)}</td></tr>
                </tbody></table>`,
                actions: [{ text: '关闭', cls: 'btn btn-primary' }]
            });
        }
    } catch (e) {
        showError(e);
    }
}

function openReport(reload) {
    const fields = [
        { key: 'area', label: '区域', type: 'select', options: [
            'COB车间', 'SMT车间', 'AA车间', '包装区', '物料仓', '更衣室'] },
        { key: 'issueType', label: '问题类型', type: 'select', required: true, options: [
            { value: 'SEIRI', label: '整理 SEIRI' }, { value: 'SEITON', label: '整顿 SEITON' },
            { value: 'SEISO', label: '清扫 SEISO' }, { value: 'SEIKETSU', label: '清洁 SEIKETSU' },
            { value: 'SHITSUKE', label: '素养 SHITSUKE' }, { value: 'SAFETY', label: '安全 SAFETY' }] },
        { key: 'description', label: '问题描述', type: 'textarea', required: true },
        { key: 'imageUrl', label: '现场照片（可填图片地址）' },
        { key: 'dueDate', label: '期望整改期限', placeholder: '2026-10-01 18:00:00' }
    ];
    openModal({
        title: '上报 5S 问题',
        body: `<div class="notice notice-info">车间人员随手拍照上报，班组长指派责任人，限期整改并复查闭环。</div>`
            + formHtml(fields, { issueType: 'SEISO' }),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '提交上报', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    try {
                        await post('/api/fives', readForm(bodyEl, fields));
                        close();
                        toast('问题已上报', 'ok');
                        await reload();
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}
