package com.qtech.mes.common;

import lombok.Data;

/**
 * 通用查询参数。
 */
@Data
public class PageQuery {

    private long pageNum = 1;
    private long pageSize = 10;
    private String keyword;
    private String status;
    private String startTime;
    private String endTime;

    public long getPageNum() {
        return pageNum < 1 ? 1 : pageNum;
    }

    public long getPageSize() {
        if (pageSize < 1 || pageSize > 500) {
            return 20;
        }
        return pageSize;
    }
}
