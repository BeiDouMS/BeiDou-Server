package org.gms.portal.commerce;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.dao.mapper.CommerceDailyMapper;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;

import static org.gms.portal.commerce.CommerceDelivery.MONTH_CARD;
import static org.gms.portal.commerce.CommerceDelivery.extensionNumber;

/** 旧 NPC 和网页版购买的同一张月卡。账号、角色、有效期与日领回执按固定顺序锁定。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CommerceDailyReward {
    static final String LAST_CLAIM = "super_monthcard_last_day";
    private static final String RECEIPT = "super_monthcard_last_receipt";
    private final CommerceGameMapper game;
    private final CommerceDailyMapper daily;
    private final PlatformTransactionManager transactions;

    public String claim(Character player) {
        if (player == null || !player.isLoggedInWorld() || player.getClient() == null
                || player.getClient().getPlayer() != player) return "UNAVAILABLE";
        int owner = player.getAccountId(), cid = player.getId();
        String receipt = UUID.randomUUID().toString();
        return claim(owner, cid, commit -> player.creditWalletTransactionally(2_000_000L, 10_000,
                commit, () -> confirmed(cid, receipt)), receipt);
    }

    @FunctionalInterface
    interface Wallet {
        boolean credit(BiPredicate<Long, Integer> commit);
    }

    // 角色持有内存锁直至事务提交，不能加入晚于内存更新才提交的外层事务。
    String claim(int owner, int cid, Wallet wallet) {
        return claim(owner, cid, wallet, UUID.randomUUID().toString());
    }

    private String claim(int owner, int cid, Wallet wallet, String receipt) {
        if (owner <= 0 || cid <= 0 || TransactionSynchronizationManager.isActualTransactionActive()) return "UNAVAILABLE";
        var result = new AtomicReference<>("UNAVAILABLE");
        try {
            boolean granted = wallet.credit((mesos, nx) -> {
                try {
                    String outcome = new TransactionTemplate(transactions)
                            .execute(status -> persist(owner, cid, mesos, nx, receipt));
                    result.set(outcome);
                    return "GRANTED".equals(outcome);
                } catch (RuntimeException failed) {
                    // 提交确认丢失时按本次请求的回执复查，不能把其他会话的成功当成本次成功。
                    if (confirmed(cid, receipt)) return true;
                    log.error(I18nUtil.getLogMessage("Commerce.dailyFailed", cid), failed);
                    return false;
                }
            });
            return granted ? "GRANTED" : result.get();
        } catch (RuntimeException e) {
            log.error(I18nUtil.getLogMessage("Commerce.dailyFailed", cid), e);
            return "UNAVAILABLE";
        }
    }

    private boolean confirmed(int cid, String receipt) {
        return Boolean.TRUE.equals(new TransactionTemplate(transactions)
                .execute(status -> receipt.equals(game.lockExtension(cid, 21, RECEIPT))));
    }

    private String persist(int owner, int cid, long mesos, int nx, String receipt) {
        if (!Integer.valueOf(Client.LOGIN_LOGGEDIN).equals(game.lockAccount(owner))
                || game.lockCharacter(owner, cid) == null) return "UNAVAILABLE";
        long expires = extensionNumber(game.lockExtension(cid, 21, MONTH_CARD));
        long lastDay = extensionNumber(game.lockExtension(cid, 21, LAST_CLAIM));
        Instant now = Instant.now();
        LocalDate day = now.atZone(ZoneId.systemDefault()).toLocalDate();
        if (expires <= now.toEpochMilli()) return "EXPIRED";
        // 旧脚本只写每日扩展。切换当天兼容它，此后用永久扩展保存日期，不依赖定时清理。
        if (lastDay >= day.toEpochDay() || daily.legacyClaim(cid, day) > 0) return "CLAIMED";
        if (daily.saveCredit(owner, nx) != 1 || daily.saveMesos(owner, cid, mesos) != 1) {
            throw Commerce.error("failed");
        }
        game.extension(cid, 21, LAST_CLAIM, Long.toString(day.toEpochDay()));
        game.extension(cid, 21, RECEIPT, receipt);
        return "GRANTED";
    }
}
