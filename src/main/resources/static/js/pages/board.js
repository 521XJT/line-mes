import { get } from '../api.js';
import { esc, statusTag, progressHtml, toast } from '../ui.js';

export const title = '产线看板';

let timer = null;
let loading = false;

/** 页面切换或退出登录时停止看板轮询，避免旧页面的定时器在其他页面弹出“看板数据加载失败”。 */
export function stopPolling() {
    if (timer) {
        clearInterval(timer);
        timer = null;
    }
    loading = false;
}

export async function render(root) {
    stopPolling();
    root.innerHTML = `
        <div class="card" style="display:flex;align-items:center;gap:16px;flex-wrap:wrap">
            <div>
                <div style="font-size:16px;font-weight:600">COB / SMT 摄像头模组产线实时看板</div>
                <div style="font-size:12.5px;color:#5b6b80;margin-top:4px" id="board-updated">数据加载中 ...</div>
            </div>
            <div class="spacer" style="flex:1"></div>
            <label style="font-size:13px;color:#5b6b80;display:flex;align-items:center;gap:6px">
                <input type="checkbox" id="auto-refresh" checked> 每 15 秒自动刷新
            </label>
            <button class="btn btn-primary" id="refresh-btn">立即刷新</button>
        </div>
        <div class="board-grid" id="cards"></div>
        <div class="card" style="margin-top:16px">
            <div class="card-title">工序产能负荷（各工序已过站数量）</div>
            <div id="wip-by-process"></div>
        </div>
    `;

    const load = async (auto = false) => {
        if (loading) {
            return;
        }
        if (!root.querySelector('#board-updated')) {
            stopPolling();
            return;
        }
        loading = true;
        try {
            const [boardRes, countRes] = await Promise.all([
                get('/api/work-order/board'),
                get('/api/work-order/count')
            ]);
            // 请求返回时页面可能已切换，先确认当前页面仍是看板。
            const updatedEl = root.querySelector('#board-updated');
            if (!updatedEl) {
                stopPolling();
                return;
            }
            renderCards(root, boardRes.data || []);
            renderCounts(root, countRes.data || {});
            updatedEl.textContent = '最后更新：' + new Date().toLocaleTimeString('zh-CN');
        } catch (e) {
            const updatedEl = root.querySelector('#board-updated');
            if (!updatedEl) {
                stopPolling();
                return;
            }
            updatedEl.textContent = '数据加载失败，稍后将自动重试';
            // 自动轮询失败时只在页面内提示，不重复弹全局提示；手动刷新失败才弹窗。
            if (!auto) {
                toast(e.msg || '看板数据加载失败', 'err');
            }
        } finally {
            loading = false;
        }
    };

    root.querySelector('#refresh-btn').onclick = () => load(false);
    root.querySelector('#auto-refresh').onchange = ev => {
        if (timer) {
            clearInterval(timer);
            timer = null;
        }
        if (ev.target.checked) {
            timer = setInterval(() => load(true), 15000);
        }
    };
    if (root.querySelector('#auto-refresh').checked) {
        timer = setInterval(() => load(true), 15000);
    }
    await load(false);
}

function renderCards(root, list) {
    const el = root.querySelector('#cards');
    if (!list.length) {
        el.innerHTML = '<div class="empty">暂无在产工单</div>';
        return;
    }
    el.innerHTML = list.map(wo => {
        const rate = Number(wo.defectRate || 0);
        const rateColor = rate > 5 ? '#e5484d' : (rate > 3 ? '#f4a017' : '#17b26a');
        return `
        <div class="board-card">
            <h4>${esc(wo.productName || wo.productCode)}</h4>
            <div class="bc-sub">${esc(wo.woNo)} · ${esc(wo.lineCode || '')} ${statusTag(wo.status)}</div>
            <div class="board-metrics">
                <div><span>计划产量</span><strong>${wo.planQty}</strong></div>
                <div><span>已完成</span><strong style="color:#17b26a">${wo.doneQty}</strong></div>
                <div><span>不良数</span><strong style="color:#e5484d">${wo.defectQty}</strong></div>
                <div><span>不良率</span><strong style="color:${rateColor}">${rate}%</strong></div>
            </div>
            ${progressHtml(wo.progress)}
            <div style="display:flex;justify-content:space-between;font-size:12.5px;color:#5b6b80;margin-top:8px">
                <span>完工进度 ${wo.progress}%</span>
                <span>客户：${esc(wo.customer || '-')}</span>
            </div>
            <div style="font-size:12.5px;color:#97a5b8;margin-top:4px">
                开工：${esc(wo.actualStartTime || '未开工')} · 计划完工：${esc(wo.planEndTime || '-')}
            </div>
        </div>`;
    }).join('');
}

function renderCounts(root, counts) {
    const el = root.querySelector('#wip-by-process');
    const map = [
        ['CREATED', '已创建'], ['KIT_OK', '齐套通过'], ['LINE_OK', '待开工'],
        ['RUNNING', '生产中'], ['PAUSED', '已暂停'], ['CLOSED', '已完工']
    ];
    el.innerHTML = '<div class="grid grid-6">' + map.map(([key, label]) => `
        <div class="kpi">
            <div class="kpi-label">${label}</div>
            <div class="kpi-value" style="font-size:26px">${counts[key] || 0}<span class="kpi-unit">个</span></div>
        </div>`).join('') + '</div>';
}
