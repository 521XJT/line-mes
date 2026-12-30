import { get, post } from '../api.js';
import { esc, $, tableHtml, pagerHtml, statusTag, openModal, formHtml, readForm,
    toast, showError, fmtTime } from '../ui.js';

export const title = '告警中心';

let pageNum = 1;

export async function render(root) {
    root.innerHTML = `
        <div class="card">
            <div class="toolbar">
                <select id="status-filter">
                    <option value="">全部</option>
                    <option value="UNREAD">未读</option>
                    <option value="READ">已读</option>
                    <option value="HANDLED">已处理</option>
                </select>
                <select id="type-filter">
                    <option value="">全部类型</option>
                    <option value="DEVICE_FAULT">设备故障</option>
                    <option value="MAINTAIN_DUE">保养到期</option>
                    <option value="CHECK_DUE">点检未完成</option>
                    <option value="DEFECT_RATE">不良率/不良预警</option>
                    <option value="MATERIAL_BLOCK">上料/换线防错拦截</option>
                    <option value="SPC_OUT_OF_CONTROL">SPC 超规</option>
                    <option value="PROCESS_TIME_LIMIT">工序时效超期</option>
                    <option value="FIVES_OVERDUE">5S 整改逾期</option>
                </select>
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn" id="read-all-btn">全部标记已读</button>
            </div>
            <div id="table"></div>
            <div id="pager"></div>
        </div>
        <div class="notice notice-info">
            告警来源：设备故障、保养/点检逾期、上料与换线防错拦截、不良率突升、SPC 数据超规、工序时效超期、5S 整改逾期。
            后续可对接钉钉消息推送到责任人手机。
        </div>`;
    const load = async () => {
        const res = await get(`/api/alarm/page?pageNum=${pageNum}&pageSize=12`
            + `&status=${root.querySelector('#status-filter').value}`
            + `&type=${root.querySelector('#type-filter').value}`);
        const page = res.data;
        root.querySelector('#table').innerHTML = tableHtml([
            { title: '级别', render: r => statusTag(r.alarmLevel) },
            { title: '类型', render: r => typeName(r.alarmType) },
            { title: '标题', render: r => '<strong>' + esc(r.title) + '</strong>' },
            { title: '内容', key: 'content' },
            { title: '接收角色', render: r => esc(roleName(r.receiverRole)) },
            { title: '时间', render: r => fmtTime(r.createTime) },
            { title: '状态', render: r => statusTag(r.status) },
            { title: '操作', render: r => `<div class="actions">
                ${r.status !== 'HANDLED' ? `<button class="btn btn-sm btn-primary" data-act="handle" data-id="${r.id}">处理</button>` : ''}
                ${r.status === 'UNREAD' ? `<button class="btn btn-sm" data-act="read" data-id="${r.id}">标记已读</button>` : ''}
                </div>` }
        ], page.records, '当前没有告警 🎉');
        root.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
        root.querySelectorAll('#pager button[data-page]').forEach(btn => {
            btn.onclick = () => {
                pageNum = Number(btn.dataset.page);
                load();
            };
        });
        root.querySelectorAll('button[data-act]').forEach(btn => {
            btn.onclick = async () => {
                try {
                    if (btn.dataset.act === 'read') {
                        await post(`/api/alarm/${btn.dataset.id}/read`);
                        await load();
                    } else {
                        const fields = [{ key: 'remark', label: '处理说明', type: 'textarea' }];
                        openModal({
                            title: '处理告警',
                            body: formHtml(fields, { remark: '已确认并处理完成' }),
                            actions: [
                                { text: '取消', cls: 'btn' },
                                {
                                    text: '确认处理', cls: 'btn btn-primary',
                                    onClick: async (close, bodyEl) => {
                                        await post(`/api/alarm/${btn.dataset.id}/handle`, readForm(bodyEl, fields));
                                        close();
                                        toast('告警已处理', 'ok');
                                        await load();
                                    }
                                }
                            ]
                        });
                    }
                } catch (e) {
                    showError(e);
                }
            };
        });
    };
    root.querySelector('#search-btn').onclick = () => {
        pageNum = 1;
        load();
    };
    root.querySelector('#status-filter').onchange = () => {
        pageNum = 1;
        load();
    };
    root.querySelector('#type-filter').onchange = () => {
        pageNum = 1;
        load();
    };
    root.querySelector('#read-all-btn').onclick = async () => {
        await post('/api/alarm/read-all');
        toast('已全部标记为已读', 'ok');
        await load();
    };
    await load();
}

function typeName(type) {
    return {
        DEVICE_FAULT: '设备故障', MAINTAIN_DUE: '保养到期', CHECK_DUE: '点检未完成',
        DEFECT_RATE: '不良预警', MATERIAL_BLOCK: '防错拦截', SPC_OUT_OF_CONTROL: 'SPC 超规',
        PROCESS_TIME_LIMIT: '工序时效', FIVES_OVERDUE: '5S 逾期', WIP_HOLD: '产品挂起'
    }[type] || type;
}

function roleName(role) {
    return {
        ADMIN: '系统管理员', TEAM_LEADER: '班组长', OPERATOR: '产线操作员',
        QC: 'QC质检', EQUIPMENT_ENGINEER: '设备工程师'
    }[role] || '-';
}
