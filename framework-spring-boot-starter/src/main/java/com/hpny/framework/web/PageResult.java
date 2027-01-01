package com.hpny.framework.web;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 分页响应数据，页码从 1 开始。
 *
 * @param <T> 行数据类型
 */
public class PageResult<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    private final List<T> list;
    private final int pageNumber;
    private final int pageSize;
    private final long totalNum;
    private final int totalPage;
    private final boolean hasPrevious;
    private final boolean hasNext;

    public PageResult(List<T> list, int pageNumber, int pageSize, long totalNum) {
        if (pageNumber < 1) {
            throw new IllegalArgumentException("pageNumber 必须从 1 开始");
        }
        if (pageSize < 1) {
            throw new IllegalArgumentException("pageSize 必须大于 0");
        }
        if (totalNum < 0) {
            throw new IllegalArgumentException("totalNum 不能为负数");
        }
        this.list = Collections.unmodifiableList(new ArrayList<>(list == null ? Collections.<T>emptyList() : list));
        this.pageNumber = pageNumber;
        this.pageSize = pageSize;
        this.totalNum = totalNum;
        // 先除后加余数，避免 totalNum 接近 Long.MAX_VALUE 时 (totalNum + pageSize - 1) 溢出
        long pages = totalNum / pageSize + (totalNum % pageSize == 0L ? 0L : 1L);
        this.totalPage = pages > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) pages;
        this.hasPrevious = pageNumber > 1;
        this.hasNext = pageNumber < this.totalPage;
    }

    public List<T> getList() {
        return list;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public int getPageSize() {
        return pageSize;
    }

    public long getTotalNum() {
        return totalNum;
    }

    public int getTotalPage() {
        return totalPage;
    }

    public boolean isHasPrevious() {
        return hasPrevious;
    }

    public boolean isHasNext() {
        return hasNext;
    }
}
