package com.qtech.mes.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** AI 对话请求 */
@Data
public class AiChatRequest {

    /** 模型服务编码，为空则用系统默认 */
    private String providerCode;
    /** 具体模型名，为空则用该服务的默认模型 */
    private String model;
    /** 历史消息（不含 system），最后一条为用户最新提问 */
    private List<AiMessage> messages = new ArrayList<>();
    /** 当前所在页面，便于助手理解上下文 */
    private String pageKey;
    /** 是否允许助手调用系统接口查询真实数据 */
    private Boolean useTools = true;
    /** 是否注入实时看板摘要 */
    private Boolean injectContext = true;
    /** 扫码带入的上下文类型：sn / order / device / defect；由服务端按白名单识别，不信任客户端权限 */
    private String contextType;
    /** 扫码带入的对象编号（SN / 工单号 / 设备编码 / 不良单号） */
    private String contextId;
}
