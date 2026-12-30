package com.hpny.framework.web;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Spring Data 分页模型与框架 {@link PageQuery} / {@link PageResult} 的互转工具。
 *
 * <p>来源：peritoneal、Hemodialysis 中的 {@code PageUtils}，修复了旧模型“注释从 0 开始、
 * 代码实际从 1 开始”的矛盾。传入的排序字段必须在允许列表中，否则返回 400 业务异常。</p>
 */
public final class PageUtils {

    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 200;

    private PageUtils() {
    }

    public static Pageable toPageable(PageQuery query) {
        return toPageable(query, null);
    }

    /**
     * @param query             分页参数，可为 null（默认第 1 页、每页 10 条）
     * @param allowedSortFields 允许排序的字段白名单；为 null 时仅允许字母/数字/下划线/点号组成的字段名
     */
    public static Pageable toPageable(PageQuery query, Set<String> allowedSortFields) {
        if (query == null) {
            return PageRequest.of(0, DEFAULT_PAGE_SIZE);
        }
        int pageNumber = query.getPageNumber() == null ? 1 : query.getPageNumber();
        int pageSize = query.getPageSize() == null ? DEFAULT_PAGE_SIZE : query.getPageSize();
        if (pageNumber < 1) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "页码必须从 1 开始");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "每页条数必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
        }
        if (!StringUtils.hasText(query.getSortColumn())) {
            return PageRequest.of(pageNumber - 1, pageSize);
        }
        String sortColumn = query.getSortColumn().trim();
        if (allowedSortFields != null) {
            if (allowedSortFields.isEmpty() || !allowedSortFields.contains(sortColumn)) {
                throw new BusinessException(CommonErrorCode.BAD_REQUEST, "不支持的排序字段: " + sortColumn);
            }
        } else if (!sortColumn.matches("[A-Za-z][A-Za-z0-9_.]*")) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "排序字段格式不合法: " + sortColumn);
        }
        Sort.Direction direction = resolveDirection(query.getSortOrder());
        return PageRequest.of(pageNumber - 1, pageSize, direction, sortColumn);
    }

    public static <T> PageResult<T> toPageResult(Page<T> page) {
        if (page == null) {
            throw new IllegalArgumentException("page 不能为 null");
        }
        return new PageResult<>(page.getContent(), page.getNumber() + 1,
                page.getSize(), page.getTotalElements());
    }

    /**
     * 适用于手写 SQL/MyBatis 已查出 list 与 totalNum 的场景。
     */
    public static <T> PageResult<T> of(List<T> list, long totalNum, PageQuery query) {
        int pageNumber = query == null || query.getPageNumber() == null ? 1 : query.getPageNumber();
        int pageSize = query == null || query.getPageSize() == null ? DEFAULT_PAGE_SIZE : query.getPageSize();
        if (pageNumber < 1) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "页码必须从 1 开始");
        }
        if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "每页条数必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
        }
        return new PageResult<>(list == null ? Collections.<T>emptyList() : list, pageNumber, pageSize, totalNum);
    }

    private static Sort.Direction resolveDirection(String sortOrder) {
        if (!StringUtils.hasText(sortOrder) || "asc".equalsIgnoreCase(sortOrder.trim())) {
            return Sort.Direction.ASC;
        }
        if ("desc".equalsIgnoreCase(sortOrder.trim())) {
            return Sort.Direction.DESC;
        }
        throw new BusinessException(CommonErrorCode.BAD_REQUEST, "排序方向只能是 asc 或 desc");
    }
}
