package org.gms.portal.commerce;

import lombok.RequiredArgsConstructor;
import org.gms.dao.entity.CdkBatchDO;
import org.gms.dao.entity.CdkCodeDO;
import org.gms.dao.entity.CharacterSponsorDO;
import org.gms.dao.entity.GiftBagDO;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.dao.mapper.CommerceMapper;
import org.gms.portal.PortalOwnership;
import org.gms.portal.commerce.Commerce.Action;
import org.gms.portal.commerce.Commerce.Audit;
import org.gms.portal.commerce.Commerce.Catalog;
import org.gms.portal.commerce.Commerce.Collection;
import org.gms.portal.commerce.Commerce.OrderView;
import org.gms.portal.commerce.Commerce.Page;
import org.gms.portal.commerce.Commerce.Product;
import org.gms.portal.commerce.Commerce.Purchase;
import org.gms.portal.commerce.Commerce.Redemption;
import org.gms.portal.commerce.Commerce.Review;
import org.gms.portal.commerce.Commerce.Summary;
import org.gms.portal.commerce.Commerce.Trade;
import org.gms.service.GiftBagService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.gms.portal.commerce.Commerce.*;

/**
 * 每笔业务单的状态变更、游戏资产、发货凭据、审计共享事务。
 * 人工充值只有登记和独立复核均完成才能发货，回执只证明已持久化入账或发出快递。
 */
@Service
 @RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public class CommerceService {
    private final CommerceMapper orders;
    private final CommerceGameMapper game;
    private final PortalOwnership ownership;
    private final CommerceDelivery delivery;
    private final GiftBagService bags;

    @Transactional(readOnly = true)
    public Catalog catalog(int cid) {
        ownership.requireCharacter(cid);
        CharacterSponsorDO balance = game.sponsor(cid);
        String until = game.membership(cid);
        return new Catalog(cid, balance == null ? 0 : balance.getSpendableSponsor(),
                balance == null ? 0 : balance.getTotalSponsor(),
                until == null || until.isBlank() ? null : iso(CommerceDelivery.extensionNumber(until)), orders.products(false));
    }

    @Transactional(readOnly = true)
    public List<Product> products() {
        admin();
        return orders.products(true);
    }

    public Product saveDraft(Product p) {
        return save(p, false);
    }

    public Product save(Product p) {
        return save(p, true);
    }

    private Product save(Product p, boolean publish) {
        int operator = admin();
        validate(p);
        check(publish || !p.isEnabled(), "invalid");
        boolean wasLive = false;
        if (p.getId() != null && p.getId() != 0) {
            Product current = orders.lockProduct(p.getId());
            check(current != null && current.getVersion() == p.getVersion(), "version");
            wasLive = current.isEnabled();
            check(publish || !wasLive, "invalid");
        }
        // 草稿也引用礼包，保存与后台删除需串行检查同一行。
        GiftBagDO bag = p.getGiftBagId() == null ? null : game.lockBag(p.getGiftBagId());
        check(p.getGiftBagId() == null || bag != null, "bag");
        if (bag != null && p.isEnabled()) {
            check(Integer.valueOf(1).equals(bag.getEnabled()), "bag");
            check(Integer.valueOf(1).equals(bag.getExchangeMode()) ||
                    (Integer.valueOf(2).equals(bag.getExchangeMode()) && bag.getExchangeStart() != null
                    && bag.getExchangeEnd() != null && bag.getExchangeStart().before(bag.getExchangeEnd())
                    && bag.getExchangeEnd().getTime() > System.currentTimeMillis()), "bag");
            CommerceDelivery.validateDeliverable(bag.getRewardJson(), false);
            p.setRewardHash(digest(bag.getRewardJson()));
        } else {
            p.setRewardHash(null);
        }
        if (p.getId() == null || p.getId() == 0) {
            p.setId(null);
            check(orders.insertProduct(p) == 1 && p.getId() != null, "invalid");
        } else {
            check(p.getId() > 0 && p.getVersion() > 0 && orders.editProduct(p) == 1, "version");
        }
        Product result = orders.lockProduct(p.getId());
        audit("product:" + result.getId(), result.isEnabled() ? "PUBLISH" : wasLive ? "WITHDRAW" : "DRAFT", staff(operator),
                result.getKind() + "/" + result.getVersion() + "/" + result.isEnabled() + "/" + result.getPrice()
                        + "/" + result.getAmount() + "/" + result.getDurationDays() + "/" + result.getGiftBagId());
        return result;
    }

    public OrderView purchase(Purchase input) {
        check(input != null && input.productId() > 0 && input.version() > 0, "invalid");
        int cid = input.characterId();
        int owner = ownership.requireCharacter(cid);
        String fingerprint = digest("product:" + cid + ":" + input.productId() + ":" + input.version());
        String request = key(input.idempotencyKey());
        int online = account(owner);
        Trade previous = orders.byKey(owner, request);
        if (previous != null) return replay(previous, fingerprint);
        lockCharacter(owner, cid);
        Product product = orders.lockProduct(input.productId());
        check(product != null && product.isEnabled() && product.getVersion() == input.version(), "version");
        validate(product);
        Trade trade = create(owner, cid, request, fingerprint);
        trade.setProductId(product.getId());
        trade.setProductVersion(product.getVersion());
        trade.setKind(product.getKind());
        trade.setTitle(product.getTitle());
        trade.setPrice(product.getPrice());
        trade.setAmount(product.getAmount());
        trade.setDurationDays(product.getDurationDays());
        trade.setGiftBagId(product.getGiftBagId());
        boolean topUp = "TOPUP".equals(trade.getKind());
        trade.setStatus(topUp ? AWAITING : PENDING);
        if ("GIFT".equals(trade.getKind())) trade.setGrantKey(cid + ":" + trade.getGiftBagId());
        String json = null;
        if (trade.getGiftBagId() != null) {
            json = reward(trade.getGiftBagId(), null);
            check(digest(json).equals(product.getRewardHash()), "version");
        }
        insert(trade);
        if (topUp) return view(trade, false);
        delivery.requireOffline(owner, online);
        return issue(trade, json, player(owner), "", false);
    }

    public OrderView redeem(Redemption input) {
        check(input != null, "invalid");
        int cid = input.characterId();
        int owner = ownership.requireCharacter(cid);
        String value = code(input.code());
        String request = key(input.idempotencyKey());
        String fingerprint = digest("redeem:" + cid + ":" + value);
        int online = account(owner);
        Trade previous = orders.byKey(owner, request);
        if (previous != null) return replay(previous, fingerprint);
        String name = lockCharacter(owner, cid);
        delivery.requireOffline(owner, online);
        // 与游戏脚本共用锁和有条件的扣次。任何一步失败均回滚卡次。
        Long batchId = game.batchId(value);
        check(batchId != null, "code");
        CdkBatchDO batch = game.lockBatch(batchId);
        check(batch != null, "code");
        CdkCodeDO card = game.lockCode(value);
        check(card != null && batchId.equals(card.getBatchId()) && Integer.valueOf(0).equals(card.getStatus()), "code");
        check(game.takeCode(card.getId(), cid, name, "") == 1
                && game.takeBatch(batch.getId()) == 1, "code");
        Trade trade = create(owner, cid, request, fingerprint);
        trade.setKind("CDK");
        trade.setTitle(text("redemption"));
        trade.setAmount(batch.getRechargeAmount() == null ? 0 : batch.getRechargeAmount());
        check(trade.getAmount() >= 0, "invalid");
        trade.setStatus(PENDING);
        String json = batch.getRewardJson();
        if (batch.getGiftBagId() != null && batch.getGiftBagId() > 0) {
            trade.setGiftBagId(batch.getGiftBagId());
            json = reward(batch.getGiftBagId(), batch);
        }
        insert(trade);
        check(game.recordRedemption(card.getId(), cid, owner, trade.getAmount(),
                "{\"orderNo\":\"" + trade.getOrderNo() + "\"}") == 1, "failed");
        return issue(trade, json, player(owner), "", false);
    }

    private String reward(long id, CdkBatchDO batch) {
        GiftBagDO bag = game.lockBag(id);
        check(bag != null && bag.getRewardJson() != null && !bag.getRewardJson().isBlank(), "bag");
        try {
            bags.checkExchangeable(id);
            if (batch != null) bags.validateBagWithinRange(id, batch.getExchangeStart(), batch.getExchangeEnd());
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            throw error("bag");
        }
        return bag.getRewardJson();
    }

    public OrderView cancel(String no) {
        int owner = ownership.accountId();
        Trade trade = find(no, owner);
        ownership.requireCharacter(trade.getCharacterId());
        if (CANCELLED.equals(trade.getStatus())) return OrderView.of(trade, false);
        check(AWAITING.equals(trade.getStatus()), "state");
        move(trade, CANCELLED, player(owner), "");
        return view(trade, false);
    }

    public OrderView receive(String no, Collection data) {
        int operator = admin();
        Trade trade = find(no, null);
        check(data != null && data.price() == trade.getPrice() && "TOPUP".equals(trade.getKind()), "amount");
        check(operator != trade.getAccountId(), "self");
        String ref = reference(data.paymentRef());
        if (ref.equals(trade.getPaymentRef()) && Integer.valueOf(operator).equals(trade.getReceivedBy())) {
            return OrderView.of(trade, true);
        }
        check(AWAITING.equals(trade.getStatus()), "state");
        trade.setPaymentRef(ref);
        trade.setReceivedBy(operator);
        try {
            move(trade, REVIEW, staff(operator), bounded(data.reason(), 240));
        } catch (DuplicateKeyException duplicate) {
            throw error("reference");
        }
        return view(trade, true);
    }

    public OrderView review(String no, Review data) {
        int operator = admin();
        Trade trade = find(no, null);
        check(data != null && data.approve() != null, "invalid");
        independent(trade, operator);
        String next = data.approve() ? PENDING : REJECTED;
        if (Integer.valueOf(operator).equals(trade.getReviewedBy()) &&
                (next.equals(trade.getStatus()) || data.approve() && DELIVERED.equals(trade.getStatus()))) {
            return OrderView.of(trade, true);
        }
        check(REVIEW.equals(trade.getStatus()), "state");
        trade.setReviewedBy(operator);
        move(trade, next, staff(operator), bounded(data.reason(), 240));
        return view(trade, true);
    }

    static void independent(Trade trade, int operator) {
        check("TOPUP".equals(trade.getKind()) && trade.getPaymentRef() != null && trade.getReceivedBy() != null, "state");
        check(trade.getReceivedBy() != operator && trade.getAccountId() != operator, "self");
    }

    public OrderView claim(String no) {
        int owner = ownership.accountId();
        Trade trade = find(no, owner);
        ownership.requireCharacter(trade.getCharacterId());
        return deliver(trade, player(owner), "", false);
    }

    public OrderView fulfill(String no, Action data) {
        int operator = admin();
        check(data != null, "invalid");
        return deliver(find(no, null), staff(operator), bounded(data.reason(), 240), true);
    }

    private OrderView deliver(Trade trade, String actor, String reason, boolean admin) {
        if (DELIVERED.equals(trade.getStatus())) return OrderView.of(trade, admin);
        check(PENDING.equals(trade.getStatus()) && trade.getReviewedBy() != null && trade.getAmount() > 0, "state");
        independent(trade, trade.getReviewedBy());
        int owner = trade.getAccountId();
        int online = account(owner);
        lockCharacter(owner, trade.getCharacterId());
        delivery.requireOffline(owner, online);
        return issue(trade, null, actor, reason, admin);
    }

    private OrderView issue(Trade trade, String json, String actor, String reason, boolean admin) {
        delivery.apply(trade, json, actor);
        move(trade, DELIVERED, actor, reason);
        return view(trade, admin);
    }

    @Transactional(readOnly = true)
    public Page<OrderView> history(int cid, int page, int size) {
        return page(ownership.requireCharacter(cid), cid, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public Page<OrderView> all(Integer cid, String status, String no, int page, int size) {
        admin();
        return page(null, cid, optional(status, 24), optional(no, 32), page, size);
    }

    private Page<OrderView> page(Integer owner, Integer cid, String status, String no, int page, int size) {
        check(page > 0 && page <= 50000 && size > 0 && size <= 100, "invalid");
        List<OrderView> rows = orders.trades(owner, cid, status, no, size, (page - 1L) * size)
                .stream().map(t -> OrderView.of(t, owner == null)).toList();
        return new Page<>(rows, orders.count(owner, cid, status, no));
    }

    @Transactional(readOnly = true)
    public List<Summary> reconciliation() {
        admin();
        return orders.reconciliation();
    }

    @Transactional(readOnly = true)
    public List<Audit> history(String no) {
        admin();
        return orders.history(bounded(no, 48));
    }

    private int admin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        check(auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(role -> "ROLE_ADMIN".equals(role.getAuthority())), "permission");
        Integer id = orders.administrator(auth.getName());
        check(id != null && id > 0, "permission");
        return id;
    }

    private int account(int id) {
        Integer state = game.lockAccount(id);
        check(state != null, "owner");
        return state;
    }

    private String lockCharacter(int owner, int cid) {
        String name = game.lockCharacter(owner, cid);
        check(name != null && ownership.owns(owner, cid), "owner");
        return name;
    }

    private Trade find(String no, Integer owner) {
        Trade trade = orders.lock(bounded(no, 32), owner);
        check(trade != null, "missing");
        return trade;
    }

    private OrderView view(Trade trade, boolean admin) {
        return OrderView.of(find(trade.getOrderNo(), trade.getAccountId()), admin);
    }

    static OrderView replay(Trade previous, String fingerprint) {
        check(previous.getFingerprint().equals(fingerprint), "key");
        return OrderView.of(previous, false);
    }

    private Trade create(int owner, int cid, String request, String fingerprint) {
        Trade trade = new Trade();
        trade.setOrderNo(UUID.randomUUID().toString().replace("-", ""));
        trade.setAccountId(owner);
        trade.setCharacterId(cid);
        trade.setRequestKey(request);
        trade.setFingerprint(fingerprint);
        return trade;
    }

    private void insert(Trade trade) {
        try {
            check(orders.insertTrade(trade) == 1, "failed");
        } catch (DuplicateKeyException duplicate) {
            throw error("duplicate");
        }
        audit(trade.getOrderNo(), "CREATE", player(trade.getAccountId()), trade.getKind());
    }

    private void move(Trade trade, String next, String actor, String reason) {
        check(orders.move(trade, next, reason) == 1, "state");
        audit(trade.getOrderNo(), next, actor, reason);
    }

    private void audit(String no, String action, String actor, String detail) {
        check(orders.audit(no, action, actor, detail) == 1, "failed");
    }

    private static String player(int id) { return "PLAYER:" + id; }
    private static String staff(int id) { return "ADMIN:" + id; }
    private static String optional(String value, int max) {
        return value == null || value.isBlank() ? null : bounded(value, max);
    }
}
