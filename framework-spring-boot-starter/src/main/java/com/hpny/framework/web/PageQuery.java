package com.hpny.framework.web;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;

/**
 * 分页查询入参。
 *
 * <p>与旧版 {@code PageInfo} 的差异：页码明确从 1 开始；单页条数限制为 1–200；
 * 排序字段必须在服务端通过白名单校验后再拼接查询，避免把前端输入直接当列名。</p>
 */
public class PageQuery {

    @Min(value = 1, message = "页码必须从 1 开始")
    private Integer pageNumber = 1;

    @Min(value = 1, message = "每页条数不能小于 1")
    @Max(value = 200, message = "每页条数不能超过 200")
    private Integer pageSize = 10;

    private String sortColumn;

    /**
     * 排序方向：asc 或 desc，默认 asc。
     */
    private String sortOrder = "asc";

    public PageQuery() {
    }

    public PageQuery(Integer pageNumber, Integer pageSize) {
        this.pageNumber = pageNumber;
        this.pageSize = pageSize;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public void setPageNumber(Integer pageNumber) {
        this.pageNumber = pageNumber;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public void setPageSize(Integer pageSize) {
        this.pageSize = pageSize;
    }

    public String getSortColumn() {
        return sortColumn;
    }

    public void setSortColumn(String sortColumn) {
        this.sortColumn = sortColumn;
    }

    public String getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(String sortOrder) {
        this.sortOrder = sortOrder;
    }
}
