import { get } from '../api.js';
import { esc, $, tableHtml, pagerHtml, fmtTime, statusTag } from '../ui.js';

export const title = '操作日志';

export async function render(root) {
    root.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <input id="keyword" placeholder="按操作模块筛选，如 work-order" style="width:260px">
                <button class="btn" id="search-btn">查询</button>
            </div>
            <div class="notice notice-info">系统自动记录所有写操作（谁、什么时间、做了什么、结果如何），满足审计与追溯要求。</div>
            <div id="table"></div>
            <div id="pager"></div>
        </div>`;
    let pageNum = 1;
    const load = async () => {
        const res = await get(`/api/log/page?pageNum=${pageNum}&pageSize=20&keyword=`
            + encodeURIComponent(root.querySelector('#keyword').value.trim()));
        const page = res.data;
        root.querySelector('#table').innerHTML = tableHtml([
            { title: '时间', render: r => fmtTime(r.createTime) },
            { title: '模块', key: 'module' },
            { title: '操作', key: 'action' },
            { title: '操作人', key: 'operator' },
            { title: 'IP', key: 'ip' },
            { title: '耗时(ms)', key: 'costMs' },
            { title: '结果', render: r => r.resultCode === 200
                ? '<span class="tag tag-green">成功</span>'
                : '<span class="tag tag-red">失败(' + r.resultCode + ')</span>' }
        ], page.records, '暂无操作日志');
        root.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
        root.querySelectorAll('#pager button[data-page]').forEach(btn => {
            btn.onclick = () => {
                pageNum = Number(btn.dataset.page);
                load();
            };
        });
    };
    root.querySelector('#search-btn').onclick = () => {
        pageNum = 1;
        load();
    };
    await load();
}
