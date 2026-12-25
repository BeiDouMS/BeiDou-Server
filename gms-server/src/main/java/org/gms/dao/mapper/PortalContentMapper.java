package org.gms.dao.mapper;

import lombok.Getter;
import lombok.Setter;
import org.apache.ibatis.annotations.*;

import java.util.List;

/** 管理端和公开端分别投影，公开查询不返回任何编辑、审核账号或草稿。 */
public interface PortalContentMapper {
    record Article(long id, String category, String locale, String title, String body, boolean enabled,
                   int sortOrder, String updatedAt, int version, String createdBy, String updatedBy,
                   String publishedBy, String publishedAt) {}

    record Published(long id, String category, String locale, String title, String body, String updatedAt) {}

    @Getter @Setter
    class Write {
        private Long id;
        private Integer version;
        private String category;
        private String locale;
        private String title;
        private String body;
        private int sortOrder;
        private int actorId;
        private String actor;
    }

    String COLUMNS = """
            SELECT id, category, locale, title, body, enabled, sort_order AS sortOrder,
                   CAST(updated_at AS CHAR) AS updatedAt, version, created_by AS createdBy,
                   updated_by AS updatedBy, published_by AS publishedBy, CAST(published_at AS CHAR) AS publishedAt
            FROM bd_portal_article
            """;

    String FILTER = """
            WHERE deleted = 0
            <if test="category != null"> AND category = #{category} </if>
            <if test="locale != null"> AND locale = #{locale} </if>
            """;

    @Select("<script>" + COLUMNS + FILTER + "ORDER BY updated_at DESC, id DESC LIMIT #{size} OFFSET #{offset}</script>")
    List<Article> list(@Param("category") String category, @Param("locale") String locale,
                       @Param("size") int size, @Param("offset") int offset);

    @Select("<script>SELECT COUNT(*) FROM bd_portal_article " + FILTER + "</script>")
    long count(@Param("category") String category, @Param("locale") String locale);

    @Select(COLUMNS + "WHERE id = #{id} AND deleted = 0")
    Article get(@Param("id") long id);

    @Select("""
            SELECT id, category, locale, title, body, CAST(updated_at AS CHAR) AS updatedAt
            FROM bd_portal_article
            WHERE category = #{category} AND locale = #{locale} AND deleted = 0
              AND enabled = 1 AND published_at <= CURRENT_TIMESTAMP
            ORDER BY sort_order DESC, published_at DESC, id DESC LIMIT 20
            """)
    List<Published> published(@Param("category") String category, @Param("locale") String locale);

    // 旧版公告无语言字段，作为中文补充。旧主键取负避免与门户主键冲突。
    @Select("""
            SELECT -id AS id, 'notice' AS category, 'zh-CN' AS locale, title,
                   content AS body, CAST(update_time AS CHAR) AS updatedAt
            FROM game_notice WHERE enabled = 1 AND (publish_time IS NULL OR publish_time <= CURRENT_TIMESTAMP)
            ORDER BY sort_order DESC, update_time DESC, id DESC LIMIT 10
            """)
    List<Published> gameNotices();

    @Insert("""
            INSERT INTO bd_portal_article (category, locale, title, body, sort_order,
                    creator_id, created_by, editor_id, updated_by)
            VALUES (#{category}, #{locale}, #{title}, #{body}, #{sortOrder},
                    #{actorId}, #{actor}, #{actorId}, #{actor})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int create(Write row);

    @Update("""
            UPDATE bd_portal_article
            SET category=#{category}, locale=#{locale}, title=#{title}, body=#{body}, sort_order=#{sortOrder},
                editor_id=#{actorId}, updated_by=#{actor}, updated_at=CURRENT_TIMESTAMP,
                version=version+1, published_by=NULL, published_at=NULL
            WHERE id=#{id} AND version=#{version} AND enabled=0 AND deleted=0
            """)
    int edit(Write row);

    @Update("""
            UPDATE bd_portal_article
            SET enabled=1, published_by=#{actor}, published_at=CURRENT_TIMESTAMP, version=version+1
            WHERE id=#{id} AND version=#{version} AND enabled=0 AND deleted=0
              AND creator_id <> #{actorId} AND editor_id <> #{actorId}
              AND created_by <> #{actor} AND updated_by <> #{actor}
            """)
    int publish(Write row);

    @Update("""
            UPDATE bd_portal_article SET enabled=0, version=version+1
            WHERE id=#{id} AND version=#{version} AND enabled=1 AND deleted=0
            """)
    int withdraw(Write row);

    @Update("""
            UPDATE bd_portal_article SET deleted=1, version=version+1
            WHERE id=#{id} AND version=#{version} AND enabled=0 AND deleted=0
            """)
    int archive(Write row);

    @Insert("""
            INSERT INTO bd_portal_article_event (article_id, version, actor_id, actor, action_type)
            VALUES (#{id}, #{version}, #{actorId}, #{actor}, #{action})
            """)
    int logEvent(@Param("id") long id, @Param("version") int version, @Param("actorId") int actorId,
                 @Param("actor") String actor, @Param("action") String action);
}
