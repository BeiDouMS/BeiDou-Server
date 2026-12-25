package org.gms.service;

import org.gms.dao.RequiredFilter;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.dao.entity.CdkBatchDO;
import org.gms.dao.entity.CdkCodeDO;
import org.gms.dao.entity.CdkExchangeLogDO;
import org.gms.dao.entity.GiftBagDO;
import org.gms.dao.mapper.CdkBatchMapper;
import org.gms.dao.mapper.CdkCodeMapper;
import org.gms.dao.mapper.CdkExchangeLogMapper;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * CDK 卡密系统（增强版）：
 * - 难破解：HMAC-SHA256(服务端密钥, 随机载荷) 截断 20 位大写；
 * - 兑换时限：批次级 exchange_start/exchange_end，过期无效；
 * - 兑换次数：max_exchange（默认1），超出无效；
 * - 绑定礼包：gift_bag_id 优先于 reward_json，礼包自带兑换时限与物品；
 * - 审计：SponsorAuditService（账号ID+角色ID）；赞助流水：SponsorLedgerService。
 */
@Service
@Slf4j
@AllArgsConstructor
public class CdkService {
    private final CdkBatchMapper batchMapper;
    private final CommerceGameMapper commerceGameMapper;
    private final PlatformTransactionManager transactionManager;
    private final CdkCodeMapper codeMapper;
    private final CdkExchangeLogMapper logMapper;
    private final SponsorService sponsorService;
    private final BattlePassService battlePassService;
    private final GiftBagService giftBagService;
    private final SponsorLedgerService ledgerService;
    private final SponsorAuditService auditService;

    /** 服务端 HMAC 密钥：生产应移至配置/环境变量，这里用常量保证单机可用 */
    private static final byte[] HMAC_KEY =
            "XY-CDK-SECRET-2026-DO-NOT-SHARE".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 生成批次与卡密（增强参数） */
    @Transactional
    public List<CdkBatchDO> createBatch(String batchName, int rechargeAmount, String rewardJson,
                                        Long giftBagId, Date exchangeStart, Date exchangeEnd,
                                        int maxExchange, int count, String remark, String createBy) {
        // 与新版礼包编辑和删除共用行锁，保留到批次及卡密写入事务结束。
        if (giftBagId != null && giftBagId > 0) {
            GiftBagDO bag = commerceGameMapper.lockBag(giftBagId);
            if (bag == null || !Integer.valueOf(1).equals(bag.getEnabled())) {
                throw new IllegalStateException(I18nUtil.getExceptionMessage("CdkAdmin.bag"));
            }
        }
        // 严格包含校验：CDK 不能绑定不在自己兑换区间内的礼包
        giftBagService.validateBagWithinRange(giftBagId, exchangeStart, exchangeEnd);
        CdkBatchDO batch = CdkBatchDO.builder()
                .batchName(batchName).rechargeAmount(rechargeAmount)
                .rewardJson(rewardJson).giftBagId(giftBagId == null ? 0L : giftBagId)
                .exchangeStart(exchangeStart).exchangeEnd(exchangeEnd)
                .maxExchange(Math.max(1, maxExchange))
                .totalCount(count).usedCount(0).enabled(1)
                .remark(remark == null ? "" : remark)
                .createBy(createBy == null ? "" : createBy).createTime(new Date())
                .build();
        batchMapper.insert(batch);
        for (int i = 0; i < count; i++) {
            CdkCodeDO code = CdkCodeDO.builder()
                    .batchId(batch.getId()).code(generateCode())
                    .status(0).maxExchange(Math.max(1, maxExchange))
                    .exchangeCount(0).remark(remark == null ? "" : remark)
                    .createTime(new Date())
                    .build();
            codeMapper.insert(code);
        }
        return List.of(batch);
    }

    /** 兼容旧调用（不传增强参数） */
    @Transactional
    public List<CdkBatchDO> createBatch(String batchName, int rechargeAmount, String rewardJson,
                                        int count, String createBy) {
        return createBatch(batchName, rechargeAmount, rewardJson, 0L, null, null, 1, count, "", createBy);
    }

    /** 难破解卡密：HMAC-SHA256(密钥, UUID随机载荷) 截 20 位大写 */
    private String generateCode() {
        try {
            String payload = UUID.randomUUID().toString() + RANDOM.nextLong();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HMAC_KEY, "HmacSHA256"));
            byte[] sig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) sb.append(String.format("%02X", sig[i] & 0xFF));
            return sb.toString(); // 20 位十六进制，80 bit，服务端密钥不可 predicts
        } catch (Exception e) {
            throw new IllegalStateException("卡密生成失败", e);
        }
    }

    /** 兑换：校验(时限/次数) → 写赞助 → 发奖 → 审计/流水 → 记日志 */
    @Transactional
    public String redeem(String inputCode, Character chr, String ip) {
        String codeStr = inputCode == null ? "" : inputCode.trim().toUpperCase();
        if (codeStr.isEmpty()) throw new IllegalArgumentException("兑换码不能为空");
        // 先批次后卡号，和网页兑换、批次删除保持一致。初查不作为发奖凭证。
        Long batchId = commerceGameMapper.batchId(codeStr);
        CdkBatchDO batch = batchId == null ? null : commerceGameMapper.lockBatch(batchId);
        CdkCodeDO code = batch == null ? null : commerceGameMapper.lockCode(codeStr);
        if (code == null || !batchId.equals(code.getBatchId())) {
            auditFail(chr, null, "码不存在", ip);
            throw new IllegalArgumentException("卡号不存在");
        }
        if (batch.getEnabled() == null || batch.getEnabled() != 1) {
            auditFail(chr, code.getId(), "批次停用", ip);
            throw new IllegalArgumentException("卡密批次已停用");
        }
        // 兑换次数校验（默认1，超出无效）
        int maxEx = code.getMaxExchange() == null ? 1 : code.getMaxExchange();
        int usedEx = code.getExchangeCount() == null ? 0 : code.getExchangeCount();
        if (usedEx >= maxEx || !Integer.valueOf(0).equals(code.getStatus())) {
            auditFail(chr, code.getId(), "超出兑换次数", ip);
            throw new IllegalArgumentException("该卡兑换次数已用完");
        }
        // 兑换时限校验
        Date now = new Date();
        if (batch.getExchangeStart() != null && now.before(batch.getExchangeStart())) {
            auditFail(chr, code.getId(), "未到兑换时间", ip);
            throw new IllegalArgumentException("尚未到兑换时间");
        }
        if (batch.getExchangeEnd() != null && now.after(batch.getExchangeEnd())) {
            auditFail(chr, code.getId(), "兑换已过期", ip);
            throw new IllegalArgumentException("该卡兑换已过期");
        }

        int amount = batch.getRechargeAmount() == null ? 0 : batch.getRechargeAmount();
        if (amount < 0 || commerceGameMapper.takeCode(code.getId(), chr.getId(), chr.getName(), ip == null ? "" : ip) != 1
                || commerceGameMapper.takeBatch(batchId) != 1) {
            throw new IllegalArgumentException(I18nUtil.getExceptionMessage("commerce.code"));
        }
        Long bagId = batch.getGiftBagId();
        String json = batch.getRewardJson();
        if (bagId != null && bagId > 0) {
            GiftBagDO bag = commerceGameMapper.lockBag(bagId);
            if (bag == null) throw new IllegalArgumentException(I18nUtil.getExceptionMessage("commerce.bag"));
            giftBagService.validateBagWithinRange(bagId, batch.getExchangeStart(), batch.getExchangeEnd());
            giftBagService.checkExchangeable(bagId);
            json = bag.getRewardJson();
        }
        try {
            // 1) 赞助联动
            if (amount > 0) {
                sponsorService.recharge(chr.getId(), amount);
                int total = sponsorService.getTotalSponsor(chr.getId());
                ledgerService.record(chr, amount, total, "CDK兑换", "CDK:" + code.getId());
                // 参与同一事务的联动失败时，不能继续向在线背包发奖。
                battlePassService.onSponsorRecharge(chr.getId(), amount);
                // s9 无 BossLog blob，改用角色每日扩展值（isDaily=true 每日清零）
                String k = "每日赞助";
                String oldv = chr.getAbstractPlayerInteraction().getCharacterExtendValue(k, true);
                int cur = (oldv == null || oldv.isEmpty()) ? 0 : Integer.parseInt(oldv);
                chr.getAbstractPlayerInteraction().saveOrUpdateCharacterExtendValue(k, String.valueOf(Math.addExact(cur, amount)), true);
            }

            // 先写数据库审计，避免日志写失败后仍操作在线背包。在线奖励仍属游戏内存，
            // 数据库事务不能回滚角色对象；网页发货因此只走离线快递。
            writeLog(code.getId(), chr.getId(), chr.getAccountId(), amount, json);
            auditService.log(chr, "CDK_REDEEM", amount,
                    "codeId=" + code.getId() + ";bagId=" + bagId, "玩家", ip, true, "");
            String logMessage = I18nUtil.getLogMessage("commerce.redeemed", code.getId(), chr.getId(), amount);
            String rewardDesc = (json == null || json.isEmpty()) ? "空奖励" : giftBagService.grantJson(json, chr);
            log.info(logMessage);
            return "兑换成功：" + (amount > 0 ? ("赞助+" + amount + "；") : "") + rewardDesc;
        } catch (RuntimeException e) {
            auditFail(chr, code.getId(), e.getClass().getSimpleName(), ip);
            throw e;
        }
    }

    private void auditFail(Character chr, Long codeId, String reason, String ip) {
        auditService.log(chr, "CDK_REDEEM", 0, "codeId=" + codeId, "玩家", ip, false, reason);
    }

    private void writeLog(Long codeId, int chrId, int accountId, int amount, String rewardJson) {
        CdkExchangeLogDO lg = CdkExchangeLogDO.builder()
                .codeId(codeId).characterId(chrId).accountId(accountId)
                .rechargeAmount(amount).rewardJson(rewardJson == null ? "{}" : rewardJson)
                .result(1).failReason("").exchangeTime(new Date()).build();
        if (logMapper.insert(lg) != 1) throw new IllegalStateException(I18nUtil.getExceptionMessage("commerce.failed"));
    }


    /**
     * NPC 脚本入口：cm.getPlayer() 就是 Character 对象，直接完成真实兑换（发奖+写赞助+审计）。
     * 返回 CdkRedeemResult 供脚本读取 getSuccess()/getMessage()。
     */
    public CdkRedeemResult redeemForScript(String inputCode, Character chr, String ip) {
        try {
            // NPC 入口为类内调用，显式划定事务，捕获异常时扣次和账务已回滚。
            String msg = new TransactionTemplate(transactionManager).execute(status -> redeem(inputCode, chr, ip));
            return new CdkRedeemResult(true, msg);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return new CdkRedeemResult(false, I18nUtil.getExceptionMessage("commerce.code"));
        } catch (RuntimeException e) {
            return new CdkRedeemResult(false, I18nUtil.getExceptionMessage("commerce.failed"));
        }
    }

    /** 删除 CDK 批次：级联删除其下卡密与兑换日志（已兑换的卡密不可删批次，防审计断链） */
    @Transactional
    public void deleteBatch(Long batchId) {
        CdkBatchDO batch = commerceGameMapper.lockBatch(batchId);
        if (batch == null) throw new IllegalArgumentException("批次不存在");
        int used = batch.getUsedCount() == null ? 0 : batch.getUsedCount();
        if (used > 0) throw new IllegalStateException("该批次已有 " + used + " 张卡被兑换，禁止删除（审计留痕）");
        codeMapper.deleteByQuery(QueryWrapper.create().where(RequiredFilter.eq("batch_id", batchId)));
        batchMapper.deleteById(batchId);
    }

    public List<CdkBatchDO> listBatches() {
        return batchMapper.selectAll();
    }

    /** 查询批次下卡密（管理用） */
    public List<CdkCodeDO> listCodes(Long batchId) {
        return codeMapper.selectListByQuery(QueryWrapper.create().where(RequiredFilter.eq("batch_id", batchId)));
    }
}
