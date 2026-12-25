package org.gms.dao.mapper;

import lombok.Getter;
import lombok.Setter;
import org.apache.ibatis.annotations.Param;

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

    List<Article> list(@Param("category") String category, @Param("locale") String locale,
                       @Param("size") int size, @Param("offset") int offset);

    long count(@Param("category") String category, @Param("locale") String locale);

    Article get(@Param("id") long id);

    List<Published> published(@Param("category") String category, @Param("locale") String locale);

    // 旧版公告无语言字段，作为中文补充。旧主键取负避免与门户主键冲突。
    List<Published> gameNotices();

    int create(Write row);

    int edit(Write row);

    int publish(Write row);

    int withdraw(Write row);

    int archive(Write row);

    int logEvent(@Param("id") long id, @Param("version") int version, @Param("actorId") int actorId,
                 @Param("actor") String actor, @Param("action") String action);
}
