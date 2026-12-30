import { get, post, setAuth, clearAuth, getUser, getToken } from './api.js';
import { $, $$, toast, showError } from './ui.js';
import * as dashboard from './pages/dashboard.js';
import * as board from './pages/board.js';
import * as workorder from './pages/workorder.js';
import * as wip from './pages/wip.js';
import * as trace from './pages/trace.js';
import * as material from './pages/material.js';
import * as device from './pages/device.js';
import * as qc from './pages/qc.js';
import * as fives from './pages/fives.js';
import * as report from './pages/report.js';
import * as alarm from './pages/alarm.js';
import * as basedata from './pages/basedata.js';
import * as log from './pages/log.js';
import * as ai from './ai.js';

const ALL = ['ADMIN', 'TEAM_LEADER', 'OPERATOR', 'QC', 'EQUIPMENT_ENGINEER'];

const MENUS = [
    { key: 'dashboard', name: '生产驾驶舱', icon: '▥', roles: ALL },
    { key: 'ai', name: 'AI 智能体', icon: '✦', roles: ALL },
    { key: 'board', name: '产线看板', icon: '▤', roles: ALL },
    { key: 'workorder', name: '工单管理', icon: '▦', roles: ['ADMIN', 'TEAM_LEADER', 'OPERATOR'] },
    { key: 'wip', name: '扫码过站', icon: '▣', roles: ['ADMIN', 'TEAM_LEADER', 'OPERATOR', 'QC'] },
    { key: 'trace', name: '全链路追溯', icon: '◎', roles: ALL },
    { key: 'material', name: '物料防错', icon: '▧', roles: ['ADMIN', 'TEAM_LEADER', 'OPERATOR'] },
    { key: 'device', name: '设备管理', icon: '▨', roles: ['ADMIN', 'EQUIPMENT_ENGINEER', 'TEAM_LEADER'] },
    { key: 'qc', name: '品质管理', icon: '◆', roles: ['ADMIN', 'QC', 'TEAM_LEADER'] },
    { key: 'fives', name: '5S 整改', icon: '◈', roles: ALL },
    { key: 'report', name: '统计报表', icon: '▩', roles: ['ADMIN', 'TEAM_LEADER', 'QC', 'EQUIPMENT_ENGINEER'] },
    { key: 'alarm', name: '告警中心', icon: '◉', roles: ALL },
    { key: 'basedata', name: '基础数据', icon: '▥', roles: ['ADMIN'] },
    { key: 'log', name: '操作日志', icon: '≡', roles: ['ADMIN', 'TEAM_LEADER'] }
];

const PAGES = { dashboard, ai, board, workorder, wip, trace, material, device, qc, fives, report, alarm, basedata, log };

export function navigate(key) {
    location.hash = '#/' + key;
}

function currentKey() {
    const key = (location.hash || '#/dashboard').replace(/^#\/?/, '').split('?')[0];
    const user = getUser();
    const menu = MENUS.find(m => m.key === key);
    if (!menu) {
        return 'dashboard';
    }
    if (user && menu.roles.indexOf(user.roleCode) < 0 && user.roleCode !== 'ADMIN') {
        return 'dashboard';
    }
    return key;
}

function renderMenu() {
    const user = getUser() || {};
    const menuEl = $('#menu');
    menuEl.innerHTML = MENUS
        .filter(m => m.roles.indexOf(user.roleCode) >= 0 || user.roleCode === 'ADMIN')
        .map(m => '<div class="menu-item" data-key="' + m.key + '"><span class="mi-icon">' + m.icon
            + '</span><span>' + m.name + '</span></div>')
        .join('');
    $$('.menu-item', menuEl).forEach(el => {
        el.onclick = () => {
            navigate(el.dataset.key);
            $('#sidebar').classList.remove('open');
        };
    });
}

async function renderPage() {
    const key = currentKey();
    const page = PAGES[key];
    board.stopPolling();
    $('#page-title').textContent = page.title || '';
    $$('.menu-item').forEach(el => el.classList.toggle('active', el.dataset.key === key));
    const content = $('#content');
    content.innerHTML = '<div class="empty">加载中 ...</div>';
    try {
        await page.render(content);
    } catch (e) {
        if (e && e.code === 401) {
            logout(true);
            return;
        }
        content.innerHTML = '<div class="notice notice-err">页面加载失败：' + (e.msg || e.message) + '</div>';
    }
}

function showApp() {
    const user = getUser() || {};
    $('#login-view').classList.add('hidden');
    $('#app-view').classList.remove('hidden');
    $('#user-name').textContent = user.realName || user.username;
    $('#user-role').textContent = roleName(user.roleCode);
    renderMenu();
    ai.initFloatingAi();
    renderPage();
    refreshAlarmBadge();
    setInterval(refreshAlarmBadge, 30000);
}

function roleName(code) {
    const map = {
        ADMIN: '系统管理员', TEAM_LEADER: '班组长', OPERATOR: '产线操作员',
        QC: 'QC质检', EQUIPMENT_ENGINEER: '设备工程师'
    };
    return map[code] || code;
}

async function refreshAlarmBadge() {
    try {
        const res = await get('/api/alarm/unread-count');
        const badge = $('#alarm-badge');
        const count = Number(res.data || 0);
        badge.textContent = count > 99 ? '99+' : count;
        badge.classList.toggle('hidden', count === 0);
    } catch (e) {
        // 忽略
    }
}

function logout(silent) {
    board.stopPolling();
    ai.hideFloatingAi();
    clearAuth();
    if (silent) {
        location.reload();
        return;
    }
    location.hash = '';
    $('#app-view').classList.add('hidden');
    $('#login-view').classList.remove('hidden');
    toast('已退出登录');
}

async function doLogin() {
    const username = $('#login-username').value.trim();
    const password = $('#login-password').value.trim();
    const errorEl = $('#login-error');
    errorEl.textContent = '';
    if (!username || !password) {
        errorEl.textContent = '请输入账号和密码';
        return;
    }
    const btn = $('#login-btn');
    btn.disabled = true;
    btn.textContent = '登录中 ...';
    try {
        const res = await post('/api/auth/login', { username, password });
        setAuth(res.data.token, res.data.user);
        showApp();
        toast('欢迎回来，' + (res.data.user.realName || username), 'ok');
    } catch (e) {
        errorEl.textContent = e.msg || e.message || '登录失败';
    } finally {
        btn.disabled = false;
        btn.textContent = '登 录';
    }
}

async function boot() {
    $('#login-btn').onclick = doLogin;
    $('#login-password').onkeydown = ev => {
        if (ev.key === 'Enter') {
            doLogin();
        }
    };
    $$('.demo-chips span').forEach(el => {
        el.onclick = () => {
            $('#login-username').value = el.dataset.user;
            $('#login-password').value = '123456';
        };
    });
    $('#logout-btn').onclick = () => logout(false);
    $('#menu-toggle').onclick = () => $('#sidebar').classList.toggle('open');
    const aiBtn = $('#ai-top-btn');
    if (aiBtn) {
        aiBtn.onclick = () => navigate('ai');
    }
    $('#alarm-bell').onclick = () => {
        navigate('alarm');
        refreshAlarmBadge();
    };
    window.addEventListener('hashchange', renderPage);

    // 免登录入口（车间大屏/平板便捷访问）：/?token=xxx#/board
    const urlToken = new URLSearchParams(location.search).get('token');
    if (urlToken && !getToken()) {
        setAuth(urlToken, null);
        try {
            const res = await get('/api/auth/me');
            setAuth(urlToken, res.data);
        } catch (e) {
            clearAuth();
        }
    }
    if (getToken() && getUser()) {
        showApp();
    } else {
        $('#login-view').classList.remove('hidden');
    }
}

boot();
