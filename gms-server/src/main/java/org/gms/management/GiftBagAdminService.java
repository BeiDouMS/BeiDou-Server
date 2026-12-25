package org.gms.management;

import lombok.RequiredArgsConstructor;
import org.gms.dao.entity.GiftBagDO;
import org.gms.dao.mapper.GiftBagAdminMapper;
import org.gms.dao.mapper.GiftBagAdminMapper.Bag;
import org.gms.exception.BizException;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(rollbackFor = Exception.class)
public class GiftBagAdminService {
    public record Page(List<Bag> records, long totalRow) {}
    public record Form(Long id, String revision, String name, String remark, String rewardJson,
                       Integer exchangeMode, String exchangeStart, String exchangeEnd, Integer sponsorPrice) {}
    public record Target(Long id, String revision) {}
    public record Switch(Long id, String revision, Integer enabled) {}

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private final GiftBagAdminMapper mapper;

    @Transactional(readOnly = true)
    public Page list(String search, Integer enabled, int page, int size) {
        require(search != null && search.length() <= 64 && page >= 1 && size >= 1 && size <= 100
                && (enabled == null || enabled == 0 || enabled == 1), "invalid");
        String query = search.strip();
        long total = mapper.count(query, enabled);
        long offset = (long) (page - 1) * size;
        return new Page(offset >= total ? List.of() : mapper.list(query, enabled, offset, size), total);
    }

    public long create(Form form, String actor) {
        require(form != null && form.id() == null && form.revision() == null
                && actor != null && !actor.isBlank() && actor.length() <= 64, "invalid");
        Bag bag = validated(form);
        require(mapper.lockNames() != null, "conflict");
        require(mapper.duplicates(bag.getName(), 0) == 0, "giftDuplicate");
        require(mapper.create(bag, actor) == 1 && bag.getId() != null, "conflict");
        return bag.getId();
    }

    public long edit(Form form) {
        return edit(form, false);
    }

    // 旧版只传 ID，没有版本号。沿用原来的 ID 定位，同时共享引用保护和行锁。
    public GiftBagDO legacySave(Form form, Integer enabled, String actor) {
        require(form != null && (enabled == null || enabled == 0 || enabled == 1), "invalid");
        long id;
        if (form.id() == null) {
            id = create(form, actor);
            if (enabled == null || enabled == 1) changeStatus(locked(id), 1);
        } else {
            id = edit(form, true);
        }
        GiftBagDO saved = mapper.legacyResult(id);
        // 表单编辑不得隐式改变启停状态。旧页面使用独立的 toggle 接口。
        require(saved != null && (enabled == null || enabled.equals(saved.getEnabled())), "conflict");
        return saved;
    }

    private long edit(Form form, boolean legacy) {
        Bag bag = validated(form);
        // 固定顺序为名称锁、礼包锁、引用快照。CDK 和商城保存也必须先锁定要绑定的礼包。
        require(mapper.lockNames() != null, "conflict");
        Bag before = legacy ? locked(form.id()) : current(form.id(), form.revision());
        if (!bag.getName().equals(before.getName())) {
            require(mapper.duplicates(bag.getName(), bag.getId()) == 0, "giftDuplicate");
        }
        boolean entitlement = !Objects.equals(bag.getRewardJson(), before.getRewardJson())
                || bag.getExchangeMode() != before.getExchangeMode()
                || !Objects.equals(bag.getExchangeStart(), before.getExchangeStart())
                || !Objects.equals(bag.getExchangeEnd(), before.getExchangeEnd());
        if (entitlement) {
            require(!mapper.linked(bag.getId(), false), "giftLinked");
            if (before.getEnabled() == 1) checkActivation(bag);
        }
        require(mapper.edit(bag) == 1, "conflict");
        return bag.getId();
    }

    public long toggle(Switch change) {
        require(change != null && change.enabled() != null &&
                (change.enabled() == 0 || change.enabled() == 1), "invalid");
        return changeStatus(current(change.id(), change.revision()), change.enabled());
    }

    public void legacyToggle(Long id) {
        Bag bag = locked(id);
        changeStatus(bag, bag.getEnabled() == 1 ? 0 : 1);
    }

    private static void checkActivation(Bag bag) {
        validatePeriod(bag.getExchangeMode(), bag.getExchangeStart(), bag.getExchangeEnd());
        require(bag.getExchangeEnd() == null || LocalDateTime.parse(bag.getExchangeEnd(), TIME)
                .isAfter(LocalDateTime.now()), "invalid");
        GiftBagAdminRewards.checkDelivery(bag.getRewardJson(), false);
    }

    private long changeStatus(Bag bag, int enabled) {
        require(enabled != bag.getEnabled(), "conflict");
        if (enabled == 1) {
            // 旧站产生的缺项、非法时效和不支持的奖励，不能通过新版直接启用。
            checkActivation(bag);
        } else {
            require(!mapper.linked(bag.getId(), false), "giftLinked");
        }
        require(mapper.toggle(bag.getId(), enabled) == 1, "conflict");
        return bag.getId();
    }

    public long remove(Target target) {
        require(target != null, "invalid");
        return delete(current(target.id(), target.revision()));
    }

    public void legacyRemove(Long id) {
        delete(locked(id));
    }

    private long delete(Bag bag) {
        require(!mapper.linked(bag.getId(), true), "giftLinked");
        require(mapper.remove(bag.getId()) == 1, "conflict");
        return bag.getId();
    }

    private Bag current(Long id, String revision) {
        require(revision != null && !revision.isBlank(), "invalid");
        Bag current = locked(id);
        require(revision.equals(current.getRevision()), "conflict");
        return current;
    }

    private Bag locked(Long id) {
        require(id != null && id > 0, "invalid");
        Bag current = mapper.lock(id);
        require(current != null, "conflict");
        return current;
    }

    static Bag validated(Form form) {
        require(form != null && form.name() != null && !form.name().isBlank() && form.name().length() <= 64
                && form.remark() != null && form.remark().length() <= 255
                && form.sponsorPrice() != null && form.sponsorPrice() >= 0 && form.exchangeMode() != null, "invalid");
        validatePeriod(form.exchangeMode(), form.exchangeStart(), form.exchangeEnd());
        Bag bag = new Bag();
        bag.setId(form.id());
        bag.setName(form.name().strip());
        bag.setRemark(form.remark());
        bag.setExchangeMode(form.exchangeMode());
        bag.setExchangeStart(form.exchangeStart());
        bag.setExchangeEnd(form.exchangeEnd());
        bag.setSponsorPrice(form.sponsorPrice());
        bag.setRewardJson(GiftBagAdminRewards.normalize(form.rewardJson(), false));
        return bag;
    }

    private static void validatePeriod(int mode, String start, String end) {
        if (mode == 1) {
            require(start == null && end == null, "invalid");
            return;
        }
        require(mode == 2 && start != null && end != null && start.length() == 19 && end.length() == 19, "invalid");
        try {
            LocalDateTime from = LocalDateTime.parse(start, TIME);
            LocalDateTime until = LocalDateTime.parse(end, TIME);
            require(from.getYear() >= 1000 && from.isBefore(until), "invalid");
        } catch (DateTimeParseException e) {
            throw error("invalid");
        }
    }

    static BizException error(String key) {
        return new BizException(I18nUtil.getExceptionMessage("adminweb." + key));
    }

    private static void require(boolean valid, String key) {
        if (!valid) throw error(key);
    }
}
