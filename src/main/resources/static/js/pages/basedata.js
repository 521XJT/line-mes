import { get, post, remove } from '../api.js';
import { esc, $, $$, tableHtml, pagerHtml, statusTag, openModal, formHtml, readForm,
    toast, showError, confirmModal, optionsFrom, fmtTime } from '../ui.js';

export const title = '基础数据';

const MATERIAL_TYPES = ['PCBA', 'SENSOR', 'LENS', 'VCM', 'WIRE', 'ADHESIVE', 'SOLDER', 'ELECTRONIC', 'PACKAGING'];
const STAGES = ['SMT', 'COB', 'AA', 'TEST', 'PACK'];
const DEVICE_TYPES = ['SMT_MARK', 'BAKE', 'SMT_PRINT', 'SPI', 'SMT_MOUNT', 'AOI', 'XRAY',
    'PLASMA', 'WIRE_BOND', 'DISPENSE', 'AA', 'UV', 'TEST', 'PACK'];

const CONFIGS = {
    material: {
        label: '物料档案',
        api: '/api/material',
        keyword: '编码 / 名称 / 规格',
        columns: [
            { title: '物料编码', key: 'materialCode' },
            { title: '物料名称', key: 'materialName' },
            { title: '规格', key: 'spec' },
            { title: '单位', key: 'unit' },
            { title: '类型', key: 'materialType' },
            { title: '供应商', key: 'supplier' },
            { title: '库存', key: 'stockQty' },
            { title: '安全库存', key: 'safetyStock' }
        ],
        fields: [
            { key: 'materialCode', label: '物料编码', required: true },
            { key: 'materialName', label: '物料名称', required: true },
            { key: 'spec', label: '规格型号' },
            { key: 'unit', label: '单位' },
            { key: 'materialType', label: '物料类型', type: 'select', options: MATERIAL_TYPES },
            { key: 'supplier', label: '供应商' },
            { key: 'stockQty', label: '当前库存', type: 'number', number: true, step: '0.01' },
            { key: 'safetyStock', label: '安全库存', type: 'number', number: true, step: '0.01' },
            { key: 'shelfLife', label: '保质期' }
        ]
    },
    product: {
        label: '产品档案',
        api: '/api/product',
        keyword: '型号 / 名称',
        columns: [
            { title: '产品型号', key: 'productCode' },
            { title: '产品名称', key: 'productName' },
            { title: '规格', key: 'model' },
            { title: '像素', key: 'pixel' },
            { title: '技术等级', render: r => r.techLevel === 'A'
                ? '<span class="tag tag-purple">A 类(AA制程)</span>' : '<span class="tag tag-blue">B 类</span>' },
            { title: '说明', key: 'description' }
        ],
        fields: [
            { key: 'productCode', label: '产品型号', required: true },
            { key: 'productName', label: '产品名称', required: true },
            { key: 'model', label: '内部规格' },
            { key: 'pixel', label: '像素' },
            { key: 'techLevel', label: '技术等级', type: 'select', options: ['A', 'B'] },
            { key: 'description', label: '产品说明', type: 'textarea' }
        ]
    },
    bom: {
        label: '产品 BOM',
        api: '/api/bom',
        keyword: '产品型号（精确匹配）',
        columns: [
            { title: '产品型号', key: 'productCode' },
            { title: '物料编码', key: 'materialCode' },
            { title: '物料名称', key: 'materialName' },
            { title: '单台用量', key: 'qtyPer' },
            { title: '单位', key: 'unit' },
            { title: '上料工序', key: 'processCode' },
            { title: '应上料站', key: 'slotDesc' }
        ],
        fields: [
            { key: 'productCode', label: '产品型号', required: true },
            { key: 'materialCode', label: '物料编码', required: true },
            { key: 'materialName', label: '物料名称' },
            { key: 'qtyPer', label: '单台用量', type: 'number', number: true, step: '0.0001' },
            { key: 'unit', label: '单位' },
            { key: 'processCode', label: '上料工序' },
            { key: 'slotDesc', label: '应上料站', hint: '上料防错会比对该料站位置' }
        ]
    },
    process: {
        label: '工序档案',
        api: '/api/process',
        keyword: '工序编码 / 名称',
        columns: [
            { title: '序号', key: 'seqNo' },
            { title: '工序编码', key: 'processCode' },
            { title: '工序名称', key: 'processName' },
            { title: '阶段', key: 'stage' },
            { title: '标准工时(秒)', key: 'stdCycleTime' },
            { title: '设备类型', key: 'deviceType' },
            { title: '时效(分钟)', key: 'timeLimitMin' },
            { title: '说明', key: 'description' }
        ],
        fields: [
            { key: 'processCode', label: '工序编码', required: true },
            { key: 'processName', label: '工序名称', required: true },
            { key: 'seqNo', label: '工序顺序', type: 'number', number: true },
            { key: 'stage', label: '所属阶段', type: 'select', options: STAGES },
            { key: 'stdCycleTime', label: '标准工时（秒）', type: 'number', number: true },
            { key: 'deviceType', label: '设备类型', type: 'select', options: DEVICE_TYPES },
            { key: 'timeLimitMin', label: '工序时效（分钟）', type: 'number', number: true,
              hint: '如等离子清洗后要求 240 分钟内流转，超期自动告警' },
            { key: 'description', label: '工序说明', type: 'textarea' }
        ]
    },
    device: {
        label: '设备台账',
        api: '/api/device-base',
        keyword: '设备编号 / 名称',
        columns: [
            { title: '设备编号', key: 'deviceCode' },
            { title: '设备名称', key: 'deviceName' },
            { title: '类型', key: 'deviceType' },
            { title: '型号', key: 'model' },
            { title: '产线', key: 'lineCode' },
            { title: '点检周期(天)', key: 'checkCycleDays' },
            { title: '保养周期(天)', key: 'maintainCycleDays' },
            { title: '负责人', key: 'owner' },
            { title: '状态', render: r => statusTag(r.status) }
        ],
        fields: [
            { key: 'deviceCode', label: '设备编号', required: true },
            { key: 'deviceName', label: '设备名称', required: true },
            { key: 'deviceType', label: '设备类型', type: 'select', options: DEVICE_TYPES },
            { key: 'model', label: '规格型号' },
            { key: 'lineCode', label: '所属产线' },
            { key: 'station', label: '工位' },
            { key: 'checkCycleDays', label: '点检周期（天）', type: 'number', number: true },
            { key: 'maintainCycleDays', label: '保养周期（天）', type: 'number', number: true },
            { key: 'owner', label: '设备负责人' },
            { key: 'status', label: '状态', type: 'select', options: [
                { value: 'RUNNING', label: '运行中' }, { value: 'STOP', label: '停机' },
                { value: 'FAULT', label: '故障' }, { value: 'MAINTAIN', label: '保养中' }] }
        ]
    },
    defect: {
        label: '不良现象字典',
        api: '/api/defect-type',
        keyword: '编码 / 名称 / 工序',
        columns: [
            { title: '不良编码', key: 'defectCode' },
            { title: '不良现象', key: 'defectName' },
            { title: '发生工序', key: 'processCode' },
            { title: '分类', key: 'category' },
            { title: '严重度', render: r => r.level === 'CRITICAL'
                ? '<span class="tag tag-red">致命</span>'
                : (r.level === 'MAJOR' ? '<span class="tag tag-amber">严重</span>' : '<span class="tag tag-gray">轻微</span>') },
            { title: '说明', key: 'description' }
        ],
        fields: [
            { key: 'defectCode', label: '不良编码', required: true },
            { key: 'defectName', label: '不良现象', required: true },
            { key: 'processCode', label: '发生工序' },
            { key: 'category', label: '分类' },
            { key: 'level', label: '严重度', type: 'select', options: [
                { value: 'CRITICAL', label: '致命' }, { value: 'MAJOR', label: '严重' }, { value: 'MINOR', label: '轻微' }] },
            { key: 'description', label: '说明', type: 'textarea' }
        ]
    },
    spcParam: {
        label: 'SPC 参数定义',
        api: '/api/spc-param',
        keyword: '编码 / 名称',
        columns: [
            { title: '参数编码', key: 'paramCode' },
            { title: '参数名称', key: 'paramName' },
            { title: '工序', key: 'processCode' },
            { title: '单位', key: 'unit' },
            { title: '目标值', key: 'targetValue' },
            { title: 'LSL', key: 'lsl' },
            { title: 'USL', key: 'usl' },
            { title: '说明', key: 'description' }
        ],
        fields: [
            { key: 'paramCode', label: '参数编码', required: true },
            { key: 'paramName', label: '参数名称', required: true },
            { key: 'processCode', label: '所属工序' },
            { key: 'deviceType', label: '设备类型' },
            { key: 'unit', label: '单位' },
            { key: 'targetValue', label: '目标值', type: 'number', number: true, step: '0.0001' },
            { key: 'lsl', label: '规格下限 LSL', type: 'number', number: true, step: '0.0001' },
            { key: 'usl', label: '规格上限 USL', type: 'number', number: true, step: '0.0001' },
            { key: 'sampleSize', label: '抽样数', type: 'number', number: true },
            { key: 'description', label: '说明', type: 'textarea' }
        ]
    },
    user: {
        label: '用户与角色',
        api: '/api/user',
        keyword: '账号 / 姓名',
        columns: [
            { title: '账号', key: 'username' },
            { title: '姓名', key: 'realName' },
            { title: '角色', render: r => roleTag(r.roleCode) },
            { title: '部门', key: 'dept' },
            { title: '电话', key: 'phone' },
            { title: '状态', render: r => r.status === 1
                ? '<span class="tag tag-green">启用</span>' : '<span class="tag tag-gray">停用</span>' },
            { title: '最近登录', render: r => r.lastLoginTime ? fmtTime(r.lastLoginTime) : '-' }
        ],
        fields: [
            { key: 'username', label: '账号', required: true },
            { key: 'realName', label: '姓名', required: true },
            { key: 'roleCode', label: '角色', type: 'select', options: [
                { value: 'ADMIN', label: '系统管理员' }, { value: 'TEAM_LEADER', label: '班组长' },
                { value: 'OPERATOR', label: '产线操作员' }, { value: 'QC', label: 'QC质检' },
                { value: 'EQUIPMENT_ENGINEER', label: '设备工程师' }] },
            { key: 'dept', label: '部门' },
            { key: 'phone', label: '联系电话' },
            { key: 'password', label: '初始密码', hint: '新建时留空则默认 123456；编辑时留空表示不修改' },
            { key: 'status', label: '状态', type: 'select', options: [
                { value: 1, label: '启用' }, { value: 0, label: '停用' }] }
        ]
    }
};

function roleTag(code) {
    const map = {
        ADMIN: ['系统管理员', 'tag-purple'], TEAM_LEADER: ['班组长', 'tag-blue'],
        OPERATOR: ['产线操作员', 'tag-green'], QC: ['QC质检', 'tag-amber'],
        EQUIPMENT_ENGINEER: ['设备工程师', 'tag-gray']
    };
    const item = map[code] || [code, 'tag-gray'];
    return '<span class="tag ' + item[1] + '">' + esc(item[0]) + '</span>';
}

let tab = 'material';
let pageNum = 1;

export async function render(root) {
    root.innerHTML = `
        <div class="tabs">
            ${Object.keys(CONFIGS).map(k =>
                `<div class="tab ${tab === k ? 'active' : ''}" data-tab="${k}">${CONFIGS[k].label}</div>`).join('')}
        </div>
        <div class="card">
            <div class="toolbar">
                <input id="keyword" placeholder="按${esc(CONFIGS[tab].keyword)}查询" style="width:280px">
                <button class="btn" id="search-btn">查询</button>
                <div class="spacer"></div>
                <button class="btn" id="reset-btn">重置演示数据</button>
                <button class="btn btn-primary" id="add-btn">+ 新增</button>
            </div>
            <div id="table"></div>
            <div id="pager"></div>
        </div>`;
    $$('.tab', root).forEach(el => {
        el.onclick = () => {
            tab = el.dataset.tab;
            pageNum = 1;
            render(root);
        };
    });
    const config = CONFIGS[tab];
    const load = async () => {
        const res = await get(`${config.api}/page?pageNum=${pageNum}&pageSize=15&keyword=`
            + encodeURIComponent(root.querySelector('#keyword').value.trim()));
        const page = res.data;
        const columns = config.columns.concat([{
            title: '操作', render: r => `<div class="actions">
                <button class="btn btn-sm" data-act="edit" data-id="${r.id}">编辑</button>
                <button class="btn btn-sm btn-danger" data-act="del" data-id="${r.id}">删除</button></div>`
        }]);
        root.querySelector('#table').innerHTML = tableHtml(columns, page.records, '暂无数据');
        root.querySelector('#pager').innerHTML = pagerHtml(page.total, page.pageNum, page.pageSize);
        root.querySelectorAll('#pager button[data-page]').forEach(btn => {
            btn.onclick = () => {
                pageNum = Number(btn.dataset.page);
                load();
            };
        });
        root.querySelectorAll('button[data-act]').forEach(btn => {
            const row = page.records.find(r => String(r.id) === btn.dataset.id);
            btn.onclick = () => {
                if (btn.dataset.act === 'edit') {
                    openForm(config, row, load);
                } else {
                    confirmModal('删除确认', '确定删除这条记录吗？删除后不可恢复。', async () => {
                        try {
                            await remove(config.api + '/' + row.id);
                            toast('已删除', 'ok');
                            await load();
                        } catch (e) {
                            showError(e);
                        }
                    });
                }
            };
        });
    };
    root.querySelector('#search-btn').onclick = () => {
        pageNum = 1;
        load();
    };
    root.querySelector('#keyword').onkeydown = ev => {
        if (ev.key === 'Enter') {
            root.querySelector('#search-btn').click();
        }
    };
    root.querySelector('#add-btn').onclick = () => openForm(config, null, load);
    root.querySelector('#reset-btn').onclick = () => {
        confirmModal('重置演示数据',
            '将清空全部业务数据并重新灌入一整套演示数据（订单、在制品、不良、SPC、OEE、5S 等）。'
            + '仅演示环境（H2）可用，确定继续吗？', async () => {
                try {
                    const res = await post('/api/mock/reset-demo');
                    toast(res.data.message, 'ok');
                    setTimeout(() => location.reload(), 1200);
                } catch (e) {
                    showError(e);
                }
            });
    };
    await load();
}

function openForm(config, row, reload) {
    const isEdit = !!row;
    openModal({
        title: (isEdit ? '编辑' : '新增') + config.label,
        wide: config.fields.length > 7,
        body: formHtml(config.fields, row || {}),
        actions: [
            { text: '取消', cls: 'btn' },
            {
                text: '保存', cls: 'btn btn-primary',
                onClick: async (close, bodyEl) => {
                    const data = readForm(bodyEl, config.fields);
                    if (isEdit) {
                        data.id = row.id;
                    }
                    if (!data.password) {
                        delete data.password;
                    }
                    try {
                        await post(config.api + (isEdit ? '/update' : ''), data);
                        close();
                        toast('保存成功', 'ok');
                        await reload();
                    } catch (e) {
                        showError(e);
                    }
                }
            }
        ]
    });
}
