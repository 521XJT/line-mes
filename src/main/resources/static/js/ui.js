// 轻量 UI 组件库：弹窗、提示、表格、分页、表单
export function esc(text) {
    if (text === null || text === undefined) {
        return '';
    }
    return String(text)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

export function $(sel, root) {
    return (root || document).querySelector(sel);
}

export function $$(sel, root) {
    return Array.from((root || document).querySelectorAll(sel));
}

export function toast(message, type = 'ok', timeout = 3000) {
    const wrap = $('#toast-wrap');
    if (!wrap) {
        return;
    }
    const el = document.createElement('div');
    el.className = 'toast ' + type;
    el.textContent = message;
    wrap.appendChild(el);
    setTimeout(() => el.remove(), timeout);
}

export function showError(e) {
    const msg = (e && (e.msg || e.message)) || '操作失败';
    toast(msg, 'err', 4500);
}

/** 通用弹窗；actions: [{text, cls, onClick(closeFn, bodyEl)}] */
export function openModal({ title, body, actions, wide, onMount }) {
    const mask = $('#modal-mask');
    const modal = $('#modal');
    $('#modal-title').textContent = title || '';
    const bodyEl = $('#modal-body');
    bodyEl.innerHTML = typeof body === 'string' ? body : '';
    if (body instanceof HTMLElement) {
        bodyEl.innerHTML = '';
        bodyEl.appendChild(body);
    }
    const foot = $('#modal-foot');
    foot.innerHTML = '';
    const close = () => mask.classList.add('hidden');
    (actions || [{ text: '关闭', cls: 'btn' }]).forEach(a => {
        const btn = document.createElement('button');
        btn.className = a.cls || 'btn';
        btn.textContent = a.text;
        btn.onclick = () => {
            if (a.onClick) {
                a.onClick(close, bodyEl);
            } else {
                close();
            }
        };
        foot.appendChild(btn);
    });
    modal.classList.toggle('wide', !!wide);
    mask.classList.remove('hidden');
    $('#modal-close').onclick = close;
    mask.onclick = ev => {
        if (ev.target === mask) {
            close();
        }
    };
    if (onMount) {
        onMount(bodyEl, close);
    }
    return { close, bodyEl };
}

export function confirmModal(title, message, onOk) {
    openModal({
        title,
        body: '<div style="font-size:15px;line-height:1.8">' + esc(message) + '</div>',
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '确定',
                cls: 'btn btn-primary',
                onClick: (close) => {
                    close();
                    onOk && onOk();
                }
            }
        ]
    });
}

/** 字段定义 -> 表单 HTML */
export function formHtml(fields, values) {
    const v = values || {};
    const val = key => (v[key] === undefined || v[key] === null) ? '' : v[key];
    return fields.map(f => {
        const attrs = [
            'name="' + f.key + '"',
            'id="f-' + f.key + '"',
            f.placeholder ? 'placeholder="' + esc(f.placeholder) + '"' : '',
            f.readonly ? 'readonly' : '',
            f.step ? 'step="' + f.step + '"' : '',
            f.step && !f.type ? 'type="number"' : ''
        ].join(' ');
        let input;
        if (f.type === 'select') {
            const options = (f.options || []).map(o => {
                const value = typeof o === 'string' ? o : o.value;
                const label = typeof o === 'string' ? o : o.label;
                return '<option value="' + esc(value) + '"' + (String(val(f.key)) === String(value) ? ' selected' : '')
                    + '>' + esc(label) + '</option>';
            }).join('');
            input = '<select ' + attrs + '>' + options + '</select>';
        } else if (f.type === 'textarea') {
            input = '<textarea ' + attrs + '>' + esc(val(f.key)) + '</textarea>';
        } else {
            input = '<input ' + attrs + ' type="' + (f.type || 'text') + '" value="' + esc(val(f.key)) + '">';
        }
        return '<div class="field"><label>' + esc(f.label) + (f.required ? ' <span style="color:#e5484d">*</span>' : '')
            + '</label>' + input + (f.hint ? '<div class="field-hint">' + esc(f.hint) + '</div>' : '') + '</div>';
    }).join('');
}

export function readForm(root, fields) {
    const data = {};
    fields.forEach(f => {
        const el = root.querySelector('#f-' + f.key);
        if (!el) {
            return;
        }
        let value = el.value;
        if (f.number) {
            value = value === '' ? null : Number(value);
        }
        data[f.key] = value;
    });
    return data;
}

export function statusTag(status) {
    const map = {
        CREATED: ['已创建', 'tag-gray'], KIT_OK: ['齐套通过', 'tag-blue'],
        LINE_OK: ['待开工', 'tag-purple'], RUNNING: ['生产中', 'tag-green'],
        PAUSED: ['已暂停', 'tag-amber'], CLOSED: ['已完工', 'tag-gray'],
        WAITING: ['在制', 'tag-blue'], PROCESSING: ['加工中', 'tag-purple'],
        DEFECT: ['不良待处理', 'tag-red'], REPAIR: ['返修中', 'tag-amber'],
        SCRAP: ['已报废', 'tag-gray'], FINISHED: ['已完工', 'tag-green'],
        PASS: ['合格', 'tag-green'], FAIL: ['不合格', 'tag-red'],
        OK: ['正常', 'tag-green'], NG: ['异常', 'tag-red'],
        MATCH: ['比对一致', 'tag-green'], BLOCK: ['已拦截', 'tag-red'],
        OPEN: ['待处理', 'tag-red'], HANDLING: ['处理中', 'tag-amber'],
        TODO: ['待执行', 'tag-gray'], DONE: ['已完成', 'tag-green'],
        REPORTED: ['已上报', 'tag-blue'], ASSIGNED: ['待整改', 'tag-amber'],
        SUBMITTED: ['待复查', 'tag-purple'], REVIEWED: ['待审核', 'tag-purple'],
        REJECTED: ['已驳回', 'tag-red'],
        UNREAD: ['未读', 'tag-red'], READ: ['已读', 'tag-gray'], HANDLED: ['已处理', 'tag-green'],
        HIGH: ['高', 'tag-red'], MIDDLE: ['中', 'tag-amber'], LOW: ['低', 'tag-gray'],
        AUTO: ['自动报工', 'tag-blue'], MANUAL: ['人工报工', 'tag-gray'], PROCESS: ['工序报工', 'tag-gray']
    };
    const item = map[status] || [status || '-', 'tag-gray'];
    return '<span class="tag ' + item[1] + '">' + esc(item[0]) + '</span>';
}

export function levelTag(level) {
    const map = { CRITICAL: ['致命', 'tag-red'], MAJOR: ['严重', 'tag-amber'], MINOR: ['轻微', 'tag-gray'] };
    const item = map[level] || [level || '-', 'tag-gray'];
    return '<span class="tag ' + item[1] + '">' + esc(item[0]) + '</span>';
}

export function tableHtml(columns, rows, emptyText) {
    if (!rows || rows.length === 0) {
        return '<div class="empty">' + esc(emptyText || '暂无数据') + '</div>';
    }
    const head = columns.map(c => '<th>' + esc(c.title) + '</th>').join('');
    const body = rows.map((row, idx) => {
        const tds = columns.map(c => {
            let content = c.render ? c.render(row, idx) : esc(row[c.key]);
            return '<td>' + (c.render ? content : esc(content)) + '</td>';
        }).join('');
        return '<tr>' + tds + '</tr>';
    }).join('');
    return '<div class="table-wrap"><table class="data"><thead><tr>' + head
        + '</tr></thead><tbody>' + body + '</tbody></table></div>';
}

export function pagerHtml(total, pageNum, pageSize) {
    const pages = Math.max(1, Math.ceil(total / pageSize));
    return '<div class="pager">共 ' + total + ' 条 · 第 ' + pageNum + '/' + pages + ' 页 '
        + '<button class="btn btn-sm" data-page="' + (pageNum - 1) + '"' + (pageNum <= 1 ? ' disabled' : '') + '>上一页</button>'
        + '<button class="btn btn-sm" data-page="' + (pageNum + 1) + '"' + (pageNum >= pages ? ' disabled' : '') + '>下一页</button></div>';
}

export function fmtTime(value) {
    if (!value) {
        return '-';
    }
    return String(value).replace('T', ' ').substring(0, 19);
}

export function fmtDate(value) {
    if (!value) {
        return '-';
    }
    return String(value).substring(0, 10);
}

export function pct(value) {
    if (value === null || value === undefined) {
        return '-';
    }
    const n = Number(value);
    const v = n <= 1 && n > 0 ? n * 100 : n;
    return (Math.round(v * 100) / 100) + '%';
}

export function rateTag(value) {
    const n = Number(value || 0);
    const v = n <= 1 && n > 0 ? n * 100 : n;
    const cls = v >= 98 ? 'tag-green' : (v >= 95 ? 'tag-amber' : 'tag-red');
    return '<span class="tag ' + cls + '">' + (Math.round(v * 100) / 100) + '%</span>';
}

export function progressHtml(value, warnAt, dangerAt) {
    const v = Math.max(0, Math.min(100, Number(value || 0)));
    let cls = '';
    if (dangerAt !== undefined && v < dangerAt) {
        cls = ' danger';
    } else if (warnAt !== undefined && v < warnAt) {
        cls = ' warn';
    }
    return '<div class="progress' + cls + '"><i style="width:' + v + '%"></i></div>';
}

export function optionsFrom(list, valueKey, labelKey) {
    return (list || []).map(i => ({ value: i[valueKey], label: i[labelKey] }));
}

export function debounce(fn, wait = 300) {
    let timer = null;
    return function (...args) {
        clearTimeout(timer);
        timer = setTimeout(() => fn.apply(this, args), wait);
    };
}
