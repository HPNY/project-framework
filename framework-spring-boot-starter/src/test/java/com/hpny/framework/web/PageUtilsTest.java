package com.hpny.framework.web;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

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

    private void assertBadRequest(Runnable action) {
        BusinessException ex = assertThrows(BusinessException.class, action::run);
        assertEquals(CommonErrorCode.BAD_REQUEST.getCode(), ex.getCode());
        assertEquals(400, ex.getHttpStatus());
    }
}
