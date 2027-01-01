package com.hpny.framework.web;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageUtilsTest {

    @Test
    void convertsOneBasedQueryToSpringPageable() {
        PageQuery query = new PageQuery(2, 20);
        query.setSortColumn("createdAt");
        query.setSortOrder("desc");

        Pageable pageable = PageUtils.toPageable(query, new HashSet<>(Collections.singletonList("createdAt")));

        assertEquals(1, pageable.getPageNumber());
        assertEquals(20, pageable.getPageSize());
        assertEquals(Sort.Direction.DESC, pageable.getSort().getOrderFor("createdAt").getDirection());
        assertEquals(PageRequest.of(0, 10), PageUtils.toPageable(null));
    }

    @Test
    void rejectsInvalidPageValuesAndUnsafeSortColumns() {
        assertBadRequest(() -> PageUtils.toPageable(new PageQuery(0, 10)));
        assertBadRequest(() -> PageUtils.toPageable(new PageQuery(1, 0)));
        assertBadRequest(() -> PageUtils.toPageable(new PageQuery(1, 201)));

        PageQuery sorted = new PageQuery(1, 10);
        sorted.setSortColumn("createdAt;drop table users");
        assertBadRequest(() -> PageUtils.toPageable(sorted));

        PageQuery notWhitelisted = new PageQuery(1, 10);
        notWhitelisted.setSortColumn("secretColumn");
        assertBadRequest(() -> PageUtils.toPageable(notWhitelisted,
                new HashSet<>(Collections.singletonList("createdAt"))));

        PageQuery badDirection = new PageQuery(1, 10);
        badDirection.setSortColumn("createdAt");
        badDirection.setSortOrder("sideways");
        assertBadRequest(() -> PageUtils.toPageable(badDirection));
    }

    @Test
    void buildsPageResultFromSpringPage() {
        PageImpl<String> page = new PageImpl<>(Arrays.asList("a", "b"), PageRequest.of(1, 2), 5);
        PageResult<String> result = PageUtils.toPageResult(page);

        assertEquals(Arrays.asList("a", "b"), result.getList());
        assertEquals(2, result.getPageNumber());
        assertEquals(2, result.getPageSize());
        assertEquals(5, result.getTotalNum());
        assertEquals(3, result.getTotalPage());
        assertTrue(result.isHasPrevious());
        assertTrue(result.isHasNext());
    }

    @Test
    void computesEmptyAndLastPageMetadata() {
        PageResult<String> empty = PageUtils.of(Collections.emptyList(), 0, new PageQuery(1, 10));
        assertEquals(0, empty.getTotalPage());
        assertFalse(empty.isHasPrevious());
        assertFalse(empty.isHasNext());

        PageResult<String> last = PageUtils.of(Collections.singletonList("x"), 11, new PageQuery(2, 10));
        assertEquals(2, last.getTotalPage());
        assertTrue(last.isHasPrevious());
        assertFalse(last.isHasNext());
    }

    @Test
    void computesTotalPageWithoutOverflowForHugeTotal() {
        PageResult<String> huge = PageUtils.of(Collections.emptyList(), Long.MAX_VALUE, new PageQuery(1, 10));
        assertEquals(Integer.MAX_VALUE, huge.getTotalPage());
        assertTrue(huge.isHasNext());

        PageResult<String> exact = new PageResult<>(Collections.singletonList("x"), 1, 10, 10);
        assertEquals(1, exact.getTotalPage());
        assertFalse(exact.isHasNext());

        PageResult<String> oneMore = new PageResult<>(Collections.emptyList(), 1, 10, 11);
        assertEquals(2, oneMore.getTotalPage());
    }

    @Test
    void pageResultCopiesListAndValidatesArguments() {
        List<String> source = new ArrayList<>(Collections.singletonList("a"));
        PageResult<String> result = new PageResult<>(source, 1, 10, 1);
        source.add("b");
        assertEquals(Collections.singletonList("a"), result.getList());
        assertThrows(UnsupportedOperationException.class, () -> result.getList().add("c"));
        assertTrue(new PageResult<String>(null, 1, 10, 0).getList().isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> new PageResult<String>(Collections.emptyList(), 0, 10, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new PageResult<String>(Collections.emptyList(), 1, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new PageResult<String>(Collections.emptyList(), 1, 10, -1));
    }

    @Test
    void blankSortColumnMeansUnsortedAndDefaultsApplyToNullQuery() {
        PageQuery blankSort = new PageQuery(1, 10);
        blankSort.setSortColumn("   ");
        blankSort.setSortOrder("sideways");
        assertTrue(PageUtils.toPageable(blankSort).getSort().isUnsorted());

        PageQuery trimmedSort = new PageQuery(1, 10);
        trimmedSort.setSortColumn("  createdAt  ");
        trimmedSort.setSortOrder(" desc ");
        Pageable sorted = PageUtils.toPageable(trimmedSort);
        assertEquals(Sort.Direction.DESC, sorted.getSort().getOrderFor("createdAt").getDirection());

        PageResult<String> defaults = PageUtils.of(null, 0, null);
        assertEquals(1, defaults.getPageNumber());
        assertEquals(PageUtils.DEFAULT_PAGE_SIZE, defaults.getPageSize());
        assertTrue(defaults.getList().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> PageUtils.toPageResult(null));
    }

    private void assertBadRequest(Runnable action) {
        BusinessException ex = assertThrows(BusinessException.class, action::run);
        assertEquals(CommonErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertEquals(400, ex.getHttpStatus());
    }
}
