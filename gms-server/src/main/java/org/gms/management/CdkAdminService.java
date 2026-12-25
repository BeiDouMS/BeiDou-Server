package org.gms.management;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.gms.dao.entity.CdkBatchDO;
import org.gms.dao.mapper.CdkAdminMapper;
import org.gms.dao.mapper.CdkAdminMapper.Bag;
import org.gms.dao.mapper.CdkAdminMapper.Batch;
import org.gms.dao.mapper.CdkAdminMapper.Code;
import org.gms.dao.mapper.GiftBagAdminMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.SubmitBody;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** 批次管理不改兑换协议。批次、卡密、请求回执在同一数据库事务中完成。 */
@Service
public class CdkAdminService {
    public record Search(String query, int pageNo, int pageSize) {}
    public record BagQuery(String query) {}
    public record Target(String id) {}
    public record Remove(String id, String confirmation) {}
    public record Detail(String id, int pageNo, int pageSize) {}
    public record Create(String batchName, int rechargeAmount, String giftBagId, String bagRevision, int count, int maxExchange,
                         String exchangeStart, String exchangeEnd, String remark, String rewardJson) {}
    public record Page<T>(List<T> rows, long total) {}
    public record Created(String id) {}

    private static final int MAX_BATCH = 10000;
    private static final Pattern UUID = Pattern.compile("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private static final Pattern CODE = Pattern.compile("[0-9A-F]{20}");
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    private final CdkAdminMapper mapper;
    private final GiftBagAdminMapper gifts;
    private final TransactionTemplate transactions;

    public CdkAdminService(CdkAdminMapper mapper, GiftBagAdminMapper gifts, PlatformTransactionManager manager) {
        this.mapper = mapper;
        this.gifts = gifts;
        this.transactions = new TransactionTemplate(manager);
    }

    static <T> SubmitBody<T> parse(byte[] bytes, Class<T> type) {
        require(bytes != null && bytes.length <= 65536, "invalid");
        try {
            SubmitBody<T> body = JSON.readValue(bytes, JSON.getTypeFactory().constructParametricType(SubmitBody.class, type));
            require(body != null && body.getData() != null && body.getRequestId() != null
                    && UUID.matcher(body.getRequestId()).matches(), "invalid");
            return body;
        } catch (IOException invalid) {
            throw error("invalid");
        }
    }

    static long id(String value) {
        require(value != null && value.matches("[1-9][0-9]{0,18}"), "invalid");
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw error("invalid");
        }
    }

    private static long offset(int page, int size) {
        require(page > 0 && size > 0 && size <= 100, "invalid");
        return (long) (page - 1) * size;
    }

    private static String clean(String value, int limit) {
        String s = value == null ? "" : value.strip();
        require(s.length() <= limit && s.chars().noneMatch(Character::isISOControl), "invalid");
        return s;
    }

    Page<Batch> list(Search criteria) {
        long start = offset(criteria.pageNo(), criteria.pageSize());
        String query = clean(criteria.query(), 64);
        return transaction(() -> new Page<>(mapper.batches(query, start, criteria.pageSize()), mapper.total(query)));
    }

    List<Bag> bags(BagQuery request) {
        return mapper.options(clean(request.query(), 64));
    }

    Page<Code> codes(long batch, int page, int size, boolean export) {
        long start = export ? 0 : offset(page, size);
        return transaction(() -> {
            Integer expected = mapper.expected(batch);
            require(expected != null && expected > 0 && (!export || expected <= MAX_BATCH), "conflict");
            require(mapper.size(batch) == expected, "conflict");
            var rows = mapper.codes(batch, start, export ? expected : size);
            require(!export || rows.size() == expected, "conflict");
            require(rows.stream().allMatch(row -> row.code() != null && CODE.matcher(row.code()).matches()), "failed");
            return new Page<>(rows, expected);
        });
    }

    Created create(int admin, String username, String requestId, Create request) {
        require(admin > 0 && username != null && !username.isBlank() && username.length() <= 64, "denied");
        require(requestId != null && UUID.matcher(requestId).matches() && request != null, "invalid");
        String hash = hash(request);
        return transaction(() -> {
            // 同一账号和请求号在此串行；重试只查回执，不能因礼包过期或被删除再次生成。
            mapper.reserve(admin, requestId, hash);
            var reserved = mapper.receipt(admin, requestId);
            require(reserved != null && hash.equals(reserved.payloadHash()), "conflict");
            if (reserved.batchId() != null) {
                require(mapper.lock(reserved.batchId()) != null, "conflict");
                return new Created(reserved.batchId().toString());
            }
            CdkBatchDO batch = prepare(request, username);
            if (batch.getGiftBagId() > 0) {
                var bag = gifts.lock(batch.getGiftBagId());
                require(bag != null && request.bagRevision().equals(bag.getRevision()), "conflict");
                validateBag(bag, batch);
                GiftBagAdminRewards.checkDelivery(bag.getRewardJson(), false);
            } else {
                GiftBagAdminRewards.checkDelivery(batch.getRewardJson(), batch.getRechargeAmount() > 0);
            }
            require(mapper.add(batch) == 1 && batch.getId() != null && batch.getId() > 0, "failed");
            for (int remaining = batch.getTotalCount(); remaining > 0; remaining -= 1000) {
                int chunk = Math.min(remaining, 1000);
                require(mapper.generate(batch.getId(), chunk) == chunk, "failed");
            }
            require(mapper.finish(admin, requestId, batch.getId()) == 1, "failed");
            return new Created(batch.getId().toString());
        });
    }

    static CdkBatchDO prepare(Create form, String username) {
        String name = clean(form.batchName(), 64);
        require(!name.isEmpty() && form.count() >= 1 && form.count() <= MAX_BATCH && form.maxExchange() >= 1
                && (long) form.count() * form.maxExchange() <= Integer.MAX_VALUE && form.rechargeAmount() >= 0, "invalid");
        long bag = "0".equals(form.giftBagId()) ? 0 : id(form.giftBagId());
        require(form.bagRevision() != null && (bag == 0 ? form.bagRevision().isEmpty()
                : form.bagRevision().matches("[0-9a-f]{64}")), "invalid");
        Date start = time(form.exchangeStart());
        Date end = time(form.exchangeEnd());
        require(end == null || (end.after(new Date()) && (start == null || start.before(end))), "invalid");
        String json = form.rewardJson();
        if (bag > 0) {
            // 避免在审批页显示两套奖励，实际却由兑换端静默忽略其中一套。
            require(json == null || json.isBlank() || "{}".equals(json.strip()), "invalid");
            json = "{}";
        } else {
            json = GiftBagAdminRewards.normalize(json, form.rechargeAmount() > 0);
        }
        return CdkBatchDO.builder().batchName(name).createBy(username).giftBagId(bag).rewardJson(json)
                .totalCount(form.count()).maxExchange(form.maxExchange()).rechargeAmount(form.rechargeAmount())
                .exchangeStart(start).exchangeEnd(end).remark(clean(form.remark(), 255)).build();
    }

    static void validateBag(GiftBagAdminMapper.Bag bag, CdkBatchDO batch) {
        require(bag != null && bag.getEnabled() == 1, "bag");
        Date start = batch.getExchangeStart(), end = batch.getExchangeEnd();
        boolean limited = start != null || end != null;
        if (bag.getExchangeMode() == 1) {
            require(!limited, "bag");
        } else {
            Date from = time(bag.getExchangeStart()), to = time(bag.getExchangeEnd());
            require(bag.getExchangeMode() == 2 && from != null && to != null
                    && from.before(to) && to.after(new Date()), "bag");
            require(!limited || (start != null && end != null && !from.before(start) && !to.after(end)), "bag");
        }
        GiftBagAdminRewards.normalize(bag.getRewardJson(), false);
    }

    boolean remove(long batch, String confirmation) {
        require(Long.toString(batch).equals(confirmation), "invalid");
        return transaction(() -> {
            // 与网页和 NPC 兑换一致，先锁批次，后查卡和日志。明细计数不一致时保留现场。
            var row = mapper.lock(batch);
            require(row != null, "conflict");
            require(row.usedCount() == 0 && !mapper.used(batch), "used");
            require(mapper.removeCodes(batch) == row.totalCount() && mapper.removeBatch(batch) == 1, "conflict");
            return true;
        });
    }

    private static Date time(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            LocalDateTime time = LocalDateTime.parse(text, TIME);
            require(time.getYear() >= 1000 && time.getYear() <= 9999, "invalid");
            Timestamp timestamp = Timestamp.valueOf(time);
            require(timestamp.toLocalDateTime().equals(time), "invalid");
            return timestamp;
        } catch (DateTimeException invalid) {
            throw error("invalid");
        }
    }

    private static String hash(Create form) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(form)));
        } catch (NoSuchAlgorithmException | IOException failed) {
            throw error("failed");
        }
    }

    private <T> T transaction(Supplier<T> action) {
        try {
            return transactions.execute(status -> action.get());
        } catch (BizException known) {
            throw known;
        } catch (RuntimeException sensitive) {
            // 唯一键冲突等底层异常可能携带真实卡密。切勿转发数据库异常或原始参数。
            throw error("failed");
        }
    }

    private static void require(boolean valid, String key) {
        if (!valid) throw error(key);
    }

    static BizException error(String key) {
        return BizException.illegalArgument(I18nUtil.getExceptionMessage("CdkAdmin." + key));
    }
}
