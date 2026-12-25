package org.gms.dao.mapper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.ibatis.annotations.*;
import java.util.List;
import java.util.Map;

/** Bound values only. Do not load game-account secrets into the management directory. */
public interface ManagementAccessMapper {
    @Select("""
        SELECT a.role_key AS roleKey,g.permission_key AS permissionKey
        FROM bd_admin_assignment a LEFT JOIN bd_admin_grant g ON a.role_key=g.role_key
        WHERE a.account_id=#{id} ORDER BY a.role_key,g.permission_key
        """)
    List<Map<String, Object>> permissions(@Param("id") int id);

    @Select("""
        SELECT r.role_key AS roleKey,r.role_name AS roleName,r.revision,
               COALESCE(GROUP_CONCAT(g.permission_key ORDER BY g.permission_key),'') AS grantsCsv
        FROM bd_admin_role r LEFT JOIN bd_admin_grant g ON g.role_key=r.role_key
        GROUP BY r.role_key,r.role_name,r.revision ORDER BY r.role_key
        """)
    List<Map<String, Object>> roles();

    @Select("""
        SELECT a.id,a.name,a.webadmin,
               COALESCE(GROUP_CONCAT(m.role_key ORDER BY m.role_key),'') AS rolesCsv
        FROM accounts a LEFT JOIN bd_admin_assignment m ON m.account_id=a.id
        WHERE a.webadmin=1 OR m.account_id IS NOT NULL
        GROUP BY a.id,a.name,a.webadmin ORDER BY a.id LIMIT 501
        """)
    List<Map<String, Object>> staff();

    @Select("SELECT id FROM accounts WHERE name=#{name} AND COALESCE(banned,0)=0 FOR UPDATE")
    Integer lockTarget(@Param("name") String name);

    @Select("SELECT role_key FROM bd_admin_role WHERE role_key=#{key} FOR UPDATE")
    String lockRole(@Param("key") String key);

    @Insert("INSERT INTO bd_admin_role(role_key,role_name) VALUES(#{key},#{label})")
    void createRole(@Param("key") String key, @Param("label") String label);

    @Update("UPDATE bd_admin_role SET role_name=#{label},revision=revision+1 WHERE role_key=#{key} AND revision=#{revision}")
    int editRole(@Param("key") String key, @Param("label") String label, @Param("revision") int revision);

    @Delete("DELETE FROM bd_admin_grant WHERE role_key=#{key}")
    void clearGrants(@Param("key") String key);

    @Insert("INSERT INTO bd_admin_grant(role_key,permission_key) VALUES(#{role},#{item})")
    void grant(@Param("role") String role, @Param("item") String item);

    @Select("SELECT role_key FROM bd_admin_assignment WHERE account_id=#{id} ORDER BY role_key FOR UPDATE")
    List<String> lockAssignments(@Param("id") int id);

    @Delete("DELETE FROM bd_admin_assignment WHERE account_id=#{id}")
    void clearAssignments(@Param("id") int id);

    @Insert("INSERT INTO bd_admin_assignment(account_id,role_key) VALUES(#{id},#{role})")
    void assign(@Param("id") int id, @Param("role") String role);

    @Select("SELECT account_id FROM bd_admin_assignment WHERE role_key=#{role}")
    List<Integer> assignedUsers(@Param("role") String role);

    @Update("UPDATE accounts SET webadmin=#{enabled} WHERE id=#{id}")
    void enable(@Param("id") int id, @Param("enabled") int enabled);

    @Insert("""
        INSERT INTO bd_admin_audit(actor,permission_key,operation,result_code)
        VALUES(#{actor},#{permission},#{operation},#{code})
        """)
    void record(@Param("actor") String actor, @Param("permission") String permission,
                @Param("operation") String operation, @Param("code") int code);

    @Getter
    @RequiredArgsConstructor
    class Attempt {
        @Setter private long id;
        private final String actor;
        private final String permission;
        private final String operation;
    }

    @Insert("""
        INSERT INTO bd_admin_audit(actor,permission_key,operation,result_code)
        VALUES(#{actor},#{permission},#{operation},0)
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int beginAttempt(Attempt row);

    @Update("""
        UPDATE bd_admin_audit SET operation=#{operation}, result_code=#{code}
        WHERE id=#{id} AND result_code=0
        """)
    int finishAttempt(@Param("id") long id, @Param("operation") String operation, @Param("code") int code);

    String AUDIT_FILTER = """
        FROM bd_admin_audit WHERE (#{actor}='' OR actor=#{actor})
          AND (#{permission}='' OR permission_key=#{permission})
          AND (#{result}='' OR (#{result}='pending' AND result_code=0)
               OR (#{result}='success' AND (result_code=20000 OR result_code BETWEEN 200 AND 299))
               OR (#{result}='rejected' AND result_code IN (401,403))
               OR (#{result}='error' AND result_code NOT IN (0,401,403,20000) AND result_code NOT BETWEEN 200 AND 299))
        """;

    @Select("""
        SELECT id,actor,permission_key AS permissionKey,operation,result_code AS resultCode,occurred_at AS occurredAt
        """ + AUDIT_FILTER + " ORDER BY id DESC LIMIT #{size} OFFSET #{offset}")
    List<Map<String,Object>> audit(@Param("actor") String actor, @Param("permission") String permission,
                                   @Param("result") String result, @Param("size") int size, @Param("offset") int offset);

    @Select("SELECT COUNT(*) " + AUDIT_FILTER)
    long auditCount(@Param("actor") String actor, @Param("permission") String permission, @Param("result") String result);
}
