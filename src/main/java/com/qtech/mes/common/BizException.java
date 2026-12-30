package com.qtech.mes.common;

/**
 * 业务异常：用于防错拦截、流程校验失败等场景。
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(String message) {
        this(500, message);
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
