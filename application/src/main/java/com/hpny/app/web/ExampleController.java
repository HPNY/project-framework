package com.hpny.app.web;

import com.hpny.app.mapper.ExampleMapper;
import com.hpny.app.model.Example;
import com.hpny.app.service.ExampleService;
import com.hpny.framework.logging.ApiLog;
import com.hpny.framework.web.ApiResponse;
import com.hpny.framework.web.PageQuery;
import com.hpny.framework.web.PageResult;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 示例业务接口：演示统一响应 {@link ApiResponse}、参数校验 {@code @Valid}、
 * 脱敏访问日志 {@link ApiLog} 与分页返回。
 *
 * <p>写操作（POST/PUT/DELETE）记录 {@code @ApiLog}；查询接口不记录参数与返回值，避免日志膨胀。</p>
 */
@RestController
@RequestMapping("/api/v1/examples")
public class ExampleController {

    private final ExampleService exampleService;
    private final ExampleMapper exampleMapper;

    public ExampleController(ExampleService exampleService, ExampleMapper exampleMapper) {
        this.exampleService = exampleService;
        this.exampleMapper = exampleMapper;
    }

    @GetMapping
    public ApiResponse<PageResult<ExampleView>> page(@Valid PageQuery query) {
        PageResult<Example> page = exampleService.page(query);
        List<ExampleView> views = page.getList().stream()
                .map(exampleMapper::toView)
                .collect(Collectors.toList());
        // 保留 Service 计算出的分页元数据，只把行数据映射为响应视图。
        return ApiResponse.success(new PageResult<>(views, page.getPageNumber(),
                page.getPageSize(), page.getTotalNum()));
    }

    @GetMapping("/{id}")
    public ApiResponse<ExampleView> get(@PathVariable Long id) {
        return ApiResponse.success(exampleMapper.toView(exampleService.getById(id)));
    }

    @PostMapping
    @ApiLog
    public ApiResponse<ExampleView> create(@Valid @RequestBody ExampleRequest request) {
        Example created = exampleService.create(exampleMapper.toEntity(request));
        return ApiResponse.success(exampleMapper.toView(created));
    }

    @PutMapping("/{id}")
    @ApiLog
    public ApiResponse<ExampleView> update(@PathVariable Long id,
                                           @Valid @RequestBody ExampleRequest request) {
        Example updated = exampleService.update(id, exampleMapper.toEntity(request));
        return ApiResponse.success(exampleMapper.toView(updated));
    }

    @DeleteMapping("/{id}")
    @ApiLog
    public ApiResponse<Void> delete(@PathVariable Long id) {
        exampleService.delete(id);
        return ApiResponse.success();
    }
}
