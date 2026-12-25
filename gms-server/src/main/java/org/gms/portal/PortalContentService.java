package org.gms.portal;

import lombok.RequiredArgsConstructor;
import org.gms.dao.mapper.PortalContentMapper;
import org.gms.dao.mapper.PortalContentMapper.Article;
import org.gms.dao.mapper.PortalContentMapper.Published;
import org.gms.dao.mapper.PortalContentMapper.Write;
import org.gms.service.UserDetailsImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.gms.portal.PortalErrors.invalid;
import static org.gms.portal.PortalErrors.reject;

@Service
@RequiredArgsConstructor
public class PortalContentService {
    private static final Set<String> CATEGORIES = Set.of("notice", "play", "guide");
    private static final Set<String> LOCALES = Set.of("zh-CN", "en-US");
    private final PortalContentMapper mapper;
    private final PortalLimits limits;

    public record Draft(Long id, Integer version, String category, String locale, String title, String body,
                        Integer sortOrder, Boolean enabled) {}
    public record Action(Long id, Integer version, Boolean enabled) {}
    public record Page(List<Article> records, long totalRow) {}

    public List<Published> articles(String category, String locale, String address) {
        limits.check("public:" + address, 180);
        validate(category, locale);
        var articles = new ArrayList<>(mapper.published(category, locale));
        if ("notice".equals(category) && "zh-CN".equals(locale)) articles.addAll(mapper.gameNotices());
        return articles;
    }

    @Transactional(readOnly = true)
    public Page list(String category, String locale, int page, int size) {
        category = optional(category);
        locale = optional(locale);
        if ((category != null && !CATEGORIES.contains(category)) || (locale != null && !LOCALES.contains(locale))
                || page < 1 || page > 50000 || size < 1 || size > 100) throw invalid();
        long count = mapper.count(category, locale);
        int offset = (page - 1) * size;
        return new Page(offset < count ? mapper.list(category, locale, size, offset) : List.of(), count);
    }

    @Transactional
    public Article save(Draft draft, UserDetailsImpl user) {
        if (draft == null || Boolean.TRUE.equals(draft.enabled())) throw invalid();
        validate(draft.category(), draft.locale());
        int sort = draft.sortOrder() == null ? 0 : draft.sortOrder();
        if (sort < 0 || sort > 9999) throw invalid();
        Write row = actor(user);
        row.setCategory(draft.category());
        row.setLocale(draft.locale());
        row.setTitle(text(draft.title(), 100));
        row.setBody(text(draft.body(), 12000));
        row.setSortOrder(sort);
        if (draft.id() == null) {
            changed(mapper.create(row));
            record(row, 1, "CREATE");
        } else {
            target(row, draft.id(), draft.version());
            changed(mapper.edit(row));
            record(row, row.getVersion() + 1, "EDIT");
        }
        return mapper.get(row.getId());
    }

    @Transactional
    public Article publish(Action action, UserDetailsImpl user) {
        if (action == null || action.enabled() == null) throw invalid();
        Write row = actor(user);
        target(row, action.id(), action.version());
        // 自审、版本和当前状态放在同一条条件更新，防止检查完成后稿件被换掉。
        changed(action.enabled() ? mapper.publish(row) : mapper.withdraw(row));
        record(row, row.getVersion() + 1, action.enabled() ? "PUBLISH" : "WITHDRAW");
        return mapper.get(row.getId());
    }

    @Transactional
    public void archive(Action action, UserDetailsImpl user) {
        if (action == null) throw invalid();
        Write row = actor(user);
        target(row, action.id(), action.version());
        changed(mapper.archive(row));
        record(row, row.getVersion() + 1, "ARCHIVE");
    }

    private void record(Write row, int version, String action) {
        changed(mapper.logEvent(row.getId(), version, row.getActorId(), row.getActor(), action));
    }

    private static void changed(int rows) {
        if (rows != 1) throw reject(409, "conflict");
    }

    private static Write actor(UserDetailsImpl user) {
        if (user == null || user.getId() == null || user.getId() < 1 || user.getUsername() == null) {
            throw reject(403, "forbidden");
        }
        Write row = new Write();
        row.setActorId(user.getId());
        row.setActor(user.getUsername());
        return row;
    }

    private static void target(Write row, Long id, Integer version) {
        if (id == null || id <= 0 || version == null || version < 1 || version == Integer.MAX_VALUE) throw invalid();
        row.setId(id);
        row.setVersion(version);
    }

    private static String optional(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static void validate(String category, String locale) {
        if (category == null || locale == null || !CATEGORIES.contains(category) || !LOCALES.contains(locale)) {
            throw invalid();
        }
    }

    private static String text(String value, int max) {
        if (value == null || value.isBlank() || value.length() > max * 2 || value.indexOf('\0') >= 0) throw invalid();
        value = value.strip();
        if (value.codePointCount(0, value.length()) > max) throw invalid();
        return value;
    }
}
