package com.hpny.framework.example.web;

import com.hpny.framework.core.util.DateTimeUtils;
import com.hpny.framework.logging.ApiLog;
import com.hpny.framework.web.ApiResponse;
import com.hpny.framework.web.BusinessException;
import com.hpny.framework.web.CommonErrorCode;
import com.hpny.framework.web.PageQuery;
import com.hpny.framework.web.PageResult;
import com.hpny.framework.web.PageUtils;
import org.slf4j.MDC;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 演示统一响应、接口日志、TraceId、参数校验与统一异常处理。
 */
@RestController
@RequestMapping("/api/demo")
public class DemoController {

    private static final Set<String> SORTABLE_FIELDS =
            Collections.unmodifiableSet(new HashSet<>(Collections.singletonList("name")));
    private static final List<String> SAMPLE_NAMES = Arrays.asList("alpha", "beta", "gamma", "delta");

    @GetMapping("/hello")
    public ApiResponse<Map<String, Object>> hello(
            @RequestParam(defaultValue = "demo") String name) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", "Hello, " + name + "!");
        result.put("traceId", MDC.get("traceId"));
        result.put("serverTime", DateTimeUtils.formatDateTime(LocalDateTime.now()));
        return ApiResponse.success(result);
    }

    @PostMapping("/echo")
    @ApiLog
    public ApiResponse<EchoRequest> echo(@Valid @RequestBody EchoRequest request) {
        return ApiResponse.success(request);
    }

    @GetMapping("/business-error")
    public ApiResponse<Void> businessError() {
        throw new BusinessException(CommonErrorCode.CONFLICT, "演示业务异常：订单状态已变化");
    }

    @GetMapping("/page")
    public ApiResponse<PageResult<String>> page(@Valid PageQuery query) {
        // 同时演示分页校验与排序字段白名单；不合法时由统一异常处理返回 400。
        Pageable pageable = PageUtils.toPageable(query, SORTABLE_FIELDS);
        List<String> all = new ArrayList<>(SAMPLE_NAMES);
        Sort sort = pageable.getSort();
        if (sort.isSorted()) {
            // 直接使用 PageUtils 解析后的排序结果，避免与它 trim/空白判断的口径不一致。
            Comparator<String> comparator = sort.iterator().next().getDirection().isDescending()
                    ? Comparator.<String>reverseOrder() : Comparator.<String>naturalOrder();
            Collections.sort(all, comparator);
        }
        int pageNumber = pageable.getPageNumber() + 1;
        int pageSize = pageable.getPageSize();
        // 用 long 计算偏移，避免超大 pageNumber 乘 pageSize 溢出为负数后 subList 越界。
        int from = (int) Math.min((long) (pageNumber - 1) * pageSize, all.size());
        int to = Math.min(from + pageSize, all.size());
        return ApiResponse.success(PageUtils.of(all.subList(from, to), all.size(), query));
    }
}
