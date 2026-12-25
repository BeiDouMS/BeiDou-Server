package org.gms.management;

import jakarta.servlet.http.HttpServletRequest;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.dao.mapper.ManagementAccessMapper.Attempt;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Set;

/** 先登记再放行。只接受服务端命名的数字标识，不记录原始参数、响应、卡密或异常文本。 */
final class AdminAssetAudit {
    private static final String ATTRIBUTE = AdminAssetAudit.class.getName();
    private static final Set<String> TARGETS = Set.of("id", "character", "account", "command", "item", "bag", "batch", "count");
    private final long id;
    private String operation;

    private AdminAssetAudit(long id, String operation) {
        this.id = id;
        this.operation = operation;
    }

    static boolean applies(String pattern) {
        return pattern.startsWith("/management/v1/inventory/") || pattern.startsWith("/management/v1/giftbags/")
                || pattern.startsWith("/management/v1/cdk/") || pattern.startsWith("/management/v1/artisan/");
    }

    static void begin(ManagementAccessMapper mapper, HttpServletRequest request,
                      String actor, String permission, String operation) {
        Attempt row = new Attempt(actor, permission, operation);
        if (mapper.beginAttempt(row) != 1 || row.getId() <= 0) {
            throw new IllegalStateException("Missing admin audit record");
        }
        request.setAttribute(ATTRIBUTE, new AdminAssetAudit(row.getId(), operation));
    }

    // Exclude this read and newer audit entries from every page of the same query.
    static long beforeCurrentAttempt() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes context
                && context.getRequest().getAttribute(ATTRIBUTE) instanceof AdminAssetAudit entry) return entry.id;
        return Long.MAX_VALUE;
    }

    static void target(String field, Object value) {
        if (!TARGETS.contains(field) || value == null) return;
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes context)) return;
        if (!(context.getRequest().getAttribute(ATTRIBUTE) instanceof AdminAssetAudit entry)) return;
        String number = value.toString();
        if (!number.matches("[0-9]{1,20}")) return;
        String updated = entry.operation + " " + field + "=" + number;
        if (updated.length() <= 190) entry.operation = updated;
    }

    static boolean finish(ManagementAccessMapper mapper, HttpServletRequest request, int code) {
        if (!(request.getAttribute(ATTRIBUTE) instanceof AdminAssetAudit entry)) return false;
        if (mapper.finishAttempt(entry.id, entry.operation, code) != 1) {
            throw new IllegalStateException("Admin audit completion not recorded");
        }
        return true;
    }
}
