package com.clawpet.util;

/**
 * 分页参数上限保护，避免 size=100000 这类大查询造成内存/慢查询压力。
 */
public final class PageLimits {

    public static final int MAX_SIZE = 100;

    private PageLimits() {
    }

    public static int page(int page) {
        return Math.max(page, 1);
    }

    public static int size(int size) {
        return Math.min(Math.max(size, 1), MAX_SIZE);
    }
}
