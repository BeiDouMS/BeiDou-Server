package org.gms.dao;

import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryCondition;

/**
 * 仅用于代码指定的列。Flex 默认忽略 null 参数，不能让按 ID 删除或查询丢失过滤条件。
 * 原有占位符与 null 比较时不匹配任何行，保留这一语义。
 */
public final class RequiredFilter {
    private RequiredFilter() {}

    private static QueryCondition noMatch(QueryColumn column) {
        return column.isNull().and(column.isNotNull());
    }

    public static QueryCondition eq(String name, Object value) {
        var column = new QueryColumn(name);
        return value == null ? noMatch(column) : column.eq(value);
    }

    public static QueryCondition le(String name, Object value) {
        var column = new QueryColumn(name);
        return value == null ? noMatch(column) : column.le(value);
    }

    public static QueryCondition ge(String name, Object value) {
        var column = new QueryColumn(name);
        return value == null ? noMatch(column) : column.ge(value);
    }
}
