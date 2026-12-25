package org.gms.dao.mapper;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;

/** Bound values only. Do not load game-account secrets into the management directory. */
public interface ManagementAccessMapper {
    List<Map<String, Object>> permissions(@Param("id") int id);

    List<Map<String, Object>> roles();

    List<Map<String, Object>> staff();

    Integer lockTarget(@Param("name") String name);

    String lockRole(@Param("key") String key);

    void createRole(@Param("key") String key, @Param("label") String label);

    int editRole(@Param("key") String key, @Param("label") String label, @Param("revision") int revision);

    void clearGrants(@Param("key") String key);

    void grant(@Param("role") String role, @Param("item") String item);

    List<String> lockAssignments(@Param("id") int id);

    void clearAssignments(@Param("id") int id);

    void assign(@Param("id") int id, @Param("role") String role);

    List<Integer> assignedUsers(@Param("role") String role);

    void enable(@Param("id") int id, @Param("enabled") int enabled);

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

    int beginAttempt(Attempt row);

    int finishAttempt(@Param("id") long id, @Param("operation") String operation, @Param("code") int code);

    List<Map<String,Object>> audit(@Param("actor") String actor, @Param("permission") String permission,
                                   @Param("result") String result, @Param("before") long before,
                                   @Param("size") int size, @Param("offset") int offset);

    long auditCount(@Param("actor") String actor, @Param("permission") String permission, @Param("result") String result,
                    @Param("before") long before);
}
