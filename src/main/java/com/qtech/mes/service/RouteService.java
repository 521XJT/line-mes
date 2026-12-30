package com.qtech.mes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qtech.mes.common.BizException;
import com.qtech.mes.entity.BaseProcess;
import com.qtech.mes.entity.BaseProductRoute;
import com.qtech.mes.mapper.BaseProcessMapper;
import com.qtech.mes.mapper.BaseProductRouteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工艺路线服务：决定"这个产品要按什么顺序过哪些工序"，
 * 是防跳工序、防重复过站判断的依据。
 */
@Service
@RequiredArgsConstructor
public class RouteService {

    private final BaseProcessMapper processMapper;
    private final BaseProductRouteMapper routeMapper;

    /** 取产品工艺路线（按顺序） */
    public List<BaseProcess> routeOf(String productCode) {
        List<BaseProcess> allProcess = processMapper.selectList(
                new LambdaQueryWrapper<BaseProcess>().orderByAsc(BaseProcess::getSeqNo));
        Map<String, BaseProcess> byCode = new LinkedHashMap<>();
        allProcess.forEach(p -> byCode.put(p.getProcessCode(), p));

        List<BaseProductRoute> routes = routeMapper.selectList(new LambdaQueryWrapper<BaseProductRoute>()
                .eq(BaseProductRoute::getProductCode, productCode)
                .orderByAsc(BaseProductRoute::getSeqNo));
        if (routes.isEmpty()) {
            // 产品未单独配置路线时，使用全局标准路线
            return allProcess;
        }
        List<BaseProcess> result = new ArrayList<>();
        for (BaseProductRoute r : routes) {
            BaseProcess p = byCode.get(r.getProcessCode());
            if (p != null) {
                result.add(p);
            }
        }
        return result;
    }

    public BaseProcess firstOf(String productCode) {
        List<BaseProcess> route = routeOf(productCode);
        if (route.isEmpty()) {
            throw new BizException("产品[" + productCode + "]未配置工艺路线，请联系工艺人员");
        }
        return route.get(0);
    }

    public int indexOf(String productCode, String processCode) {
        List<BaseProcess> route = routeOf(productCode);
        for (int i = 0; i < route.size(); i++) {
            if (route.get(i).getProcessCode().equals(processCode)) {
                return i;
            }
        }
        return -1;
    }

    public BaseProcess nextOf(String productCode, String processCode) {
        int idx = indexOf(productCode, processCode);
        List<BaseProcess> route = routeOf(productCode);
        if (idx < 0 || idx + 1 >= route.size()) {
            return null;
        }
        return route.get(idx + 1);
    }

    public BaseProcess getProcess(String processCode) {
        return processMapper.selectOne(new LambdaQueryWrapper<BaseProcess>()
                .eq(BaseProcess::getProcessCode, processCode));
    }
}
