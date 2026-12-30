import { get, downloadCsv } from '../api.js';
import { esc, $, $$, tableHtml, statusTag, rateTag, pct, toast } from '../ui.js';
import { lineChart, barChart } from '../chart.js';

export const title = '统计报表';

let tab = 'production';

export async function render(root) {
    root.innerHTML = `
        <div class="tabs">
            <div class="tab ${tab === 'production' ? 'active' : ''}" data-tab="production">生产报表</div>
            <div class="tab ${tab === 'process' ? 'active' : ''}" data-tab="process">工序良率</div>
            <div class="tab ${tab === 'order' ? 'active' : ''}" data-tab="order">工单达成</div>
            <div class="tab ${tab === 'export' ? 'active' : ''}" data-tab="export">数据导出</div>
        </div>
        <div id="tab-body"></div>`;
    $$('.tab', root).forEach(el => {
        el.onclick = () => {
            tab = el.dataset.tab;
            render(root);
        };
    });
    const body = root.querySelector('#tab-body');
    if (tab === 'production') {
        const res = await get('/api/report/production-trend?days=14');
        const list = res.data || [];
        const totalGood = list.reduce((s, i) => s + i.good, 0);
        const totalDefect = list.reduce((s, i) => s + i.defect, 0);
        const total = totalGood + totalDefect;
        body.innerHTML = `
            <div class="grid grid-4" style="margin-bottom:16px">
                <div class="kpi green"><div class="kpi-label">近 14 天产量</div>
                    <div class="kpi-value">${totalGood}<span class="kpi-unit">台</span></div>
                    <div class="kpi-sub">不良 ${totalDefect} 台</div></div>
                <div class="kpi"><div class="kpi-label">综合良率</div>
                    <div class="kpi-value">${total ? (Math.round(totalGood * 10000 / total) / 100) : 0}%</div>
                    <div class="kpi-sub">良品 / 总产出</div></div>
                <div class="kpi amber"><div class="kpi-label">日均产量</div>
                    <div class="kpi-value">${Math.round(totalGood / 14)}<span class="kpi-unit">台</span></div>
                    <div class="kpi-sub">按 14 天平均</div></div>
                <div class="kpi purple"><div class="kpi-label">不良总数</div>
                    <div class="kpi-value">${totalDefect}<span class="kpi-unit">台</span></div>
                    <div class="kpi-sub">含报废</div></div>
            </div>
            <div class="card">
                <div class="card-title">近 14 天产量与良率</div>
                <div id="chart"></div>
            </div>
            <div class="card">
                <div class="card-title">每日明细</div>
                ${tableHtml([
                    { title: '日期', key: 'date' },
                    { title: '良品数', key: 'good' },
                    { title: '不良数', key: 'defect' },
                    { title: '总产出', key: 'total' },
                    { title: '良率', render: r => rateTag(r.yield) }
                ], list, '暂无数据')}
            </div>`;
        body.querySelector('#chart').innerHTML = lineChart({
            labels: list.map(i => i.date.substring(5)),
            series: [
                { name: '良品产量（台）', data: list.map(i => i.good), color: '#17b26a', area: true },
                { name: '良率（%）', data: list.map(i => i.yield), color: '#1fa9e6' }
            ]
        });
    } else if (tab === 'process') {
        const res = await get('/api/report/yield-by-process?days=30');
        const list = res.data || [];
        body.innerHTML = `
            <div class="card">
                <div class="card-title">各工序良率（按良率升序，便于识别瓶颈工序）</div>
                ${list.length ? barChart({
                    labels: list.map(i => i.processCode),
                    values: list.map(i => i.yield),
                    unit: '%'
                }) : '<div class="empty">暂无数据</div>'}
            </div>
            <div class="card">
                <div class="card-title">工序产出与不良明细（近 30 天）</div>
                ${tableHtml([
                    { title: '工序', key: 'processCode' },
                    { title: '良品数', key: 'good' },
                    { title: '不良数', key: 'defect' },
                    { title: '总产出', key: 'total' },
                    { title: '良率', render: r => rateTag(r.yield) }
                ], list, '暂无数据')}
            </div>`;
    } else if (tab === 'order') {
        const res = await get('/api/report/work-order-achievement?days=90');
        const list = res.data || [];
        body.innerHTML = `
            <div class="card">
                <div class="card-title">工单达成情况（近 90 天）</div>
                ${tableHtml([
                    { title: '工单号', key: 'woNo' },
                    { title: '产品', key: 'productCode' },
                    { title: '状态', render: r => statusTag(r.status) },
                    { title: '计划 / 完成', render: r => r.planQty + ' / ' + r.doneQty },
                    { title: '良品 / 不良', render: r => r.goodQty + ' / ' + r.defectQty },
                    { title: '达成率', render: r => rateTag(r.achieve) },
                    { title: '计划完工', render: r => (r.planEndTime || '').substring(0, 10) },
                    { title: '是否延期', render: r => r.delay
                        ? '<span class="tag tag-red">延期</span>' : '<span class="tag tag-green">正常</span>' }
                ], list, '暂无工单')}
            </div>`;
    } else {
        body.innerHTML = `
            <div class="card">
                <div class="card-title">报表导出（CSV，可用 Excel 直接打开）</div>
                <div class="grid grid-2">
                    <div class="card" style="box-shadow:none;border:1px solid #eef2f7">
                        <div class="card-title" style="font-size:14px">生产报表</div>
                        <div class="field"><label>统计天数</label><input id="days-1" type="number" value="30"></div>
                        <button class="btn btn-primary" data-export="production">导出生产报表</button>
                    </div>
                    <div class="card" style="box-shadow:none;border:1px solid #eef2f7">
                        <div class="card-title" style="font-size:14px">工序良率报表</div>
                        <div class="field"><label>统计天数</label><input id="days-2" type="number" value="30"></div>
                        <button class="btn btn-primary" data-export="process">导出工序良率</button>
                    </div>
                    <div class="card" style="box-shadow:none;border:1px solid #eef2f7">
                        <div class="card-title" style="font-size:14px">不良柏拉图数据</div>
                        <div class="field"><label>统计天数</label><input id="days-3" type="number" value="30"></div>
                        <button class="btn btn-primary" data-export="pareto">导出不良数据</button>
                    </div>
                    <div class="card" style="box-shadow:none;border:1px solid #eef2f7">
                        <div class="card-title" style="font-size:14px">OEE 报表</div>
                        <div class="field"><label>统计天数</label><input id="days-4" type="number" value="30"></div>
                        <button class="btn btn-primary" data-export="oee">导出 OEE 报表</button>
                    </div>
                    <div class="card" style="box-shadow:none;border:1px solid #eef2f7">
                        <div class="card-title" style="font-size:14px">工单达成报表</div>
                        <div class="field"><label>统计天数</label><input id="days-5" type="number" value="90"></div>
                        <button class="btn btn-primary" data-export="order">导出工单报表</button>
                    </div>
                </div>
            </div>`;
        const daysInputs = ['days-1', 'days-2', 'days-3', 'days-4', 'days-5'];
        body.querySelectorAll('button[data-export]').forEach(btn => {
            btn.onclick = () => {
                const type = btn.dataset.export;
                const days = Number(body.querySelector('#' + daysInputs[['production', 'process', 'pareto', 'oee', 'order'].indexOf(type)]).value || 30);
                downloadCsv(type, days);
                toast('已发起导出，请查看浏览器下载', 'ok');
            };
        });
    }
}
