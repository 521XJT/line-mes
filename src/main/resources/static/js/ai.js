// 产线 AI 智能体：整页工作台 + 多模型选择 + 受控工具调用 + 本地知识库
import { get, post, getUser } from './api.js';
import { esc, toast, showError, openModal, confirmModal } from './ui.js';
import { lineChart, barChart, paretoChart, donut, controlChart } from './chart.js';

const STORE = 'mes_ai_state';
const QUICK = [
    '今天先看什么？',
    '今天产量和良率怎么样？',
    '哪个工序良率最低？',
    '现在有哪些未处理告警？',
    '怎么进行换线校验？',
    '不良品怎么返修和闭环？',
    'SPC 管制图怎么看？'
];

const EXAMPLES = [
    { title: '今天的生产怎么样', q: '今天产量和良率怎么样？', desc: '产量、不良、良率、在制与工单进度', tone: 'blue' },
    { title: '先看哪台设备', q: '今天哪几台设备最可能出问题？', desc: '四因子风险排序与处置建议', tone: 'amber' },
    { title: '查一个 SN 的履历', q: '查 WO20261201002-00040 的完整追溯', desc: '工序、物料批次、操作人与检测记录', tone: 'green' },
    { title: '换线怎么校验', q: '怎么进行换线校验？', desc: '程序、BOM、料站三项校验规则', tone: 'violet' }
];

let cfg = null;
let cfgPromise = null;
let state = { providerCode: '', model: '', messages: [], busy: false, context: null, runbook: null };

const CTX_META = {
    sn: { label: '产品SN', hint: '支持 CN / WO 开头的产品二维码' },
    order: { label: '生产工单', hint: '例如 WO20261208004' },
    device: { label: '设备', hint: '例如 COB-AA-01 / SMT-MNT-01' },
    defect: { label: '不良单', hint: '例如 DF12080001' }
};
let rootEl;
let bodyEl;
let modelSel;

const FAB_POS_KEY = 'mes_ai_fab_pos';
let fabEl;
let floatPanelEl;
let floatBodyEl;
let floatModelSel;
let floatTextEl;
let floatSendEl;
let floatQuickEl;
let floatDrag = null;
let suppressFabClick = false;
let floatOpening = false;

export const title = 'AI 智能体';

export async function render(root) {
    rootEl = root;
    root.innerHTML = '<div class="ai-loading"><span></span>正在加载智能体配置…</div>';
    try {
        await ensureCfg();
    } catch (e) {
        root.innerHTML = '<div class="notice notice-err">智能体配置加载失败：' + esc(e.msg || e.message || '') + '</div>';
        return;
    }
    if (!cfg || cfg.enabled === false) {
        root.innerHTML = '<div class="notice notice-info">当前环境未启用 AI 智能体。</div>';
        return;
    }
    loadState();
    root.innerHTML = pageHtml();
    bodyEl = root.querySelector('#ai-page-body');
    modelSel = root.querySelector('#ai-model');
    bindEvents();
    fillModels();
    renderRolebar();
    renderContext();
    renderRunbook();
    renderMessages();
    renderAudit();
    renderSideCaps();

    const params = new URLSearchParams(location.search);
    const ask = params.get('ask');
    if (ask) {
        params.delete('ask');
        params.delete('ai');
        const qs = params.toString();
        history.replaceState(null, '', location.pathname + (qs ? '?' + qs : '') + location.hash);
        setTimeout(() => send(ask), 120);
    }
}

async function ensureCfg() {
    if (cfg) {
        return cfg;
    }
    if (!cfgPromise) {
        cfgPromise = get('/api/ai/config').then(res => {
            cfg = res.data;
            return cfg;
        }).catch(e => {
            cfgPromise = null;
            throw e;
        });
    }
    return cfgPromise;
}

function pageHtml() {
    return `
    <div class="ai-workspace">
        <section class="ai-stage">
            <header class="ai-stage-head">
                <div class="ai-stage-title">
                    <div class="ai-orb">AI</div>
                    <div>
                        <h2>产线 AI 助手</h2>
                        <p id="ai-sub">正在加载模型列表…</p>
                    </div>
                </div>
                <div class="ai-stage-tools">
                    <span class="ai-rolebar" id="ai-rolebar"></span>
                    <button class="btn btn-sm btn-ghost" id="ai-scan">扫码带入</button>
                    <button class="btn btn-sm btn-ghost" id="ai-cap">能力与权限</button>
                    <button class="btn btn-sm btn-ghost" id="ai-clear">清空</button>
                    <button class="btn btn-sm btn-ghost" id="ai-settings">模型设置</button>
                </div>
            </header>
            <div class="ai-stage-bar">
                <span class="ai-bar-label">模型</span>
                <select id="ai-model" class="ai-model-select"></select>
                <button class="btn btn-sm" id="ai-test">测试连接</button>
                <span class="ai-bar-hint"><i></i> 数据查询走业务接口 · 写操作需人工确认</span>
            </div>
            <div class="ai-context-strip hidden" id="ai-context-strip"></div>
            <div class="ai-runbook-slot hidden" id="ai-runbook-slot"></div>
            <div class="ai-page-body" id="ai-page-body"></div>
            <div class="ai-quick" id="ai-quick"></div>
            <div class="ai-composer">
                <textarea id="ai-text" rows="1" placeholder="问我：今天产量多少？/ 怎么换线校验？/ 查 WO20261201002-00040 的追溯"></textarea>
                <button class="btn btn-primary" id="ai-send">发送</button>
            </div>
            <div class="ai-footnote">回答中的数字来自本次业务查询；查询、拒绝与确认执行都会写入调用审计。</div>
        </section>

        <aside class="ai-rail">
            <div class="ai-rail-card ai-rail-hero">
                <div class="ai-rail-kicker">安全边界</div>
                <h3>模型不直接接触数据库</h3>
                <p>模型只负责理解问题与组织语言；查什么、能不能查、写完谁确认，由程序控制。</p>
                <div class="ai-guard-list">
                    <div class="ai-guard"><span>01</span><div><b>输入护栏</b><small>提示注入、删库指令在调用模型前拦截</small></div></div>
                    <div class="ai-guard"><span>02</span><div><b>角色鉴权</b><small>18 项能力按角色下发，越权请求直接拒绝</small></div></div>
                    <div class="ai-guard"><span>03</span><div><b>二次确认</b><small>写操作一次性令牌，人工确认后才落库</small></div></div>
                    <div class="ai-guard"><span>04</span><div><b>数字回查</b><small>百分比与小数必须能在取数结果中找到</small></div></div>
                </div>
            </div>

            <div class="ai-rail-card">
                <div class="ai-rail-head">
                    <h3>能力概览</h3>
                    <button class="ai-link" id="ai-all-cap">查看全部</button>
                </div>
                <div class="ai-cap-stats">
                    <div><b>18</b><span>项受控能力</span></div>
                    <div><b>14</b><span>项查询</span></div>
                    <div><b>4</b><span>项受控写操作</span></div>
                </div>
                <div class="ai-write-list" id="ai-write-list"></div>
                <div class="ai-template-line" id="ai-template-line"></div>
            </div>

            <div class="ai-rail-card" id="ai-audit-card">
                <div class="ai-rail-head"><h3>最近调用</h3><span class="ai-rail-note">审计留痕</span></div>
                <div class="ai-audit-mini" id="ai-audit-mini">加载中…</div>
            </div>
        </aside>
    </div>`;
}

function bindEvents() {
    rootEl.querySelector('#ai-clear').onclick = () => {
        confirmModal('清空对话', '确定要清空当前对话记录吗？', () => {
            state.messages = [];
            state.runbook = null;
            saveState();
            renderMessages();
            renderRunbook();
        });
    };
    rootEl.querySelector('#ai-settings').onclick = openSettings;
    rootEl.querySelector('#ai-cap').onclick = openCapabilities;
    rootEl.querySelector('#ai-all-cap').onclick = openCapabilities;
    rootEl.querySelector('#ai-test').onclick = testConnection;
    bindComposer(rootEl.querySelector('#ai-text'), rootEl.querySelector('#ai-send'));
    bindQuick(rootEl.querySelector('#ai-quick'));
    rootEl.querySelector('#ai-scan').onclick = openScanContext;
    bindContextStrip(rootEl.querySelector('#ai-context-strip'));
    bindRunbookSlot(rootEl.querySelector('#ai-runbook-slot'));
    modelSel.onchange = () => syncModelFrom(modelSel);
    bindMessageClicks(bodyEl);
}

function bindComposer(input, btn) {
    if (!input || !btn) {
        return;
    }
    btn.onclick = () => {
        const text = input.value;
        input.value = '';
        input.style.height = 'auto';
        send(text);
    };
    input.onkeydown = ev => {
        if (ev.key === 'Enter' && !ev.shiftKey) {
            ev.preventDefault();
            btn.click();
        }
    };
    input.oninput = () => {
        input.style.height = 'auto';
        input.style.height = Math.min(120, input.scrollHeight) + 'px';
    };
}

function bindQuick(el) {
    if (!el) {
        return;
    }
    el.innerHTML = QUICK.map(q =>
        `<span class="ai-chip" data-q="${esc(q)}">${esc(q)}</span>`).join('');
    el.onclick = ev => {
        const chip = ev.target.closest('.ai-chip');
        if (chip) {
            send(chip.dataset.q);
        }
    };
}

function bindMessageClicks(el) {
    if (!el) {
        return;
    }
    el.onclick = ev => {
        const example = ev.target.closest('[data-q]');
        if (example && el.contains(example)) {
            send(example.dataset.q);
            return;
        }
        const ok = ev.target.closest('[data-confirm]');
        if (ok) {
            confirmAction(ok.dataset.confirm, ok);
            return;
        }
        const no = ev.target.closest('[data-cancel]');
        if (no) {
            const card = no.closest('.ai-confirm');
            const cap = card ? card.dataset.capability : '';
            if (card) {
                card.classList.add('done');
                card.querySelector('.ai-confirm-foot').innerHTML = '<span class="ai-confirm-ttl">已取消，未执行任何写操作</span>';
            }
            if (cap && state.runbook && Array.isArray(state.runbook.pending)) {
                state.runbook.pending = state.runbook.pending.filter(x => x !== cap);
            }
            consumeConfirmToken(no.dataset.cancel);
            saveState();
            renderRunbook();
        }
    };
}

function syncModelFrom(sel) {
    const [code, model] = (sel.value || '|').split('|');
    state.providerCode = code;
    state.model = model;
    saveState();
    [modelSel, floatModelSel].forEach(other => {
        if (other && other !== sel) {
            other.value = sel.value;
        }
    });
    updateSubTitle();
}

function consumeConfirmToken(token) {
    if (!token) {
        return;
    }
    state.messages.forEach(m => {
        if (Array.isArray(m.pendingConfirms)) {
            m.pendingConfirms = m.pendingConfirms.filter(c => c.token !== token);
        }
    });
}

function loadState() {
    try {
        const raw = localStorage.getItem(STORE);
        if (raw) {
            const saved = JSON.parse(raw);
            state.providerCode = saved.providerCode || '';
            state.model = saved.model || '';
            state.messages = Array.isArray(saved.messages) ? saved.messages : [];
            const ctx = saved.context ? detectContext(saved.context.id) : null;
            state.context = (ctx && saved.context.type === ctx.type) ? ctx : null;
            state.runbook = (saved.runbook && typeof saved.runbook === 'object' && saved.runbook.id) ? saved.runbook : null;
        } else {
            state.context = null;
            state.runbook = null;
        }
    } catch (e) {
        state.messages = [];
        state.context = null;
        state.runbook = null;
    }
}

function saveState() {
    try {
        localStorage.setItem(STORE, JSON.stringify({
            providerCode: state.providerCode,
            model: state.model,
            messages: state.messages.slice(-40),
            context: state.context,
            runbook: state.runbook
        }));
    } catch (e) {
        // 忽略存储失败
    }
}

/* ---------------- 扫码带入对象 / 异常处置剧本 / 证据链 ---------------- */
const CTX_PATTERNS = [
    { type: 'sn', re: /^[A-Z]{2,4}\d{8,}-\d{5}$/ },
    { type: 'order', re: /^WO\d{11}$/ },
    { type: 'defect', re: /^DF\d{8,}$/ },
    { type: 'device', re: /^[A-Z]{2,4}(?:-[A-Z0-9]{1,6}){1,3}$/ }
];

function detectContext(raw) {
    const code = String(raw || '').trim().toUpperCase();
    if (!code) {
        return null;
    }
    for (const p of CTX_PATTERNS) {
        if (p.re.test(code)) {
            return { type: p.type, id: code };
        }
    }
    return null;
}

function contextLabel(type) {
    return (CTX_META[type] && CTX_META[type].label) || '对象';
}

function contextQuestions(ctx) {
    if (!ctx) {
        return [];
    }
    const id = ctx.id;
    if (ctx.type === 'sn') {
        return ['查这个 SN 的完整追溯：' + id, '查这个 SN 的物料批次：' + id];
    }
    if (ctx.type === 'order') {
        return ['查工单 ' + id + ' 的详情和齐套情况', '分析工单 ' + id + ' 的工序良率和瓶颈'];
    }
    if (ctx.type === 'device') {
        return ['这台设备 ' + id + ' 的健康风险怎么样？', '生成这台设备 ' + id + ' 的今日点检任务'];
    }
    if (ctx.type === 'defect') {
        return ['把不良单 ' + id + ' 处置为返修', '把不良单 ' + id + ' 报废'];
    }
    return [];
}

function setContext(ctx) {
    state.context = ctx ? { type: ctx.type, id: ctx.id } : null;
    saveState();
    renderContext();
}

function clearContext() {
    state.context = null;
    saveState();
    renderContext();
}

function renderContext() {
    const ctx = state.context;
    const slots = [
        { el: rootEl && rootEl.querySelector('#ai-context-strip'), compact: false },
        { el: floatPanelEl && floatPanelEl.querySelector('#ai-float-context'), compact: true }
    ];
    slots.forEach(slot => {
        const el = slot.el;
        if (!el) {
            return;
        }
        if (!ctx) {
            el.classList.add('hidden');
            el.innerHTML = '';
            return;
        }
        const meta = CTX_META[ctx.type] || { label: '对象' };
        const questions = contextQuestions(ctx).slice(0, slot.compact ? 1 : 2);
        el.innerHTML = '<span class="ai-ctx-tag">' + esc(meta.label) + '</span>'
            + '<b class="ai-ctx-id">' + esc(ctx.id) + '</b>'
            + (slot.compact ? '' : '<span class="ai-ctx-tip">扫码带入 · 自动补全工具参数</span>')
            + questions.map(q => '<button type="button" class="ai-chip ai-ctx-chip" data-ctx-q="' + esc(q) + '">' + esc(q) + '</button>').join('')
            + '<button type="button" class="ai-ctx-clear" data-ctx-clear>清除</button>';
        el.classList.remove('hidden');
    });
}

function bindContextStrip(el) {
    if (!el) {
        return;
    }
    el.onclick = ev => {
        const q = ev.target.closest('[data-ctx-q]');
        if (q) {
            send(q.dataset.ctxQ);
            return;
        }
        if (ev.target.closest('[data-ctx-clear]')) {
            clearContext();
        }
    };
}

function openScanContext() {
    openModal({
        title: '扫码带入对象',
        body: `<div class="ai-scan-modal">
            <p>把扫码枪读到的编码粘贴或扫入输入框，当前对话会自动带入这个对象；模型调用工具时会补全对应参数。</p>
            <input id="ai-context-input" class="ai-scan-input" autocomplete="off" placeholder="例如 COB-AA-01 / WO20261208004 / WO20261201002-00040">
            <div class="ai-scan-help">支持：产品 SN、生产工单（WO）、设备编码、不良单（DF）。带入后可在对话上方一键清除。</div>
            <div class="ai-scan-examples">
                <button type="button" class="ai-chip" data-scan-example="COB-AA-01">设备 COB-AA-01</button>
                <button type="button" class="ai-chip" data-scan-example="WO20261208004">工单 WO20261208004</button>
                <button type="button" class="ai-chip" data-scan-example="WO20261201002-00040">产品 SN 00040</button>
                <button type="button" class="ai-chip" data-scan-example="DF12080001">不良单 DF12080001</button>
            </div></div>`,
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '带入',
                cls: 'btn btn-primary',
                onClick: (close, bodyEl) => {
                    const raw = bodyEl.querySelector('#ai-context-input').value || '';
                    const ctx = detectContext(raw);
                    if (!ctx) {
                        toast('未识别编码，请检查 SN / 工单号 / 设备编码 / 不良单号', 'warn', 4500);
                        return;
                    }
                    setContext(ctx);
                    close();
                    toast('已带入' + contextLabel(ctx.type) + ' ' + ctx.id, 'ok');
                }
            }
        ],
        onMount: (bodyEl) => {
            const input = bodyEl.querySelector('#ai-context-input');
            bodyEl.querySelectorAll('[data-scan-example]').forEach(btn => {
                btn.onclick = () => {
                    input.value = btn.dataset.scanExample;
                    input.focus();
                };
            });
            setTimeout(() => input.focus(), 60);
            input.onkeydown = ev => {
                if (ev.key === 'Enter') {
                    ev.preventDefault();
                    document.querySelector('#modal-foot .btn-primary') && document.querySelector('#modal-foot .btn-primary').click();
                }
            };
        }
    });
}

function runbookDef(id) {
    const list = (cfg && cfg.template && cfg.template.runbooks) || [];
    return list.find(rb => rb.id === id);
}

function updateRunbookFromResponse(d, opts) {
    const defs = (cfg && cfg.template && cfg.template.runbooks) || [];
    const calls = Array.isArray(d && d.toolCalls) ? d.toolCalls : [];
    const okTools = calls.filter(t => t && t.success === true).map(t => t.name).filter(Boolean);
    const pending = (d && Array.isArray(d.pendingConfirms) ? d.pendingConfirms : []).map(c => c && c.capability).filter(Boolean);
    const trigger = defs.find(rb => (rb.trigger || []).some(name => okTools.includes(name)));
    if (trigger) {
        const old = (state.runbook && state.runbook.id === trigger.id) ? state.runbook : null;
        const code = (opts && opts.deviceCode) || (old && old.deviceCode) || '';
        state.runbook = {
            id: trigger.id,
            deviceCode: code,
            tools: Array.from(new Set([...(old && old.tools || []), ...okTools])),
            pending: Array.from(new Set(pending)),
            executed: (old && Array.isArray(old.executed)) ? old.executed : [],
            triggerHits: (old ? (old.triggerHits || 1) : 0) + 1,
            reviewed: !!old
        };
        return;
    }
    if (!state.runbook) {
        return;
    }
    state.runbook.tools = Array.from(new Set([...(state.runbook.tools || []), ...okTools]));
    if (pending.length) {
        state.runbook.pending = Array.from(new Set([...(state.runbook.pending || []), ...pending]));
    }
}

function runbookStepStatus(step) {
    const rb = state.runbook;
    if (!rb) {
        return 'todo';
    }
    const tools = rb.tools || [];
    const pending = rb.pending || [];
    const executed = rb.executed || [];
    if (Array.isArray(step.tools) && step.tools.length) {
        return step.tools.some(t => tools.includes(t)) ? 'done' : 'todo';
    }
    if (step.action === 'review') {
        return rb.reviewed ? 'done' : 'todo';
    }
    if (step.action) {
        if (executed.includes(step.action)) {
            return 'done';
        }
        const cap = (cfg.tools || []).find(t => t.name === step.action);
        const needsConfirm = !!cap && (cap.level === 'L2' || cap.confirm === true || /写操作|二次确认/.test(cap.description || ''));
        if (needsConfirm) {
            return (pending.includes(step.action) || tools.includes(step.action)) ? 'waiting' : 'todo';
        }
        return tools.includes(step.action) ? 'done' : 'todo';
    }
    return 'todo';
}

function runbookHtml() {
    const rb = state.runbook;
    if (!rb) {
        return '';
    }
    const def = runbookDef(rb.id);
    if (!def) {
        return '';
    }
    const steps = def.steps || [];
    const statuses = steps.map(st => runbookStepStatus(st));
    const allDone = statuses.length > 0 && statuses.every(s => s === 'done');
    const waiting = statuses.includes('waiting');
    const nextIdx = statuses.findIndex((s, i) => s === 'todo' && steps[i] && steps[i].action);
    const next = nextIdx >= 0 ? steps[nextIdx] : null;
    let hint = '';
    let actionHtml = '';
    if (allDone) {
        hint = '剧本已完成';
    } else if (waiting) {
        hint = '等待人工二次确认，确认后自动更新进度';
    } else if (next) {
        hint = '下一步：' + (next.title || '');
        const code = rb.deviceCode || '';
        const question = String(next.make_question || '').replace(/\{deviceCode\}/g, code);
        if (question && (!question.includes('{deviceCode}') && (code || !/设备\s*\S*\s*的/.test(question)))) {
            const cap = (cfg.tools || []).find(t => t.name === next.action);
            const label = next.action === 'review' ? '复评' : (cap ? '执行：' + cap.label : '执行下一步');
            actionHtml = '<button type="button" class="btn btn-sm btn-primary ai-rb-next" data-runbook-q="' + esc(question) + '">' + esc(label) + '</button>';
        } else {
            hint = '下一步：请先指定设备编号';
        }
    } else {
        hint = '等待下一步';
    }
    const stepHtml = steps.map((st, i) => {
        const status = statuses[i];
        const mark = status === 'done' ? '✓' : (status === 'waiting' ? '…' : String(i + 1));
        return '<span class="ai-rb-step is-' + status + (i === nextIdx ? ' is-next' : '') + '" title="' + esc(st.desc || st.description || '') + '"><i>' + mark + '</i>' + esc(st.title || '') + '</span>';
    }).join('');
    return '<div class="ai-runbook" data-runbook="' + esc(rb.id) + '">'
        + '<div class="ai-runbook-head"><div class="ai-runbook-title"><span>异常处置剧本</span><b>' + esc(def.title || '') + (rb.deviceCode ? ' · ' + esc(rb.deviceCode) : '') + '</b></div>'
        + '<button type="button" class="ai-runbook-close" data-runbook-close>结束</button></div>'
        + '<div class="ai-runbook-steps">' + stepHtml + '</div>'
        + '<div class="ai-runbook-foot"><span class="ai-runbook-hint">' + esc(hint) + '</span>' + actionHtml + '</div>'
        + '</div>';
}

function renderRunbook() {
    const html = runbookHtml();
    [rootEl && rootEl.querySelector('#ai-runbook-slot'), floatPanelEl && floatPanelEl.querySelector('#ai-float-runbook-slot')].forEach(el => {
        if (!el) {
            return;
        }
        el.innerHTML = html;
        el.classList.toggle('hidden', !html);
    });
}

function bindRunbookSlot(el) {
    if (!el) {
        return;
    }
    el.onclick = ev => {
        const q = ev.target.closest('[data-runbook-q]');
        if (q) {
            send(q.dataset.runbookQ);
            return;
        }
        if (ev.target.closest('[data-runbook-close]')) {
            state.runbook = null;
            saveState();
            renderRunbook();
        }
    };
}

function evidenceHtml(m) {
    const ev = Array.isArray(m.evidence) ? m.evidence : [];
    if (!ev.length) {
        return '';
    }
    const first = ev[0] || {};
    const fresh = first.freshness || '';
    const asOf = (ev.find(x => x && x.asOf) || {}).asOf || '';
    const suffix = (fresh && !String(fresh).startsWith('截至')) ? '（' + fresh + '）' : '';
    const head = asOf ? '证据链 · 数据截至 ' + asOf + suffix + ' · ' + ev.length + ' 项能力'
        : '证据链 · ' + (fresh || '实时查询') + ' · ' + ev.length + ' 项能力';
    const rows = ev.map(e => {
        if (!e) {
            return '';
        }
        const tags = [];
        if (e.scope) {
            tags.push('范围 ' + e.scope);
        }
        if (e.asOf) {
            tags.push('asOf ' + e.asOf);
        }
        if (e.dataLagDays) {
            tags.push('滞后 ' + e.dataLagDays + ' 天');
        }
        return '<div class="ai-evidence-row">'
            + '<div class="ai-evidence-top"><b>' + esc(e.label || e.tool || '') + '</b><span class="ai-evidence-fresh">' + esc(e.freshness || '') + '</span></div>'
            + '<div class="ai-evidence-sum">' + esc(e.summary || '') + '</div>'
            + (tags.length ? '<div class="ai-evidence-meta">' + esc(tags.join(' · ')) + '</div>' : '')
            + (e.note ? '<div class="ai-evidence-note">' + esc(e.note) + '</div>' : '')
            + '</div>';
    }).join('');
    return '<details class="ai-evidence"><summary>' + esc(head) + '</summary><div class="ai-evidence-body">' + rows + '</div></details>';
}

function fillModels() {
    const providers = cfg.providers || [];
    const providerModels = p => (p.models || '').split(',').map(s => s.trim()).filter(Boolean);
    let valid = providers.some(p =>
        p.providerCode === state.providerCode && providerModels(p).indexOf(state.model) >= 0);
    if (!valid) {
        const def = providers.find(p => p.providerCode === cfg.defaultProvider) || providers[0];
        if (def) {
            state.providerCode = def.providerCode;
            state.model = providerModels(def)[0] || '';
        }
    }
    const groups = providers.map(p => {
        const models = providerModels(p);
        const flag = p.freeFlag === 1 ? '免费额度 · ' : '';
        const keyHint = (p.needKey === 1 && !p.keyConfigured) ? '（未配置密钥）' : '';
        const options = models.map(m => {
            const value = p.providerCode + '|' + m;
            const selected = (state.providerCode === p.providerCode && state.model === m) ? 'selected' : '';
            const label = p.localFlag === 1 ? '本地知识问答（内置，无需联网）' : m;
            return `<option value="${esc(value)}" ${selected}>${esc(label)}${p.freeFlag === 1 && p.localFlag !== 1 ? ' · 免费额度' : ''}</option>`;
        }).join('');
        return `<optgroup label="${esc(flag + p.providerName + keyHint)}">${options}</optgroup>`;
    }).join('');
    const current = state.providerCode + '|' + state.model;
    [modelSel, floatModelSel].forEach(sel => {
        if (!sel) {
            return;
        }
        sel.innerHTML = groups || '<option value="">无可用模型</option>';
        if (Array.from(sel.options).some(o => o.value === current)) {
            sel.value = current;
        }
    });
    updateSubTitle();
    updateFloatSubTitle();
}

function updateFloatSubTitle() {
    const el = floatPanelEl && floatPanelEl.querySelector('#ai-float-role');
    if (!el) {
        return;
    }
    const user = getUser() || {};
    const role = (cfg && cfg.roleName) || user.roleCode || '';
    const count = (cfg && cfg.tools) ? cfg.tools.length : 18;
    el.textContent = role + ' · 可见 ' + count + ' 项能力 · 写操作需确认';
}

function updateSubTitle() {
    const p = (cfg.providers || []).find(x => x.providerCode === state.providerCode);
    const el = rootEl && rootEl.querySelector('#ai-sub');
    if (!p || !el) {
        return;
    }
    if (p.localFlag === 1) {
        el.textContent = '本地知识问答 · 离线可用 · 内置 ' + (cfg.knowledgeCount || 16) + ' 条知识';
    } else if (p.needKey === 1 && !p.keyConfigured) {
        el.textContent = p.vendor + ' · 未配置密钥，点「模型设置」配置';
    } else {
        el.textContent = p.vendor + ' · 可查询系统真实数据' + (p.freeFlag === 1 ? ' · 有免费额度' : '');
    }
}

function renderRolebar() {
    const user = getUser() || {};
    const el = rootEl.querySelector('#ai-rolebar');
    if (!el) {
        return;
    }
    const roleName = (cfg && cfg.roleName) || user.roleCode || '';
    const count = (cfg && cfg.tools) ? cfg.tools.length : 18;
    el.innerHTML = '<span class="ai-role-tag">' + esc(user.realName || user.username || '') + ' · ' + esc(roleName) + '</span>'
        + '<span class="ai-role-tip">可见 ' + count + ' 项能力 · 写操作需二次确认</span>';
}

function renderSideCaps() {
    const el = rootEl.querySelector('#ai-write-list');
    if (!el) {
        return;
    }
    const writes = [
        ['生成点检任务', '按设备 / 周期生成今日任务'],
        ['关闭告警', '记录处理人'],
        ['设备报修', '开故障单，设备转故障态'],
        ['不良处置', '返修 / 报废 / 让步']
    ];
    el.innerHTML = writes.map((w, i) =>
        `<div class="ai-write-row"><span class="ai-write-no">0${i + 1}</span><div><b>${w[0]}</b><small>${w[1]}</small></div><em>L2</em></div>`).join('');
    const tplEl = rootEl.querySelector('#ai-template-line');
    if (tplEl && cfg && cfg.template) {
        const t = cfg.template || {};
        const meta = t.meta || t;
        const rbs = Array.isArray(t.runbooks) ? t.runbooks : [];
        tplEl.innerHTML = '<span class="ai-tpl-dot"></span>行业模板 · ' + esc(meta.shortName || meta.name || meta.code || '') + ' · ' + esc(meta.version || '') + ' · ' + esc(t.capabilityCount || (cfg.tools || []).length) + ' 项能力 · ' + rbs.length + ' 套剧本';
    }
}

function renderMessages() {
    const html = state.messages.length ? state.messages.map(messageHtml).join('') : welcomeHtml();
    [bodyEl, floatBodyEl].forEach(el => {
        if (!el || (el === bodyEl && !el.isConnected)) {
            return;
        }
        el.innerHTML = html;
        el.scrollTop = el.scrollHeight;
    });
}

function welcomeHtml() {
    return `
    <div class="ai-empty">
        <div class="ai-empty-kicker">LINE MES · CONTROLLED COPILOT</div>
        <h2>今天先看什么？</h2>
        <p>可以查产量、工单、追溯、品质、设备与 SPC；也可以生成点检任务、关闭告警、报修或处置不良。每个回答都会标注调用的能力与耗时。</p>
        <div class="ai-example-grid">
            ${EXAMPLES.map((x, i) => `
                <button class="ai-example ${x.tone}" data-q="${esc(x.q)}">
                    <span class="ai-example-index">0${i + 1}</span>
                    <b>${esc(x.title)}</b>
                    <small>${esc(x.desc)}</small>
                    <em>试着问 →</em>
                </button>`).join('')}
        </div>
        <div class="ai-empty-note">当前角色：${esc((getUser() || {}).realName || (getUser() || {}).username || '')} · ${esc((cfg && cfg.roleName) || '')}。回答只使用该角色可用能力，越权请求会被拒绝。</div>
    </div>`;
}

function messageHtml(m) {
    if (m.role === 'user') {
        return `<div class="ai-msg ai-msg-user"><div class="ai-bubble">${esc(m.content)}</div></div>`;
    }
    const tools = (m.toolCalls || []).map(t =>
        `<span class="ai-tool" title="${esc(t.summary || '')}">${esc(t.label || t.name)}`
        + `${t.costMs ? ' · ' + t.costMs + 'ms' : ''}</span>`).join('');
    const meta = [];
    if (m.model) {
        meta.push(m.offline ? '本地知识库' : m.model);
    }
    if (m.roleCode) {
        meta.push(m.roleName || m.roleCode);
    }
    if (m.elapsedMs) {
        meta.push(m.elapsedMs + 'ms');
    }
    const stages = (m.stages || []).map(s =>
        `<span class="ai-stage-chip" title="${esc(s.detail || '')}">${esc(s.name)}${s.costMs ? ' ' + s.costMs + 'ms' : ''}</span>`).join('');
    const grounded = (m.grounded === false)
        ? `<div class="ai-ground">有 ${(m.ungrounded || []).length} 个数字未能在查询结果中核对：${esc((m.ungrounded || []).join('、'))}</div>`
        : (m.grounded === true ? '<div class="ai-ground ok">数字已与本次查询结果核对</div>' : '');
    const confirms = (m.pendingConfirms || []).map(c => `
        <div class="ai-confirm" data-token="${esc(c.token)}" data-capability="${esc(c.capability || '')}">
            <div class="ai-confirm-head">${esc(c.levelText || c.level)} · 需要你确认</div>
            <div class="ai-confirm-title">${esc(c.label)}</div>
            <div class="ai-confirm-body">${esc(c.summary || '')}</div>
            <div class="ai-confirm-foot">
                <span class="ai-confirm-ttl">${c.expiresIn ? c.expiresIn + ' 秒内有效' : ''} · 一次性</span>
                <button class="btn btn-sm btn-primary" data-confirm="${esc(c.token)}">确认执行</button>
                <button class="btn btn-sm btn-ghost" data-cancel="${esc(c.token)}">取消</button>
            </div>
        </div>`).join('');
    const visuals = (m.visuals || []).map(visualHtml).filter(Boolean);
    return `<div class="ai-msg ai-msg-bot${visuals.length ? ' ai-msg-rich' : ''}">
        <div class="ai-avatar">AI</div>
        <div class="ai-msg-main">
            ${stages ? `<div class="ai-stages">${stages}</div>` : ''}
            ${tools ? `<div class="ai-tools">${tools}</div>` : ''}
            ${visuals.length ? `<div class="ai-visuals">${visuals.join('')}</div>` : ''}
            <div class="ai-bubble ${m.error ? 'ai-error' : ''}">${md(m.content)}</div>
            ${evidenceHtml(m)}
            ${confirms}
            ${grounded}
            ${meta.length ? `<div class="ai-meta">${esc(meta.join(' · '))}</div>` : ''}
        </div>
    </div>`;
}

function safeTone(t) {
    return ['green', 'red', 'amber', 'blue', 'violet', 'gray'].includes(String(t || '')) ? String(t) : 'blue';
}

/** 把后端返回的可视化描述渲染成指标卡、图表、进度条、表格或履历。 */
function visualHtml(v) {
    if (!v || !v.type) {
        return '';
    }
    const type = String(v.type);
    const wide = v.span === 'full' || ['kpi', 'bar', 'line', 'pareto', 'table', 'trace', 'risk', 'spc'].includes(type);
    let body = '';
    if (type === 'kpi') {
        const items = v.items || [];
        if (!items.length) {
            return '';
        }
        body = '<div class="ai-kpi-grid">' + items.map(it => `
            <div class="ai-kpi-card tone-${safeTone(it.tone)}">
                <div class="ai-kpi-label">${esc(it.label || '')}</div>
                <div class="ai-kpi-value">${esc(it.value === undefined || it.value === null ? '—' : it.value)}${it.unit ? '<span>' + esc(it.unit) + '</span>' : ''}</div>
                <div class="ai-kpi-hint">${esc(it.hint || '')}</div>
            </div>`).join('') + '</div>';
    } else if (type === 'donut') {
        if (!(v.items || []).length) {
            return '';
        }
        body = donut({ items: v.items, size: 150, thickness: 22, centerLabel: v.centerLabel, centerValue: v.centerValue });
    } else if (type === 'progress') {
        const items = v.items || [];
        if (!items.length) {
            return '';
        }
        body = items.map(it => {
            const pct = Math.max(0, Math.min(100, Number(it.value) || 0));
            return `<div class="ai-prow">
                <div class="ai-prow-head"><b>${esc(it.label || '')}</b><span>${esc(it.display || '')}</span></div>
                <div class="ai-pbar tone-${safeTone(it.tone)}"><i style="width:${pct}%"></i></div>
                ${it.sub ? `<div class="ai-psub">${esc(it.sub)}</div>` : ''}
            </div>`;
        }).join('');
    } else if (type === 'table') {
        const cols = v.columns || [];
        const rows = v.rows || [];
        if (!cols.length || !rows.length) {
            return '';
        }
        body = '<div class="ai-table-wrap"><table class="ai-table"><thead><tr>'
            + cols.map(c => '<th>' + esc(c) + '</th>').join('')
            + '</tr></thead><tbody>'
            + rows.map(r => '<tr>' + (r || []).map(cellHtml).join('') + '</tr>').join('')
            + '</tbody></table></div>';
    } else if (type === 'line') {
        body = lineChart({ labels: v.labels || [], series: v.series || [], unit: v.unit || '', height: v.height || 210 });
    } else if (type === 'bar') {
        body = barChart({ labels: v.labels || [], values: v.values || [], unit: v.unit || '', colors: v.colors, horizontal: !!v.horizontal, height: v.height });
    } else if (type === 'pareto') {
        body = paretoChart({ items: v.items || [], unit: v.unit || '件' });
    } else if (type === 'spc') {
        body = controlChart(v.chart || {});
    } else if (type === 'trace') {
        body = traceVisual(v);
    } else if (type === 'risk') {
        body = riskVisual(v);
    }
    if (!body) {
        return '';
    }
    const sub = v.subtitle ? `<span class="ai-vsub">${esc(v.subtitle)}</span>` : '';
    const tag = v.asOf ? `<span class="ai-vtag">截至 ${esc(v.asOf)}</span>` : '';
    return `<section class="ai-visual ai-v-${esc(type)}${wide ? ' is-wide' : ''}">
        <div class="ai-vhead"><div class="ai-vtitle">${esc(v.title || '')}${sub}</div>${tag}</div>
        <div class="ai-vbody">${body}</div>
    </section>`;
}

function cellHtml(c) {
    if (c === null || c === undefined) {
        return '<td>—</td>';
    }
    if (typeof c !== 'object') {
        return '<td>' + esc(String(c)) + '</td>';
    }
    let h = '';
    const main = esc(c.text === undefined || c.text === null ? '—' : c.text);
    if (c.bar !== undefined) {
        const pct = Math.max(0, Math.min(100, Number(c.bar) || 0));
        h += '<div class="ai-cell-bar tone-' + safeTone(c.tone) + '"><i style="width:' + pct + '%"></i></div>';
        h += '<span class="ai-cell-text">' + main + '</span>';
    } else if (c.tone) {
        h += '<span class="ai-pill tone-' + safeTone(c.tone) + '">' + main + '</span>';
    } else {
        h += '<span class="ai-cell-text">' + main + '</span>';
    }
    if (c.sub) {
        h += '<span class="ai-cell-sub">' + esc(c.sub) + '</span>';
    }
    return '<td>' + h + '</td>';
}

function traceVisual(v) {
    const statusMap = { FINISHED: '已完工', WAITING: '在制', DEFECT: '不良待处理', REPAIR: '返修中', SCRAP: '已报废' };
    const status = statusMap[v.status] || v.status || '';
    const statusTone = v.status === 'FINISHED' ? 'green' : (v.status === 'DEFECT' || v.status === 'SCRAP' ? 'red' : 'blue');
    const steps = (v.steps || []).map(s => `
        <span class="ai-step${s.result === 'FAIL' ? ' fail' : ''}" title="${esc((s.operator || '') + ' · ' + (s.device || ''))}">
            <i>${esc(s.seq ?? '')}</i>${esc(s.name || '')}${s.result === 'FAIL' ? ' <b>FAIL</b>' : ''}
        </span>`).join('');
    const mats = v.materials || [];
    const shown = mats.slice(0, 8).map(m => `<span class="ai-chip-soft" title="批次 ${esc(m.batch || '')}">${esc(m.name || '')}</span>`).join('');
    const more = mats.length > 8 ? `<span class="ai-chip-more">+${mats.length - 8}</span>` : '';
    const defects = (v.defects || []).length
        ? `<span class="ai-pill tone-red">${v.defects.length} 条不良</span>`
        : '<span class="ai-pill tone-green">无不良</span>';
    return `<div class="ai-trace-top">
            <span class="ai-pill tone-${statusTone}">${esc(status)}</span>
            <span class="ai-trace-conclusion">${esc(v.conclusion || '')}</span>
            ${defects}
        </div>
        ${steps ? `<div class="ai-steps">${steps}</div>` : ''}
        ${mats.length ? `<div class="ai-material-line"><span class="ai-mini-label">物料批次</span>${shown}${more}</div>` : ''}`;
}

function riskVisual(v) {
    const rows = v.items || [];
    if (!rows.length) {
        return '';
    }
    const tones = { '高': 'red', '中': 'amber', '低': 'green' };
    const items = rows.map((it, idx) => {
        const score = Math.max(0, Math.min(100, Number(it.score) || 0));
        const lv = String(it.level || '');
        const tone = tones[lv] || 'blue';
        let extra = '';
        if (idx === 0 && (it.factors || []).length) {
            const fs = it.factors;
            const maxContrib = Math.max(...fs.map(f => Number(f.contribution) || 0), 1);
            extra = '<div class="ai-factors">' + fs.map(f => `
                <div class="ai-factor">
                    <span>${esc(f.name || '')}</span>
                    <span class="ai-factor-bar"><i style="width:${Math.round((Number(f.contribution) || 0) * 100 / maxContrib)}%"></i></span>
                    <b>+${esc(f.contribution ?? 0)}</b>
                </div>`).join('') + '</div>'
                + (it.advice ? `<div class="ai-risk-advice">${esc(it.advice)}</div>` : '');
        }
        return `<div class="ai-risk-row${idx === 0 ? ' is-top' : ''}">
            <div class="ai-risk-head">
                <span class="ai-risk-rank">0${idx + 1}</span>
                <span class="ai-risk-name"><b>${esc(it.name || '')}</b><small>${esc(it.code || '')}</small></span>
                <span class="ai-risk-score tone-${tone}">${esc(it.score ?? '—')}</span>
                <span class="ai-pill tone-${tone}">${esc(lv)}风险</span>
            </div>
            <div class="ai-risk-bar"><i style="width:${score}%"></i></div>
            ${extra}
        </div>`;
    }).join('');
    const note = v.dataNote ? `<div class="ai-vnote">${esc(v.dataNote)}</div>` : '';
    return `<div class="ai-risk-list">${items}</div>${note}`;
}

/** 轻量 Markdown 渲染：标题、加粗、行内代码、列表、引用、表格、段落 */
function md(text) {
    if (!text) {
        return '';
    }
    const lines = String(text).split('\n');
    const out = [];
    let inList = false;
    let tableRows = [];
    const closeList = () => {
        if (inList) {
            out.push('</ul>');
            inList = false;
        }
    };
    const flushTable = () => {
        if (!tableRows.length) {
            return;
        }
        const rows = tableRows.filter(r => !r.every(c => /^:?-{2,}:?$/.test(c)));
        tableRows = [];
        if (!rows.length) {
            return;
        }
        const head = rows[0];
        const rest = rows.slice(1);
        out.push('<div class="ai-table-wrap"><table class="ai-table"><thead><tr>'
            + head.map(c => '<th>' + c + '</th>').join('') + '</tr></thead><tbody>'
            + rest.map(r => '<tr>' + head.map((_, i) => '<td>' + (r[i] || '') + '</td>').join('') + '</tr>').join('')
            + '</tbody></table></div>');
    };
    for (const raw of lines) {
        const line = raw.trim();
        if (line.startsWith('|') && line.endsWith('|') && line.length > 1) {
            closeList();
            const cells = line.slice(1, -1).split('|').map(c => inline(esc(c.trim())));
            tableRows.push(cells);
            continue;
        }
        flushTable();
        const item = raw.match(/^\s*[-•]\s+(.*)$/);
        if (item) {
            if (!inList) {
                out.push('<ul>');
                inList = true;
            }
            out.push('<li>' + inline(esc(item[1])) + '</li>');
            continue;
        }
        closeList();
        if (line === '') {
            out.push('<div class="ai-gap"></div>');
        } else if (/^#{1,4}\s+/.test(raw)) {
            out.push('<div class="ai-h">' + inline(esc(raw.replace(/^#{1,4}\s+/, ''))) + '</div>');
        } else if (raw.startsWith('>')) {
            out.push('<div class="ai-note">' + inline(esc(raw.replace(/^>\s?/, ''))) + '</div>');
        } else {
            out.push('<div>' + inline(esc(raw)) + '</div>');
        }
    }
    flushTable();
    closeList();
    return out.join('');
}

function inline(text) {
    return text
        .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
        .replace(/`([^`]+)`/g, '<code>$1</code>');
}

async function send(text) {
    const content = (text || '').trim();
    const pageActive = bodyEl && bodyEl.isConnected;
    if (!content || (!pageActive && !isFloatVisible())) {
        return;
    }
    if (state.busy) {
        toast('助手正在回答，请稍候', 'warn');
        return;
    }
    state.messages.push({ role: 'user', content });
    renderMessages();
    state.busy = true;
    appendTyping();

    const providerCode = state.providerCode;
    const model = state.model;
    try {
        const res = await post('/api/ai/chat', {
            providerCode,
            model,
            pageKey: currentPageKey(),
            useTools: true,
            injectContext: true,
            contextType: state.context ? state.context.type : null,
            contextId: state.context ? state.context.id : null,
            messages: state.messages.map(m => ({ role: m.role, content: m.content }))
        });
        const d = res.data;
        const riskCard = (d.visuals || []).find(v => v.type === 'risk' && Array.isArray(v.items) && v.items.length);
        const runbookDevice = state.context && state.context.type === 'device' ? state.context.id : ((riskCard && riskCard.items[0] && riskCard.items[0].code) || '');
        state.messages.push({
            role: 'assistant',
            content: d.reply,
            toolCalls: d.toolCalls,
            model: d.model,
            elapsedMs: d.elapsedMs,
            offline: d.offline,
            stages: d.stages,
            grounded: d.grounded,
            ungrounded: d.ungrounded,
            pendingConfirms: d.pendingConfirms,
            visuals: d.visuals || [],
            evidence: d.evidence || [],
            roleCode: d.roleCode,
            roleName: d.roleName
        });
        updateRunbookFromResponse(d, { deviceCode: runbookDevice });
    } catch (e) {
        state.messages.push({
            role: 'assistant',
            error: true,
            content: '调用失败：' + (e.msg || e.message || '')
        });
    } finally {
        state.busy = false;
        removeTyping();
        saveState();
        renderMessages();
        renderRunbook();
        renderAudit();
    }
}

function appendTyping() {
    const html = '<div class="ai-msg ai-msg-bot ai-typing-msg"><div class="ai-avatar">AI</div>'
        + '<div class="ai-bubble ai-typing"><span></span><span></span><span></span></div></div>';
    if (bodyEl && bodyEl.isConnected) {
        bodyEl.insertAdjacentHTML('beforeend', html);
        bodyEl.scrollTop = bodyEl.scrollHeight;
    }
    if (isFloatVisible()) {
        floatBodyEl.insertAdjacentHTML('beforeend', html);
        floatBodyEl.scrollTop = floatBodyEl.scrollHeight;
    }
}

function removeTyping() {
    document.querySelectorAll('.ai-typing-msg').forEach(el => el.remove());
}

function currentPageKey() {
    return (location.hash || '#/dashboard').replace(/^#\/?/, '').split('?')[0] || 'dashboard';
}

async function testConnection() {
    if (!state.providerCode) {
        return;
    }
    toast('正在测试连接…', 'warn');
    try {
        const res = await post('/api/ai/test?providerCode=' + encodeURIComponent(state.providerCode));
        const d = res.data;
        if (d.ok) {
            toast(d.message, 'ok', 5000);
        } else {
            openModal({
                title: '连接测试未通过',
                body: `<div class="notice notice-err">${esc(d.message)}</div>
                    <div style="font-size:13px;color:#5b6b80;line-height:1.8">
                    常见原因：未配置 API Key；网络不可用；接口地址或模型名填错。<br>
                    可以先用「本地知识问答」，它不需要联网和密钥。</div>`,
                actions: [{ text: '知道了', cls: 'btn btn-primary' }]
            });
        }
    } catch (e) {
        showError(e);
    }
}

async function openSettings() {
    const user = getUser() || {};
    if (user.roleCode !== 'ADMIN') {
        openModal({
            title: 'AI 模型设置',
            body: `<div class="notice notice-info">当前角色的模型配置由管理员统一维护。</div>
                <div style="font-size:14px;line-height:1.9">
                管理员可在三种入口配置密钥（任选其一）：<br>
                · 智能体「模型设置」直接填写（保存在数据库）；<br>
                · 在 <code>line-mes/config/ai-secrets.properties</code> 写 <code>dashscope.api-key=xxx</code>；<br>
                · 设置环境变量，如 <code>DEEPSEEK_API_KEY=xxx</code>。<br>
                未配置密钥时，助手自动使用「本地知识问答」，离线也能用。</div>`,
            actions: [{ text: '关闭', cls: 'btn btn-primary' }]
        });
        return;
    }
    let providers = [];
    try {
        providers = (await get('/api/ai/providers')).data || [];
    } catch (e) {
        showError(e);
        return;
    }
    const cards = providers.map(p => `
        <div class="ai-set-card" data-id="${p.id}" data-code="${esc(p.providerCode)}">
            <div class="ai-set-head">
                <strong>${esc(p.providerName)}</strong>
                <span class="tag ${p.freeFlag === 1 ? 'tag-green' : 'tag-gray'}">${p.freeFlag === 1 ? '有免费额度' : '按量付费'}</span>
                <span class="tag ${p.keyConfigured ? 'tag-green' : 'tag-amber'}">
                    ${p.localFlag === 1 ? '无需密钥' : (p.keyConfigured ? '密钥已配置' + (p.keyHint ? ' ' + p.keyHint : '') : '未配置密钥')}</span>
            </div>
            <div class="ai-set-grid">
                <label>接口地址</label><input data-f="baseUrl" value="${esc(p.baseUrl)}">
                <label>模型列表（逗号分隔）</label><input data-f="models" value="${esc(p.models || '')}">
                <label>默认模型</label><input data-f="defaultModel" value="${esc(p.defaultModel || '')}">
                <label>API Key</label><input data-f="apiKey" type="password" placeholder="${p.localFlag === 1 ? '本地知识库无需密钥' : '粘贴密钥后点击保存'}">
            </div>
            <div class="ai-set-foot">
                <label class="ai-set-enable"><input type="checkbox" data-f="enabled" ${p.enabled === 1 ? 'checked' : ''}> 启用</label>
                <label class="ai-set-enable" title="Ollama、自建模型服务等不需要密钥的服务请勾选">
                    <input type="checkbox" data-f="needKey" ${p.needKey === 1 ? 'checked' : ''}> 需要密钥</label>
                <span class="ai-set-remark">${esc(p.remark || '')}</span>
                <div class="spacer"></div>
                <button class="btn btn-sm ai-set-save">保存</button>
                <button class="btn btn-sm ai-set-test">测试</button>
                <button class="btn btn-sm btn-ghost ai-set-clear">清除密钥</button>
            </div>
        </div>`).join('');

    const modal = openModal({
        title: 'AI 模型设置（管理员）',
        wide: true,
        body: `<div class="notice notice-info">
                密钥优先从数据库读取；也可以改用密钥文件 <code>line-mes/config/ai-secrets.properties</code>
                或环境变量（更安全，不会被提交到代码仓库）。<br>
                所有 OpenAI 兼容服务都可接入：填对「接口地址 + 模型名 + 密钥」即可。
            </div>${cards}`,
        actions: [{ text: '关闭', cls: 'btn' }]
    });

    modal.bodyEl.querySelectorAll('.ai-set-card').forEach(card => {
        const id = card.dataset.id;
        const val = f => card.querySelector('[data-f="' + f + '"]').value;
        card.querySelector('.ai-set-save').onclick = async () => {
            try {
                await post('/api/ai/providers/' + id, {
                    baseUrl: val('baseUrl'),
                    models: val('models'),
                    defaultModel: val('defaultModel'),
                    apiKey: val('apiKey'),
                    needKey: card.querySelector('[data-f="needKey"]').checked ? 1 : 0,
                    enabled: card.querySelector('[data-f="enabled"]').checked ? 1 : 0
                });
                toast('已保存', 'ok');
                cfg = (await get('/api/ai/config')).data;
                fillModels();
                card.querySelector('[data-f="apiKey"]').value = '';
            } catch (e) {
                showError(e);
            }
        };
        card.querySelector('.ai-set-test').onclick = async () => {
            try {
                const res = await post('/api/ai/test?providerCode=' + encodeURIComponent(card.dataset.code));
                const d = res.data;
                toast(d.message, d.ok ? 'ok' : 'err', 6000);
            } catch (e) {
                showError(e);
            }
        };
        card.querySelector('.ai-set-clear').onclick = async () => {
            try {
                await post('/api/ai/providers/' + id + '/clear-key');
                toast('密钥已清除', 'ok');
                card.querySelector('[data-f="apiKey"]').value = '';
            } catch (e) {
                showError(e);
            }
        };
    });
}

async function confirmAction(token, btn) {
    const card = btn.closest('.ai-confirm');
    btn.disabled = true;
    btn.textContent = '执行中…';
    try {
        const res = await post('/api/ai/confirm', { token });
        const d = res.data;
        if (card) {
            card.classList.add('done');
            const foot = card.querySelector('.ai-confirm-foot');
            if (foot) {
                foot.innerHTML = '<span class="ai-confirm-ttl">' + (d.success ? '已执行' : '执行失败') + '</span>';
            }
        }
        consumeConfirmToken(token);
        if (d.success && d.capability && state.runbook) {
            state.runbook.executed = Array.from(new Set([...(state.runbook.executed || []), d.capability]));
            state.runbook.pending = (state.runbook.pending || []).filter(x => x !== d.capability);
        }
        state.messages.push({ role: 'assistant', content: d.reply, grounded: true, elapsedMs: d.costMs });
        saveState();
        renderMessages();
        renderRunbook();
        toast(d.success ? '已执行' : '执行失败', d.success ? 'ok' : 'err', 5000);
        renderAudit();
    } catch (e) {
        btn.disabled = false;
        btn.textContent = '确认执行';
        showError(e);
    }
}

async function openCapabilities() {
    let data;
    try {
        data = (await get('/api/ai/capabilities')).data;
    } catch (e) {
        showError(e);
        return;
    }
    const items = data.items || [];
    const rows = items.map(c => {
        const on = c.allowed;
        return '<tr class="' + (on ? '' : 'ai-cap-off') + '">'
            + '<td><span class="tag ' + (c.level === 'L1' ? 'tag-gray' : 'tag-amber') + '">' + esc(c.levelText || c.level) + '</span></td>'
            + '<td>' + esc(c.label) + '<div class="ai-cap-code">' + esc(c.code) + '</div></td>'
            + '<td>' + esc(c.hint || '') + '</td>'
            + '<td>' + (on ? '可用' : '锁定 · ' + esc(c.rolesText || '无权限')) + '</td>'
            + '</tr>';
    }).join('');
    const modal = openModal({
        title: '智能体能力与权限',
        wide: true,
        body: '<div class="notice notice-info">当前角色：<strong>' + esc(data.roleName)
            + '</strong>。权限由服务端按角色推导，模型只能看到并使用下面标记为可用的能力；'
            + 'L2 操作必须由你点「确认执行」才会真正写库，并记录审计。</div>'
            + '<table class="table ai-cap-table"><thead><tr><th>等级</th><th>能力</th><th>说明</th><th>状态</th></tr></thead>'
            + '<tbody>' + rows + '</tbody></table>',
        actions: [{ text: '关闭', cls: 'btn' }]
    });
    if ((getUser() || {}).roleCode === 'ADMIN') {
        const auditBox = document.createElement('div');
        auditBox.className = 'ai-audit-box';
        auditBox.innerHTML = '<div class="ai-audit-title">最近调用审计</div><div class="ai-audit-body">加载中…</div>';
        modal.bodyEl.appendChild(auditBox);
        try {
            const a = (await get('/api/ai/audit?limit=20')).data;
            const stats = a.stats || {};
            const list = (a.items || []).map(x => {
                const badge = auditBadge(x);
                return '<div class="ai-audit-row"><span class="ai-audit-time">' + esc((x.createTime || '').replace('T', ' ').slice(5, 19)) + '</span>'
                    + '<span class="ai-audit-who">' + esc(x.realName || x.username || '') + '</span>'
                    + '<span class="ai-audit-cap">' + esc(x.capabilityLabel || x.capability || '') + '</span>'
                    + '<span class="tag ' + badge.cls + '">' + badge.text + '</span>'
                    + '<span class="ai-audit-q">' + esc((x.question || '').slice(0, 18)) + '</span></div>';
            }).join('');
            auditBox.querySelector('.ai-audit-body').innerHTML =
                '<div class="ai-audit-stat">共 ' + (stats.total || 0) + ' 次 · 拒绝 ' + (stats.denied || 0)
                + ' 次 · 确认执行 ' + (stats.confirmed || 0) + ' 次</div>' + (list || '<div class="ai-audit-row">暂无记录</div>');
        } catch (e) {
            auditBox.querySelector('.ai-audit-body').textContent = '审计加载失败：' + (e.msg || e.message || '');
        }
    }
}

function auditBadge(x) {
    if (!x.allowed) {
        return { cls: 'tag-gray', text: '拒绝' };
    }
    if (x.success) {
        return { cls: 'tag-green', text: '成功' };
    }
    if (x.confirmRequired && !x.confirmed) {
        return { cls: 'tag-blue', text: '待确认' };
    }
    return { cls: 'tag-amber', text: '失败' };
}

async function renderAudit() {
    const card = rootEl && rootEl.querySelector('#ai-audit-card');
    const mini = rootEl && rootEl.querySelector('#ai-audit-mini');
    if (!card || !mini) {
        return;
    }
    const user = getUser() || {};
    if (user.roleCode !== 'ADMIN') {
        card.classList.add('hidden');
        return;
    }
    try {
        const a = (await get('/api/ai/audit?limit=6')).data;
        const stats = a.stats || {};
        const rows = (a.items || []).map(x => {
            const badge = auditBadge(x);
            return `<div class="ai-audit-mini-row">
                <span class="tag ${badge.cls}">${badge.text}</span>
                <div><b>${esc(x.capabilityLabel || x.capability || '')}</b><small>${esc((x.question || '').slice(0, 18))}</small></div>
            </div>`;
        }).join('');
        mini.innerHTML = `<div class="ai-audit-mini-stat"><b>${stats.total || 0}</b> 次调用 · 拒绝 ${stats.denied || 0} · 确认 ${stats.confirmed || 0}</div>`
            + (rows || '<div class="ai-audit-mini-empty">暂无调用记录</div>');
    } catch (e) {
        mini.innerHTML = '<div class="ai-audit-mini-empty">审计加载失败</div>';
    }
}

/* ---------------- 全局悬浮智能体：可拖动图标 + 对话框 + 全屏入口 ---------------- */
export function initFloatingAi() {
    if (!fabEl) {
        createFloatingUi();
    }
    syncFloatingVisibility();
}

export function hideFloatingAi() {
    closeFloatingPanel();
    if (fabEl) {
        fabEl.classList.add('hidden');
    }
}

function createFloatingUi() {
    fabEl = document.createElement('button');
    fabEl.type = 'button';
    fabEl.id = 'ai-float-fab';
    fabEl.className = 'ai-float-fab hidden';
    fabEl.setAttribute('aria-label', '打开 AI 助手，可拖动移动');
    fabEl.title = '点击打开 AI 助手 · 按住拖动可移动位置';
    fabEl.innerHTML = '<span class="ai-float-fab-glyph">✦</span><span class="ai-float-fab-text">AI 助手</span><i></i>';
    document.body.appendChild(fabEl);

    floatPanelEl = document.createElement('section');
    floatPanelEl.id = 'ai-float-panel';
    floatPanelEl.className = 'ai-float-panel hidden';
    floatPanelEl.setAttribute('role', 'dialog');
    floatPanelEl.setAttribute('aria-modal', 'false');
    floatPanelEl.setAttribute('aria-label', '产线 AI 助手');
    floatPanelEl.innerHTML = floatHtml();
    document.body.appendChild(floatPanelEl);

    floatBodyEl = floatPanelEl.querySelector('#ai-float-body');
    floatModelSel = floatPanelEl.querySelector('#ai-float-model');
    floatTextEl = floatPanelEl.querySelector('#ai-float-text');
    floatSendEl = floatPanelEl.querySelector('#ai-float-send');
    floatQuickEl = floatPanelEl.querySelector('#ai-float-quick');

    bindQuick(floatQuickEl);
    bindComposer(floatTextEl, floatSendEl);
    bindMessageClicks(floatBodyEl);
    floatModelSel.onchange = () => syncModelFrom(floatModelSel);
    floatPanelEl.querySelector('#ai-float-scan').onclick = openScanContext;
    bindContextStrip(floatPanelEl.querySelector('#ai-float-context'));
    bindRunbookSlot(floatPanelEl.querySelector('#ai-float-runbook-slot'));

    floatPanelEl.querySelector('#ai-float-close').onclick = closeFloatingPanel;
    floatPanelEl.querySelector('#ai-float-expand').onclick = () => {
        closeFloatingPanel();
        if (currentPageKey() === 'ai') {
            return;
        }
        location.hash = '#/ai';
    };

    setupFabDrag();
    restoreFabPos();
    window.addEventListener('resize', () => {
        if (fabEl) {
            const rect = fabEl.getBoundingClientRect();
            const pos = clampFab(rect.left, rect.top);
            applyFabPos(pos.left, pos.top);
        }
        if (isFloatVisible()) {
            positionFloatPanel();
        }
    });
    window.addEventListener('hashchange', syncFloatingVisibility);
    document.addEventListener('keydown', ev => {
        if (ev.key === 'Escape' && isFloatVisible()) {
            closeFloatingPanel();
        }
    });
}

function floatHtml() {
    return `
    <header class="ai-float-head">
        <div class="ai-float-title">
            <div class="ai-orb ai-float-orb">AI</div>
            <div class="ai-float-titles">
                <strong>产线 AI 助手</strong>
                <small id="ai-float-role">正在加载…</small>
            </div>
        </div>
        <div class="ai-float-actions">
            <button type="button" class="ai-float-expand" id="ai-float-expand" title="打开全屏智能体工作台">全屏 ⤢</button>
            <button type="button" class="ai-float-close" id="ai-float-close" title="关闭" aria-label="关闭 AI 助手">✕</button>
        </div>
    </header>
    <div class="ai-float-bar">
        <span class="ai-bar-label">模型</span>
        <select class="ai-model-select" id="ai-float-model" aria-label="选择模型"></select>
        <button type="button" class="ai-float-scan" id="ai-float-scan" title="扫码带入当前对象">扫码带入</button>
    </div>
    <div class="ai-context-strip ai-float-context hidden" id="ai-float-context"></div>
    <div class="ai-runbook-slot ai-float-runbook hidden" id="ai-float-runbook-slot"></div>
    <div class="ai-page-body ai-float-body" id="ai-float-body"></div>
    <div class="ai-quick" id="ai-float-quick"></div>
    <div class="ai-composer ai-float-composer">
        <textarea id="ai-float-text" rows="1" placeholder="问我：今天产量多少？/ 怎么换线校验？"></textarea>
        <button class="btn btn-primary" id="ai-float-send">发送</button>
    </div>
    <div class="ai-float-foot">数字来自本次业务查询；查询、拒绝与确认执行都会写入调用审计。</div>`;
}

function isFloatVisible() {
    return !!floatPanelEl && !floatPanelEl.classList.contains('hidden');
}

function toggleFloatingPanel() {
    if (!floatPanelEl) {
        return;
    }
    if (isFloatVisible()) {
        closeFloatingPanel();
    } else {
        openFloatingPanel();
    }
}

async function openFloatingPanel() {
    if (!floatPanelEl || floatOpening) {
        return;
    }
    floatOpening = true;
    floatPanelEl.classList.remove('hidden');
    if (fabEl) {
        fabEl.classList.add('active');
    }
    positionFloatPanel();
    floatBodyEl.innerHTML = '<div class="ai-loading"><span></span>正在加载智能体…</div>';
    floatTextEl.disabled = true;
    floatSendEl.disabled = true;
    try {
        try {
            await ensureCfg();
        } catch (e) {
            floatBodyEl.innerHTML = '<div class="notice notice-err">智能体配置加载失败：'
                + esc(e.msg || e.message || '') + '</div>';
            return;
        }
        if (!cfg || cfg.enabled === false) {
            floatBodyEl.innerHTML = '<div class="notice notice-info">当前环境未启用 AI 智能体。</div>';
            return;
        }
        loadState();
        fillModels();
        renderContext();
        renderRunbook();
        renderMessages();
        updateFloatSubTitle();
        floatTextEl.disabled = false;
        floatSendEl.disabled = false;
        setTimeout(() => {
            if (isFloatVisible() && !floatTextEl.disabled) {
                floatTextEl.focus();
            }
        }, 80);
    } finally {
        floatOpening = false;
    }
}

function closeFloatingPanel() {
    if (floatPanelEl) {
        floatPanelEl.classList.add('hidden');
    }
    if (fabEl) {
        fabEl.classList.remove('active');
    }
}

function syncFloatingVisibility() {
    if (!fabEl) {
        return;
    }
    const appView = document.getElementById('app-view');
    const inApp = appView && !appView.classList.contains('hidden');
    if (!inApp || currentPageKey() === 'ai') {
        closeFloatingPanel();
        fabEl.classList.add('hidden');
        return;
    }
    fabEl.classList.remove('hidden');
}

function setupFabDrag() {
    fabEl.addEventListener('pointerdown', ev => {
        if (ev.button !== 0) {
            return;
        }
        const rect = fabEl.getBoundingClientRect();
        floatDrag = {
            id: ev.pointerId,
            x: ev.clientX,
            y: ev.clientY,
            left: rect.left,
            top: rect.top,
            moved: false
        };
        suppressFabClick = false;
        try {
            fabEl.setPointerCapture(ev.pointerId);
        } catch (e) {
            // 忽略指针捕获失败
        }
    });
    fabEl.addEventListener('pointermove', ev => {
        if (!floatDrag || ev.pointerId !== floatDrag.id) {
            return;
        }
        const dx = ev.clientX - floatDrag.x;
        const dy = ev.clientY - floatDrag.y;
        if (!floatDrag.moved && Math.hypot(dx, dy) > 5) {
            floatDrag.moved = true;
            fabEl.classList.add('dragging');
        }
        if (!floatDrag.moved) {
            return;
        }
        ev.preventDefault();
        const pos = clampFab(floatDrag.left + dx, floatDrag.top + dy);
        applyFabPos(pos.left, pos.top);
    });
    const endDrag = ev => {
        if (!floatDrag || ev.pointerId !== floatDrag.id) {
            return;
        }
        const moved = floatDrag.moved;
        floatDrag = null;
        fabEl.classList.remove('dragging');
        if (moved) {
            suppressFabClick = true;
            saveFabPos();
            setTimeout(() => {
                suppressFabClick = false;
            }, 0);
        }
    };
    fabEl.addEventListener('pointerup', endDrag);
    fabEl.addEventListener('pointercancel', endDrag);
    fabEl.addEventListener('click', () => {
        if (suppressFabClick) {
            suppressFabClick = false;
            return;
        }
        toggleFloatingPanel();
    });
}

function clampFab(left, top) {
    const size = 62;
    const margin = 8;
    const maxLeft = Math.max(margin, window.innerWidth - size - margin);
    const maxTop = Math.max(margin, window.innerHeight - size - margin);
    return {
        left: Math.min(Math.max(margin, left), maxLeft),
        top: Math.min(Math.max(margin, top), maxTop)
    };
}

function applyFabPos(left, top) {
    fabEl.style.left = Math.round(left) + 'px';
    fabEl.style.top = Math.round(top) + 'px';
    fabEl.style.right = 'auto';
    fabEl.style.bottom = 'auto';
}

function defaultFabPos() {
    return clampFab(window.innerWidth - 62 - 24, window.innerHeight - 62 - 24);
}

function restoreFabPos() {
    let pos = null;
    try {
        const raw = localStorage.getItem(FAB_POS_KEY);
        if (raw) {
            pos = JSON.parse(raw);
        }
    } catch (e) {
        pos = null;
    }
    if (!pos || !Number.isFinite(pos.left) || !Number.isFinite(pos.top)) {
        pos = defaultFabPos();
    } else {
        pos = clampFab(pos.left, pos.top);
    }
    applyFabPos(pos.left, pos.top);
}

function saveFabPos() {
    if (!fabEl) {
        return;
    }
    const rect = fabEl.getBoundingClientRect();
    try {
        localStorage.setItem(FAB_POS_KEY, JSON.stringify({
            left: Math.round(rect.left),
            top: Math.round(rect.top)
        }));
    } catch (e) {
        // 忽略存储失败
    }
}

function positionFloatPanel() {
    if (!floatPanelEl || !fabEl) {
        return;
    }
    const icon = fabEl.getBoundingClientRect();
    const panel = floatPanelEl.getBoundingClientRect();
    const gap = 12;
    const margin = 12;
    const pw = panel.width || 420;
    const ph = panel.height || 600;
    const iconCenter = icon.left + icon.width / 2;
    let left;
    if (iconCenter > window.innerWidth / 2) {
        left = icon.right - pw;
    } else {
        left = icon.left;
    }
    let top;
    if (icon.top - ph - gap >= margin) {
        top = icon.top - ph - gap;
    } else if (icon.bottom + gap + ph <= window.innerHeight - margin) {
        top = icon.bottom + gap;
    } else {
        top = (window.innerHeight - ph) / 2;
    }
    left = Math.max(margin, Math.min(window.innerWidth - pw - margin, left));
    top = Math.max(margin, Math.min(window.innerHeight - ph - margin, top));
    floatPanelEl.style.left = Math.round(left) + 'px';
    floatPanelEl.style.top = Math.round(top) + 'px';
    floatPanelEl.style.right = 'auto';
    floatPanelEl.style.bottom = 'auto';
}
