package org.gms.management;

import lombok.RequiredArgsConstructor;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.exception.BizException;
import org.gms.service.UserDetailsImpl;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class AccessService {
    private final ManagementAccessMapper mapper;
    private final AdminSessions sessions;

    public record RoleForm(String roleKey, String roleName, int revision, Set<String> permissions) {}
    public record Assignment(String name, Set<String> roles, Set<String> previous) {}

    public AdminPermissions permissions(int id) {
        return AdminPermissions.from(mapper.permissions(id));
    }

    // GROUP_CONCAT truncates a large role at the server byte limit. Never submit a truncated grant set.
    static List<Map<String, Object>> roleDirectory(List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> roles = new LinkedHashMap<>();
        Map<String, StringJoiner> grants = new HashMap<>();
        for (var row : rows) {
            String key = (String) row.get("roleKey");
            var role = roles.computeIfAbsent(key, ignored -> new LinkedHashMap<>(row));
            role.remove("grantKey");
            var keys = grants.computeIfAbsent(key, ignored -> new StringJoiner(","));
            if (row.get("grantKey") instanceof String grant) keys.add(grant);
        }
        roles.forEach((key, role) -> role.put("grantsCsv", grants.get(key).toString()));
        return List.copyOf(roles.values());
    }

    public Map<String, Object> directory() {
        return Map.of("roles", roleDirectory(mapper.roles()), "staff", mapper.staff(),
                "permissions", AdminPermissions.ASSIGNABLE.stream().sorted().toList());
    }

    private static void require(boolean valid, String key) {
        if (!valid) throw new BizException(I18nUtil.getExceptionMessage("adminweb." + key));
    }

    @Transactional
    public void save(RoleForm role, UserDetailsImpl actor) {
        require(role != null && role.roleKey() != null && role.roleKey().matches("[a-z][a-z0-9_]{1,39}") &&
                !"root".equals(role.roleKey()) && role.roleName() != null && !role.roleName().isBlank() &&
                role.roleName().length() <= 64 && role.permissions() != null && role.permissions().stream().noneMatch(Objects::isNull)
                && AdminPermissions.valid(role.permissions()), "invalid");
        String key = role.roleKey();
        if (role.revision() == 0) {
            require(mapper.lockRole(key) == null, "conflict");
            mapper.createRole(key, role.roleName().strip());
        } else {
            require(mapper.editRole(key, role.roleName().strip(), role.revision()) == 1, "conflict");
        }
        mapper.clearGrants(key);
        role.permissions().forEach(permission -> mapper.grant(key, permission));
        invalidate(mapper.assignedUsers(key));
        mapper.record(actor.getUsername(), "system:role:edit", "role/" + key, 20000);
    }

    @Transactional
    public void assign(Assignment change, UserDetailsImpl actor) {
        require(change != null && change.name() != null && !change.name().isBlank() && change.name().length() <= 13
                && change.roles() != null && change.roles().size() <= 20 && change.previous() != null
                && change.roles().stream().allMatch(key -> key != null && key.matches("[a-z][a-z0-9_]{1,39}") && !"root".equals(key)), "invalid");
        Integer id = mapper.lockTarget(change.name().strip());
        require(id != null && !id.equals(actor.getId()), "target");
        List<String> before = mapper.lockAssignments(id);
        require(!before.contains("root"), "target");
        require(new HashSet<>(before).equals(change.previous()), "conflict");
        for (String role : new TreeSet<>(change.roles())) require(mapper.lockRole(role) != null, "invalid");
        mapper.clearAssignments(id);
        change.roles().forEach(role -> mapper.assign(id, role));
        mapper.enable(id, change.roles().isEmpty() ? 0 : 1);
        invalidate(List.of(id));
        mapper.record(actor.getUsername(), "system:user:assign", "account/" + id, 20000);
    }

    private void invalidate(List<Integer> ids) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                ids.forEach(sessions::revokeUser);
            }
        });
    }

    public Map<String,Object> audit(String actor, String permission, String result, int page, Long before) {
        String key = actor == null ? "" : actor.strip();
        require(page >= 1 && page <= 50000 && key.length() <= 64, "invalid");
        require(permission != null && permission.length() <= 96 && result != null
                && Set.of("", "pending", "success", "rejected", "error").contains(result), "invalid");
        long end = AdminAssetAudit.beforeCurrentAttempt();
        if (before != null) {
            require(before > 0, "invalid");
            end = Math.min(end, before);
        }
        return Map.of("records", mapper.audit(key, permission, result, end, 20, (page - 1) * 20),
                "totalRow", mapper.auditCount(key, permission, result, end), "before", Long.toString(end));
    }
}
