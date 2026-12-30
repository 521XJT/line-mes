// 统一接口封装：自动带 token、统一处理业务错误码
const TOKEN_KEY = 'mes_token';
const USER_KEY = 'mes_user';

let token = localStorage.getItem(TOKEN_KEY) || '';
let user = parse(localStorage.getItem(USER_KEY));

/**
 * 页面所在的根路径（如部署在 https://host/mes/ 时为 "/mes"，部署在根路径时为空串）。
 * 接口请求统一带上这个前缀，前端不写死部署位置：
 * 无论部署在根路径、还是被反向代理到任意子路径，同一份前端代码都能直接使用。
 */
const APP_BASE = (function () {
    const path = location.pathname;
    return path.endsWith('/') ? path.replace(/\/$/, '') : path.replace(/\/[^/]*$/, '');
})();

function parse(text) {
    try {
        return text ? JSON.parse(text) : null;
    } catch (e) {
        return null;
    }
}

export function getToken() {
    return token;
}

export function getUser() {
    return user;
}

export function setAuth(newToken, newUser) {
    token = newToken || '';
    user = newUser || null;
    if (token) {
        localStorage.setItem(TOKEN_KEY, token);
    } else {
        localStorage.removeItem(TOKEN_KEY);
    }
    if (user) {
        localStorage.setItem(USER_KEY, JSON.stringify(user));
    } else {
        localStorage.removeItem(USER_KEY);
    }
}

export function clearAuth() {
    setAuth('', null);
}

async function request(method, url, body) {
    const headers = { 'Content-Type': 'application/json' };
    if (token) {
        headers.Authorization = 'Bearer ' + token;
    }
    let res;
    try {
        res = await fetch(APP_BASE + url, {
            method,
            headers,
            body: body === undefined ? undefined : JSON.stringify(body)
        });
    } catch (e) {
        const err = new Error('无法连接服务器，请确认后端已启动');
        err.code = -1;
        throw err;
    }
    let payload = null;
    try {
        payload = await res.json();
    } catch (e) {
        payload = null;
    }
    if (!payload) {
        const err = new Error('服务器返回异常（HTTP ' + res.status + '）');
        err.code = res.status;
        throw err;
    }
    if (payload.code !== 200) {
        const err = new Error(payload.msg || '请求失败');
        err.code = payload.code;
        err.msg = payload.msg;
        throw err;
    }
    return payload;
}

export function get(url) {
    return request('GET', url);
}

export function post(url, body) {
    return request('POST', url, body === undefined ? {} : body);
}

export function put(url, body) {
    return request('POST', url, body);
}

export function remove(url) {
    return request('DELETE', url);
}

/** 导出 CSV（token 通过查询参数传递，便于浏览器直接下载） */
export function downloadCsv(type, days) {
    const url = '/api/report/export?type=' + encodeURIComponent(type)
        + '&days=' + (days || 30) + '&token=' + encodeURIComponent(token);
    window.open(APP_BASE + url, '_blank');
}

/** 提示并跳转登录（登录过期时使用） */
export function handleAuthError(e) {
    if (e && (e.code === 401 || e.code === 403) && e.code === 401) {
        clearAuth();
        location.reload();
        return true;
    }
    return false;
}
